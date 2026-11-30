package com.example.repstride

import android.os.Bundle
import android.util.Patterns
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.appcompat.app.AlertDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth

class AccountActivity : AppCompatActivity() {
    private lateinit var model: AccountViewModel
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var confirm: EditText
    private var register = false
    private var statusJob: Job? = null
    private var observedOwner: String? = null
    private var signOutJob: Job? = null
    private var checkingSignOut = false
    private var signOutDialog: AlertDialog? = null
    private val authListener = FirebaseAuth.AuthStateListener {
        render()
        SyncScheduler.activate(applicationContext)
        observeStatus()
    }
    private fun text(id: Int) = findViewById<TextView>(id)
    private fun button(id: Int) = findViewById<MaterialButton>(id)
    private fun visible(id: Int, show: Boolean) {
        findViewById<View>(id).visibility = if (show) View.VISIBLE else View.GONE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = ThemeSettings(this).load()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_rs_account)
        val root = findViewById<View>(R.id.rsAccountRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(safe.left, safe.top, safe.right, maxOf(safe.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(root)
        model = ViewModelProvider(this)[AccountViewModel::class.java]
        register = savedInstanceState?.getBoolean("register") ?: false
        email = findViewById(R.id.rsAccountEmail)
        password = findViewById(R.id.rsAccountPassword)
        confirm = findViewById(R.id.rsAccountConfirm)
        button(R.id.rsAccountSubmit).setOnClickListener { submit() }
        button(R.id.rsAccountSwitch).setOnClickListener {
            register = !register
            password.text.clear(); confirm.text.clear()
            password.error = null; confirm.error = null; email.error = null
            model.clearMessage(); render()
        }
        button(R.id.rsAccountReset).setOnClickListener {
            val address = validEmail() ?: return@setOnClickListener
            model.resetPassword(address)
        }
        button(R.id.rsAccountContinue).setOnClickListener { finish() }
        button(R.id.rsAccountSyncNow).setOnClickListener { requestSync(ActiveProfile.key()) }
        button(R.id.rsAccountResetSignedIn).setOnClickListener {
            val user = model.auth?.currentUser ?: return@setOnClickListener
            val address = user.email ?: return@setOnClickListener
            val owner = ActiveProfile.key()
            MaterialAlertDialogBuilder(this).setTitle("Reset password?")
                .setMessage("Send password reset instructions to your signed-in email address?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Send email") { _, _ ->
                    if (ActiveProfile.key() == owner) model.resetPassword(address)
                }.show()
        }
        button(R.id.rsAccountSignOut).setOnClickListener { checkSignOut() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (model.state.value?.busy != true && !checkingSignOut) finish()
            }
        })
        model.state.observe(this) { render() }
        render()
    }

    override fun onStart() {
        super.onStart()
        model.auth?.addAuthStateListener(authListener)
        render()
        observeStatus()
    }
    override fun onStop() {
        model.auth?.removeAuthStateListener(authListener)
        statusJob?.cancel(); statusJob = null; observedOwner = null
        signOutJob?.cancel(); signOutJob = null; checkingSignOut = false
        signOutDialog?.dismiss(); signOutDialog = null
        super.onStop()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("register", register)
        super.onSaveInstanceState(outState)
    }

    private fun observeStatus() {
        val owner = ActiveProfile.key()
        if (observedOwner == owner && statusJob?.isActive == true) return
        statusJob?.cancel()
        observedOwner = owner
        text(R.id.rsAccountSyncStatus).text = if (owner == "guest") "Guest: local storage only." else "Checking sync status…"
        if (owner == "guest") return
        statusJob = lifecycleScope.launch {
            try {
                AccountSyncStatus(this@AccountActivity, owner).observe().collect { snapshot ->
                    if (ActiveProfile.key() == owner) text(R.id.rsAccountSyncStatus).text = snapshot.description()
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) {
                  if (ActiveProfile.key() == owner) text(R.id.rsAccountSyncStatus).text = "Sync status unavailable. Local data is retained."
              }
        }
    }

    private fun requestSync(owner: String) {
        if (owner == "guest" || ActiveProfile.key() != owner) return
        val queued = SyncScheduler.request(applicationContext, owner)
        android.widget.Toast.makeText(this, if (queued) "Sync requested. Stay signed in until the last successful sync is updated." else "Could not request sync. Check sign-in.", android.widget.Toast.LENGTH_LONG).show()
    }

    private fun checkSignOut() {
        val owner = ActiveProfile.key()
        if (owner == "guest" || checkingSignOut || model.state.value?.busy == true) return
        checkingSignOut = true
        render()
        signOutJob = lifecycleScope.launch {
            val snapshot = try {
                withTimeoutOrNull(5_000L) { AccountSyncStatus(this@AccountActivity, owner).observe().first() }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) { null }
            checkingSignOut = false
            render()
            if (ActiveProfile.key() != owner || isFinishing || isDestroyed) return@launch
            val risky = snapshot?.policy?.warnBeforeSignOut != false
            val message = if (risky) {
                "A completed backup of all local changes cannot be confirmed. You can sync first and check the status, or sign out anyway. Unsynced activities and deletions remain on this device and will not sync until you sign in to this account again. Losing or clearing this device before syncing may lose those changes."
            } else {
                "Local changes were confirmed at the last successful sync. Signing out switches to the separate guest profile. Your account history remains on this device; any newer unsynced changes will wait until you sign in again."
            }
            val builder = MaterialAlertDialogBuilder(this@AccountActivity)
                .setTitle(if (risky) "Sync before signing out?" else "Sign out?")
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(if (risky) "Sign out anyway" else "Sign out") { _, _ ->
                    if (ActiveProfile.key() == owner) {
                        register = false; email.text.clear(); password.text.clear(); confirm.text.clear()
                        model.signOut()
                    }
                }
            if (risky) builder.setNeutralButton("Sync first") { _, _ -> requestSync(owner) }
            signOutDialog = builder.show()
        }
    }

    private fun validEmail(): String? {
        val value = email.text.toString().trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(value).matches()) {
            email.error = "Enter a valid email address."; email.requestFocus(); return null
        }
        email.error = null
        return value
    }

    private fun submit() {
        val address = validEmail() ?: return
        val secret = password.text.toString() // Do not trim passwords.
        if (secret.isEmpty() || (register && secret.length < 6)) {
            password.error = if (register) "Use at least 6 characters." else "Enter your password."
            password.requestFocus(); return
        }
        if (register && secret != confirm.text.toString()) {
            confirm.error = "Passwords do not match."; confirm.requestFocus(); return
        }
        password.error = null; confirm.error = null
        model.authenticate(address, secret, register)
        password.text.clear(); confirm.text.clear()
    }

    private fun render() {
        val user = model.auth?.currentUser
        val busy = model.state.value?.busy == true || checkingSignOut
        val available = model.auth != null
        val signedIn = user != null
        text(R.id.rsAccountTitle).text = if (signedIn) "My account" else if (register) "Create account" else "Welcome to RepStride"
        text(R.id.rsAccountIdentity).text = if (signedIn) "Signed in as ${user?.email ?: "Firebase user"}" else "Sign in for a separate local profile, or continue as guest."
        visible(R.id.rsAccountForm, !signedIn && available)
        visible(R.id.rsAccountConfirmBox, register && !signedIn)
        visible(R.id.rsAccountReset, !register && !signedIn)
        visible(R.id.rsAccountSignOut, signedIn)
        visible(R.id.rsAccountSyncPanel, signedIn)
        visible(R.id.rsAccountResetSignedIn, signedIn && user?.email != null)
        visible(R.id.rsAccountProgress, busy)
        button(R.id.rsAccountSubmit).text = if (register) "Create account" else "Sign in"
        button(R.id.rsAccountSwitch).text = if (register) "Already registered? Sign in" else "New here? Create account"
        button(R.id.rsAccountContinue).text = if (signedIn) "Continue to RepStride" else "Continue locally"
        listOf(R.id.rsAccountSubmit, R.id.rsAccountSwitch, R.id.rsAccountReset, R.id.rsAccountSignOut, R.id.rsAccountContinue, R.id.rsAccountSyncNow, R.id.rsAccountResetSignedIn).forEach { button(it).isEnabled = !busy }
        email.isEnabled = !busy; password.isEnabled = !busy; confirm.isEnabled = !busy
        text(R.id.rsAccountMessage).text = if (!available) "Firebase is not configured. Local mode is available." else model.state.value?.message.orEmpty()
    }
}

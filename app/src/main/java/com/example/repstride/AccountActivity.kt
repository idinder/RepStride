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
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.firebase.auth.FirebaseAuth

class AccountActivity : AppCompatActivity() {
    private lateinit var model: AccountViewModel
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var confirm: EditText
    private var register = false
    private val authListener = FirebaseAuth.AuthStateListener {
        render()
        SyncScheduler.activate(applicationContext)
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
        button(R.id.rsAccountSignOut).setOnClickListener {
            MaterialAlertDialogBuilder(this).setTitle("Sign out?")
                .setMessage("Your account history remains stored on this device. Signing out switches to the separate guest history. Unsynchronised changes stay on this device until you sign in to this account again. Check the last successful sync in About before signing out.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sign out") { _, _ ->
                    register = false; email.text.clear(); password.text.clear(); confirm.text.clear()
                    model.signOut()
                }.show()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (model.state.value?.busy != true) finish()
            }
        })
        model.state.observe(this) { render() }
        render()
    }

    override fun onStart() {
        super.onStart()
        model.auth?.addAuthStateListener(authListener)
        render()
    }
    override fun onStop() {
        model.auth?.removeAuthStateListener(authListener)
        super.onStop()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("register", register)
        super.onSaveInstanceState(outState)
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
        val busy = model.state.value?.busy == true
        val available = model.auth != null
        val signedIn = user != null
        text(R.id.rsAccountTitle).text = if (signedIn) "My account" else if (register) "Create account" else "Welcome to RepStride"
        text(R.id.rsAccountIdentity).text = if (signedIn) "Signed in as ${user?.email ?: "Firebase user"}" else "Sign in for a separate local profile, or continue as guest."
        visible(R.id.rsAccountForm, !signedIn && available)
        visible(R.id.rsAccountConfirmBox, register && !signedIn)
        visible(R.id.rsAccountReset, !register && !signedIn)
        visible(R.id.rsAccountSignOut, signedIn)
        visible(R.id.rsAccountProgress, busy)
        button(R.id.rsAccountSubmit).text = if (register) "Create account" else "Sign in"
        button(R.id.rsAccountSwitch).text = if (register) "Already registered? Sign in" else "New here? Create account"
        button(R.id.rsAccountContinue).text = if (signedIn) "Continue to RepStride" else "Continue locally"
        listOf(R.id.rsAccountSubmit, R.id.rsAccountSwitch, R.id.rsAccountReset, R.id.rsAccountSignOut, R.id.rsAccountContinue).forEach { button(it).isEnabled = !busy }
        email.isEnabled = !busy; password.isEnabled = !busy; confirm.isEnabled = !busy
        text(R.id.rsAccountMessage).text = if (!available) "Firebase is not configured. Local mode is available." else model.state.value?.message.orEmpty()
    }
}

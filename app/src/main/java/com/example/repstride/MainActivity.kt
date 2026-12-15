package com.example.repstride

import android.os.Bundle
import android.content.Intent
import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import com.google.firebase.auth.FirebaseAuth
import com.google.android.material.bottomnavigation.BottomNavigationView

class MainActivity : AppCompatActivity() {
    private lateinit var bottomNavigation: BottomNavigationView
    private var shownOwner = ActiveProfile.key()
    // Only populated during an explicit dashboard navigation request.
    private var requestedArguments: Bundle? = null
    private val authListener = FirebaseAuth.AuthStateListener {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            refreshProfile()
            SyncScheduler.activate(applicationContext)
        }
    }

    override fun onStart() {
        super.onStart()
        ActiveProfile.auth()?.addAuthStateListener(authListener)
    }
    override fun onStop() {
        ActiveProfile.auth()?.removeAuthStateListener(authListener)
        super.onStop()
    }
    override fun onResume() {
        super.onResume()
        refreshProfile()
        RestAlerts.onReturnToApp(applicationContext, ActiveProfile.key())
        SyncScheduler.activate(applicationContext)
        handleWidgetIntent()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 48104) RestAlerts.refresh(applicationContext, ActiveProfile.key())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            RestAlerts.onReturnToApp(applicationContext, ActiveProfile.key())
            handleWidgetIntent()
        }
    }

    private fun handleWidgetIntent() {
        if (supportFragmentManager.isStateSaved) return
        when (intent?.action) {
            WidgetRefresh.OPEN_WEEK -> {
                intent.action = null
                val week = WidgetData.week()
                openWeekHistory(week.from, week.until - 1)
            }
            WidgetRefresh.OPEN_RECENT -> {
                intent.action = null
                navigateTo(R.id.nav_history, Bundle())
            }
        }
    }

    private fun refreshProfile() {
        val current = ActiveProfile.key()
        if (current == shownOwner || supportFragmentManager.isStateSaved) return
        RestAlerts.clear(applicationContext, shownOwner)
        shownOwner = current
        RestAlerts.refresh(applicationContext, current)
        // Recreate the current destination so previous-account views and drafts are discarded.
        showScreen(bottomNavigation.selectedItemId, force = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = ThemeSettings(this).load()
        super.onCreate(savedInstanceState)
        shownOwner = savedInstanceState?.getString("rs_shown_owner") ?: ActiveProfile.key()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        val root = findViewById<android.view.View>(R.id.main)
        bottomNavigation = findViewById(R.id.bottomNavigation)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            // Use the larger inset, not their sum, so fields remain reachable.
            view.setPadding(safe.left, safe.top, safe.right, maxOf(safe.bottom, keyboard.bottom))
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(root)

        bottomNavigation.setOnItemSelectedListener { item ->
            showScreen(item.itemId, force = requestedArguments != null, screenArguments = requestedArguments)
        }
        // Android restores the current fragment after rotation or theme changes.
        if (savedInstanceState == null) {
            showScreen(R.id.nav_home)
            val prefs = getSharedPreferences("repstride_account_ui", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("account_intro_opened", false)) {
                prefs.edit().putBoolean("account_intro_opened", true).apply()
                startActivity(Intent(this, AccountActivity::class.java))
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("rs_shown_owner", shownOwner)
        super.onSaveInstanceState(outState)
    }

    fun openTrack(running: Boolean = false) {
        navigateTo(R.id.nav_track, TrackFragment.startArguments(running))
    }

    fun openRunEditor(record: ActivityRecord, owner: String, duplicate: Boolean) {
        if (ActiveProfile.key() != owner || !record.isRun) return
        navigateTo(R.id.nav_track, TrackFragment.startArguments(true).apply {
            putString("rs_run_source", ActivityRecordCodec.encode(record).toString())
            putString("rs_run_owner",owner)
            putBoolean("rs_run_duplicate",duplicate)
        })
    }

    fun openWeekHistory(firstDay: Long, lastDay: Long) {
        navigateTo(R.id.nav_history, HistoryFragment.weekArguments(firstDay, lastDay))
    }

    fun openActivityHistory(recordId: String, owner: String) {
        if (ActiveProfile.key() != owner) return
        navigateTo(R.id.nav_history, HistoryFragment.activityArguments(recordId, owner))
    }

    private fun navigateTo(itemId: Int, args: Bundle) {
        if (supportFragmentManager.isStateSaved) return
        // NavigationBarView invokes the selection listener synchronously. Use the same
        // transaction for selection and explicit arguments; do not add a second fragment.
        if (bottomNavigation.selectedItemId == itemId) {
            showScreen(itemId, force = true, screenArguments = args)
        } else {
            requestedArguments = args
            try {
                bottomNavigation.selectedItemId = itemId
            } finally {
                requestedArguments = null
            }
        }
    }

    private fun showScreen(itemId: Int, force: Boolean = false, screenArguments: Bundle? = null): Boolean {
        val fragment: Fragment = when (itemId) {
            R.id.nav_home -> HomeFragment()
            R.id.nav_track -> TrackFragment()
            R.id.nav_history -> HistoryFragment()
            R.id.nav_about -> AboutFragment()
            else -> return false
        }
        val tag = itemId.toString()
        if (!force && supportFragmentManager.findFragmentById(R.id.fragmentContainer)?.tag == tag) return true
        if (screenArguments != null) fragment.arguments = screenArguments
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragmentContainer, fragment, tag)
            .commit()
        return true
    }
}

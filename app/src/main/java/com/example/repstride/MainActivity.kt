package com.example.repstride

import android.os.Bundle
import android.content.Intent
import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView

class MainActivity : AppCompatActivity() {
    private lateinit var bottomNavigation: BottomNavigationView

    override fun onCreate(savedInstanceState: Bundle?) {
        delegate.localNightMode = ThemeSettings(this).load()
        super.onCreate(savedInstanceState)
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
            showScreen(item.itemId)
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

    fun openTrack() {
        bottomNavigation.selectedItemId = R.id.nav_track
    }

    private fun showScreen(itemId: Int): Boolean {
        val fragment: Fragment = when (itemId) {
            R.id.nav_home -> HomeFragment()
            R.id.nav_track -> TrackFragment()
            R.id.nav_history -> HistoryFragment()
            R.id.nav_about -> AboutFragment()
            else -> return false
        }
        val tag = itemId.toString()
        if (supportFragmentManager.findFragmentById(R.id.fragmentContainer)?.tag == tag) return true
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(R.id.fragmentContainer, fragment, tag)
            .commit()
        return true
    }
}

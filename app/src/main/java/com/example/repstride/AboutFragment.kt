package com.example.repstride

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton

class AboutFragment : Fragment(R.layout.fragment_about) {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<MaterialButton>(R.id.rsOpenRepository).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.rs_repo_url))))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(requireContext(), "No browser is available.", Toast.LENGTH_LONG).show()
            } catch (_: SecurityException) {
                Toast.makeText(requireContext(), "Cannot open the repository on this device.", Toast.LENGTH_LONG).show()
            }
        }
        view.findViewById<MaterialButton>(R.id.rsOpenAccount).setOnClickListener {
            startActivity(Intent(requireContext(), AccountActivity::class.java))
        }
        val settings = ThemeSettings(requireContext())
        val group = view.findViewById<RadioGroup>(R.id.rsThemeChoice)
        fun buttonFor(mode: Int) = when (mode) {
            AppCompatDelegate.MODE_NIGHT_NO -> R.id.rsThemeLight
            AppCompatDelegate.MODE_NIGHT_YES -> R.id.rsThemeDark
            else -> R.id.rsThemeSystem
        }
        group.check(buttonFor(settings.load()))
        var restoring = false
        group.setOnCheckedChangeListener { _, checked ->
            if (!restoring) {
                val mode = when (checked) {
                    R.id.rsThemeLight -> AppCompatDelegate.MODE_NIGHT_NO
                    R.id.rsThemeDark -> AppCompatDelegate.MODE_NIGHT_YES
                    else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                }
                if (mode != settings.load()) {
                    if (settings.save(mode)) {
                        (activity as? AppCompatActivity)?.delegate?.localNightMode = mode
                    } else {
                        restoring = true
                        group.check(buttonFor(settings.load()))
                        restoring = false
                        Toast.makeText(requireContext(), "Could not save theme. Try again.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
}

package com.example.repstride

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RadioGroup
import android.widget.Toast
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collect
import java.text.DateFormat
import java.util.Date
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.google.android.material.button.MaterialButton

class AboutFragment : Fragment(R.layout.fragment_about) {
    override fun onResume() {
        super.onResume()
        val signedIn = ActiveProfile.key() != LocalActivityRepository.GUEST
        view?.findViewById<MaterialButton>(R.id.rsCopyGuestHistory)?.visibility = if (signedIn) View.VISIBLE else View.GONE
        view?.findViewById<MaterialButton>(R.id.rsSyncNow)?.visibility = if (signedIn) View.VISIBLE else View.GONE
        if (!signedIn) view?.findViewById<TextView>(R.id.rsSyncStatus)?.text = "Guest: local storage only."
    }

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
        val copy = view.findViewById<MaterialButton>(R.id.rsCopyGuestHistory)
        val sync = view.findViewById<MaterialButton>(R.id.rsSyncNow)
        val status = view.findViewById<TextView>(R.id.rsSyncStatus)
        val profile = ActiveProfile.key()
        status.text = if (profile == "guest") "Guest: local storage only." else "Checking sync status…"
        if (profile != "guest") {
            val dao = RepStrideDatabase.get(requireContext()).activities()
            viewLifecycleOwner.lifecycleScope.launch {
                viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    try {
                        dao.observeSyncState(profile).collect { state ->
                            if (ActiveProfile.key() != profile) return@collect
                            val last = state?.lastSuccessAt?.takeIf { it > 0L }?.let {
                                DateFormat.getDateTimeInstance().format(Date(it))
                            } ?: "Not yet completed"
                            val pending = if (state == null || state.pending) "Local changes may be pending." else "Local changes acknowledged at last completed pass."
                            status.text = "$pending\nLast successful sync: $last" +
                                (state?.lastError?.let { "\n$it" } ?: "") + "\nAutomatic sync when online."
                        }
                    } catch (e: CancellationException) { throw e }
                      catch (_: Exception) { status.text = "Sync status unavailable. Local history is retained." }
                }
            }
        }
        sync.setOnClickListener {
            val queued = SyncScheduler.request(requireContext(), ActiveProfile.key())
            Toast.makeText(requireContext(), if (queued) "Sync requested; runs when Android and network allow." else "Could not request sync. Check sign-in.", Toast.LENGTH_LONG).show()
        }
        copy.setOnClickListener {
            val owner = ActiveProfile.key()
            if (owner == LocalActivityRepository.GUEST) return@setOnClickListener
            val storage = StorageManager(requireContext(), owner)
            MaterialAlertDialogBuilder(requireContext()).setTitle("Copy guest history?")
                .setMessage("Only proceed if this guest history belongs to you. This one-time copy adds existing guest records to your signed-in account on this device. Guest records remain separate. Weekly goals are not copied. Automatic sync will upload account activities when online.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Copy") { _, _ ->
                    copy.isEnabled = false
                    viewLifecycleOwner.lifecycleScope.launch {
                        val message = try {
                            val result = storage.copyGuestOnce()
                            when {
                                result.alreadyImported -> "Guest history was already copied to this account."
                                result.inserted == 0 -> "No new guest activities to copy."
                                else -> "Copied ${result.inserted} activities locally. Sync scheduled when online."
                            }
                        } catch (e: CancellationException) { throw e }
                          catch (e: Exception) { "Could not copy history. Existing records remain unchanged." }
                        copy.isEnabled = true
                        if (ActiveProfile.key() == owner) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
                    }
                }.show()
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

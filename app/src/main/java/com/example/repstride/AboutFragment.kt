package com.example.repstride

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.RadioGroup
import android.widget.Toast
import android.widget.TextView
import kotlinx.coroutines.TimeoutCancellationException
import com.google.firebase.firestore.FirebaseFirestoreException
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.google.android.material.button.MaterialButton

class AboutFragment : Fragment(R.layout.fragment_about) {
    private var syncing = false
    override fun onResume() {
        super.onResume()
        val signedIn = ActiveProfile.key() != LocalActivityRepository.GUEST
        view?.findViewById<MaterialButton>(R.id.rsCopyGuestHistory)?.visibility = if (signedIn) View.VISIBLE else View.GONE
        view?.findViewById<MaterialButton>(R.id.rsSyncNow)?.visibility = if (signedIn) View.VISIBLE else View.GONE
        if (!syncing && !signedIn) view?.findViewById<TextView>(R.id.rsSyncStatus)?.text = "Guest: local storage only."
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
        status.text = if (ActiveProfile.key() == LocalActivityRepository.GUEST) "Guest: local storage only."
            else "Manual sync available. New changes stay on this device until you sync."
        sync.setOnClickListener {
            val owner = ActiveProfile.key()
            if (owner == LocalActivityRepository.GUEST || syncing) return@setOnClickListener
            syncing = true
            sync.isEnabled = false
            copy.isEnabled = false
            status.text = "Synchronising with Firestore…"
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val result = CloudActivitySync(requireContext()).sync(owner)
                    if (ActiveProfile.key() == owner) {
                        status.text = "Sync pass complete: ${result.uploaded} cloud writes, ${result.downloadedChanges} local changes. Sync again after new activity changes."
                    }
                } catch (_: TimeoutCancellationException) {
                    if (ActiveProfile.key() == owner) status.text = "Cloud request timed out. Local changes retained. Retry online."
                } catch (e: CancellationException) { throw e }
                  catch (e: Exception) {
                    if (ActiveProfile.key() == owner) status.text = when {
                        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Sync denied. Check your login and Firestore rules. Local changes retained."
                        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.UNAVAILABLE -> "Firestore unavailable. Local changes retained. Try again online."
                        else -> "Sync incomplete (${e.javaClass.simpleName}). Local changes retained; retry or check configuration."
                    }
                } finally {
                    syncing = false
                    sync.isEnabled = true
                    copy.isEnabled = true
                }
            }
        }
        copy.setOnClickListener {
            val owner = ActiveProfile.key()
            if (owner == LocalActivityRepository.GUEST) return@setOnClickListener
            val storage = StorageManager(requireContext(), owner)
            MaterialAlertDialogBuilder(requireContext()).setTitle("Copy guest history?")
                .setMessage("Only proceed if this guest history belongs to you. This one-time copy adds existing guest records to your signed-in account on this device. Guest records remain separate. Weekly goals are not copied. Use Sync now afterwards to upload account activities.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Copy") { _, _ ->
                    copy.isEnabled = false
                    viewLifecycleOwner.lifecycleScope.launch {
                        val message = try {
                            val result = storage.copyGuestOnce()
                            when {
                                result.alreadyImported -> "Guest history was already copied to this account."
                                result.inserted == 0 -> "No new guest activities to copy."
                                else -> "Copied ${result.inserted} activities locally. Use Sync now to upload."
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

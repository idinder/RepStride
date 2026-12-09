package com.example.repstride

import android.content.Context
import android.widget.TextView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object ReportSaver {
    fun bind(context: Context, lifecycle: LifecycleOwner, record: ActivityRecord, comparison: TextView,
             feedback: TextView, button: MaterialButton, share: MaterialButton) {
        val storage = StorageManager(context)
        val token = Any()
        button.tag = token
        fun current() = button.tag === token && ActiveProfile.key() == storage.owner
        share.setOnClickListener { if (current()) ShareManager.send(context, ShareText.activity(record)) }
        feedback.text = "Save to ${ActiveProfile.label(storage.owner)} history."
        button.text = "Save activity"
        button.isEnabled = true
        comparison.text = "Loading previous history…"
        lifecycle.lifecycleScope.launch {
            val result = try {
                val previous = storage.previousFor(record)
                withContext(Dispatchers.Default) { ActivityComparison.describe(record, previous) }
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) { "Previous history unavailable. Existing data has not been overwritten." }
            if (current()) comparison.text = result
        }
        button.setOnClickListener {
            if (!current()) return@setOnClickListener
            button.isEnabled = false
            feedback.text = "Saving activity…"
            lifecycle.lifecycleScope.launch {
                val success = try { storage.save(record) } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { false }
                if (!current()) return@launch
                button.isEnabled = !success
                button.text = if (success) "Saved to history" else "Save activity"
                feedback.text = if (success) "Activity saved on this device. Open History to view it."
                    else "Could not save. Existing history has not been replaced. Please retry."
            }
        }
    }
}

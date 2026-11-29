package com.example.repstride

import android.content.Context
import android.widget.TextView
import com.google.android.material.button.MaterialButton

/** Binds one generated report to one ID, making repeated save taps idempotent. */
object ReportSaver {
    fun bind(context: Context, record: ActivityRecord, comparison: TextView,
             feedback: TextView, button: MaterialButton, share: MaterialButton) {
        share.setOnClickListener { ShareManager.send(context, ShareText.activity(record)) }
        val storage = StorageManager(context)
        feedback.text = "Save this report to your activity history."
        button.text = "Save activity"
        button.isEnabled = true
        try {
            comparison.text = ActivityComparison.describe(record, storage.load())
        } catch (e: Exception) {
            comparison.text = "Previous history could not be read. Existing data will not be overwritten."
        }
        button.setOnClickListener {
            button.isEnabled = false
            try {
                if (storage.save(record)) {
                    button.text = "Saved to history"
                    feedback.text = "Activity saved. Open History to view it."
                } else {
                    button.isEnabled = true
                    feedback.text = "Could not save the activity. Please try again."
                }
            } catch (e: Exception) {
                button.isEnabled = true
                feedback.text = "Could not save: existing history is unreadable. Your saved data has not been replaced."
            }
        }
    }
}

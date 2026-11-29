package com.example.repstride

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.LayoutInflater
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.Locale

/** One stopwatch dialog at a time; Apply writes whole seconds to the selected set. */
class HoldStopwatchDialog(context: Context, private val onApply: (Int) -> Unit) {
    private val view = LayoutInflater.from(context).inflate(R.layout.dialog_rs_hold_stopwatch, null)
    private val time = view.findViewById<TextView>(R.id.rsHoldDisplay)
    private val status = view.findViewById<TextView>(R.id.rsHoldStatus)
    private val toggle = view.findViewById<MaterialButton>(R.id.rsHoldToggle)
    private val reset = view.findViewById<MaterialButton>(R.id.rsHoldReset)
    private val timer = HoldStopwatch()
    private val handler = Handler(Looper.getMainLooper())
    private val dialog = MaterialAlertDialogBuilder(context).setTitle("Time this set")
        .setView(view).setNegativeButton("Cancel", null).setPositiveButton("Use time", null).create()
    private fun now() = SystemClock.elapsedRealtime()
    private val tick = object : Runnable {
        override fun run() { render(); if (dialog.isShowing && timer.running(now())) handler.postDelayed(this, 100L) }
    }
    fun show() {
        dialog.setOnDismissListener { handler.removeCallbacks(tick); timer.pause(now()) }
        dialog.show()
        toggle.setOnClickListener {
            val t = now()
            if (timer.running(t)) timer.pause(t) else timer.start(t)
            schedule()
        }
        reset.setOnClickListener { timer.reset(); schedule() }
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val t = now()
            timer.pause(t)
            val seconds = timer.seconds(t)
            if (seconds >= 1) { onApply(seconds); dialog.dismiss() } else schedule()
        }
        schedule()
    }
    private fun schedule() { handler.removeCallbacks(tick); tick.run() }
    private fun render() {
        val t = now()
        val seconds = timer.seconds(t)
        val running = timer.running(t)
        if (seconds == 600) timer.pause(t)
        time.text = String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
        toggle.text = when { running -> "Pause"; seconds > 0 -> "Resume"; else -> "Start" }
        toggle.isEnabled = seconds < 600
        status.text = when { seconds == 600 -> "Maximum set duration reached"; running -> "Timing your hold"; seconds > 0 -> "Paused"; else -> "Ready" }
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).isEnabled = seconds >= 1
    }
    fun dismiss() { handler.removeCallbacks(tick); dialog.dismiss() }
}

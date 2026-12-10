package com.example.repstride

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Locale

class RestTimerController(private val root: View, state: Bundle?) {
    private val input = root.findViewById<TextInputEditText>(R.id.rsRestSeconds)
    private val field = root.findViewById<TextInputLayout>(R.id.rsRestField)
    private val display = root.findViewById<TextView>(R.id.rsRestDisplay)
    private val status = root.findViewById<TextView>(R.id.rsRestStatus)
    private val start = root.findViewById<MaterialButton>(R.id.rsRestStart)
    private val reset = root.findViewById<MaterialButton>(R.id.rsRestReset)
    private val toggle = root.findViewById<MaterialButton>(R.id.rsRestToggle)
    private val panel = root.findViewById<View>(R.id.rsRestPanel)
    private var expanded = state?.getBoolean("expanded") ?: false
    private val handler = Handler(Looper.getMainLooper())
    private var timer = state?.let {
        val duration = it.getLong("duration", 60000L).coerceIn(5000L, 600000L)
        RestTimer(duration, it.getLong("left", duration).coerceIn(0L, duration),
            it.getLong("deadline", -1L).takeIf { d -> d >= 0 })
    } ?: RestTimer()
    private var active = false
    private var hasStarted = state?.getBoolean("started") ?: false
    private val tick = object : Runnable {
        override fun run() { render(); if (active && timer.running(now())) handler.postDelayed(this, 200L) }
    }
    private fun now() = SystemClock.elapsedRealtime()
    init {
        input.setText(state?.getString("input") ?: (timer.durationMs / 1000).toString())
        toggle.setOnClickListener {
            expanded = !expanded
            updateExpansion()
            render()
        }
        updateExpansion()
        start.setOnClickListener {
            val time = now()
            if (timer.running(time)) timer.pause(time)
            else {
                if (!hasStarted || timer.remaining(time) == 0L) {
                    val value = GoalCalculator.whole(input.text?.toString().orEmpty(), 600)
                    if (value == null || value < 5) { field.error = "Enter 5–600 whole seconds."; return@setOnClickListener }
                    field.error = null
                    timer = RestTimer(value * 1000L)
                }
                hasStarted = true
                timer.start(time)
            }
            schedule()
        }
        reset.setOnClickListener {
            timer.reset(); hasStarted = false; field.error = null
            schedule()
        }
        render()
    }
    private fun updateExpansion() {
        panel.visibility = if (expanded) View.VISIBLE else View.GONE
        toggle.setIconResource(if (expanded) R.drawable.rs_ic_expand_less else R.drawable.rs_ic_expand_more)
    }
    private fun render() {
        val time = now()
        val running = timer.running(time)
        val remaining = timer.remaining(time)
        val finished = hasStarted && remaining == 0L
        val seconds = timer.displaySeconds(time)
        display.text = String.format(Locale.ENGLISH, "%02d:%02d", seconds / 60, seconds % 60)
        val header = if (hasStarted) "Rest timer · ${display.text}" else "Rest timer"
        if (toggle.text.toString() != header) toggle.text = header
        toggle.contentDescription = "$header, ${if (expanded) "collapse" else "expand"} rest timer"
        start.text = when { running -> "Pause"; finished -> "Start again"; hasStarted -> "Resume"; else -> "Start" }
        val message = when { running -> "Rest timer running"; finished -> "Rest complete"; hasStarted -> "Paused"; else -> "Ready" }
        if (status.text.toString() != message) status.text = message
        field.isEnabled = !hasStarted || finished
    }
    private fun schedule() { handler.removeCallbacks(tick); render(); if (active && timer.running(now())) handler.postDelayed(tick, 200L) }
    fun resume() { active = true; schedule() }
    fun suspendUpdates() { active = false; handler.removeCallbacks(tick) }
    fun save(): Bundle = Bundle().apply {
        putLong("duration", timer.durationMs); putLong("left", timer.remaining(now()))
        putLong("deadline", timer.deadline() ?: -1L); putBoolean("started", hasStarted)
        putString("input", input.text?.toString().orEmpty())
        putBoolean("expanded", expanded)
    }
}

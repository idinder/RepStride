package com.example.repstride

import android.Manifest
import android.app.Activity
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import androidx.core.app.ActivityCompat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Locale

class RestTimerController(private val root: View, state: Bundle?, private val owner: String) {
    private val store = BackgroundRestStore(root.context, owner)
    private val restored = store.load()
    private var persistenceFailed = false
    private fun ownsTimer() = ActiveProfile.key() == owner
    private val input = root.findViewById<TextInputEditText>(R.id.rsRestSeconds)
    private val field = root.findViewById<TextInputLayout>(R.id.rsRestField)
    private val display = root.findViewById<TextView>(R.id.rsRestDisplay)
    private val status = root.findViewById<TextView>(R.id.rsRestStatus)
    private val start = root.findViewById<MaterialButton>(R.id.rsRestStart)
    private val reset = root.findViewById<MaterialButton>(R.id.rsRestReset)
    private val toggle = root.findViewById<MaterialButton>(R.id.rsRestToggle)
    private val panel = root.findViewById<View>(R.id.rsRestPanel)
    private val presets = listOf(R.id.rsRestOne, R.id.rsRestTwo, R.id.rsRestThree).map { root.findViewById<MaterialButton>(it) }
    private val notificationAccess = root.findViewById<MaterialButton>(R.id.rsRestNotificationAccess)
    private val exactAccess = root.findViewById<MaterialButton>(R.id.rsRestExactAccess)
    private val fullScreen = root.findViewById<android.widget.CheckBox>(R.id.rsRestFullScreen)
    private val overlayAccess = root.findViewById<MaterialButton>(R.id.rsRestOverlayAccess)
    private val fullIntentAccess = root.findViewById<MaterialButton>(R.id.rsRestFullIntentAccess)
    private var expanded = restored?.expanded ?: state?.getBoolean("expanded") ?: false
    private val handler = Handler(Looper.getMainLooper())
    private var timer = restored?.timerAt(store.clock()) ?: state?.let {
        val duration = it.getLong("duration", RestAlertPolicy.DEFAULT_SECONDS * 1000L).coerceIn(5000L, 600000L)
        RestTimer(duration, it.getLong("left", duration).coerceIn(0L, duration),
            it.getLong("deadline", -1L).takeIf { d -> d >= 0 })
    } ?: RestTimer(RestAlertPolicy.DEFAULT_SECONDS * 1000L)
    private var active = false
    private var hasStarted = restored?.started ?: state?.getBoolean("started") ?: false
    private val tick = object : Runnable {
        override fun run() { render(); if (active && timer.running(now())) handler.postDelayed(this, 200L) }
    }
    private fun now() = SystemClock.elapsedRealtime()
    init {
        input.setText(restored?.inputMinutes ?: RestMinutes.restore(state?.getString("input"), state?.getBoolean("inputMinutes") == true, (timer.durationMs / 1000).toInt()))
        presets.forEachIndexed { index, button ->
            button.setOnClickListener { useDuration(RestAlertPolicy.presets[index]) }
        }
        notificationAccess.setOnClickListener {
            if (!ownsTimer()) return@setOnClickListener
            val activity = generateSequence(root.context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
            val permissionPrefs = root.context.getSharedPreferences("repstride_rest_alert_ui", android.content.Context.MODE_PRIVATE)
            if (Build.VERSION.SDK_INT >= 33 && activity != null && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                (!permissionPrefs.getBoolean("asked", false) || ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS))) {
                permissionPrefs.edit().putBoolean("asked", true).apply()
                ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 48104)
            } else {
                root.context.startActivity(RestAlerts.notificationSettings(root.context))
            }
        }
        exactAccess.setOnClickListener {
            if (ownsTimer() && Build.VERSION.SDK_INT >= 31 && !RestAlerts.exactAllowed(root.context)) {
                try { root.context.startActivity(RestAlerts.exactSettings(root.context)) }
                catch (_: android.content.ActivityNotFoundException) { field.error = "Open Settings > Alarms & reminders to allow timely alerts." }
            }
        }
        fullScreen.isChecked = RestFullScreen.enabled(root.context)
        fullScreen.setOnCheckedChangeListener { _, checked ->
            if (ownsTimer()) { RestFullScreen.setEnabled(root.context, checked); render() }
        }
        overlayAccess.setOnClickListener {
            if (ownsTimer()) try { root.context.startActivity(RestFullScreen.overlaySettings(root.context)) }
            catch (_: android.content.ActivityNotFoundException) { field.error = "Open Settings > Appear on top." }
        }
        fullIntentAccess.setOnClickListener {
            if (ownsTimer() && Build.VERSION.SDK_INT >= 34) try { root.context.startActivity(RestFullScreen.fullIntentSettings(root.context)) }
            catch (_: android.content.ActivityNotFoundException) { field.error = "Open Settings > Full screen alerts." }
        }
        toggle.setOnClickListener {
            if (!ownsTimer()) return@setOnClickListener
            expanded = !expanded
            updateExpansion()
            persist()
            render()
        }
        updateExpansion()
        start.setOnClickListener {
            if (!ownsTimer()) return@setOnClickListener
            val time = now()
            if (timer.running(time)) timer.pause(time)
            else {
                if (!hasStarted || timer.remaining(time) == 0L) {
                    val value = RestMinutes.parse(input.text?.toString().orEmpty())
                    if (value == null) { field.error = RestMinutes.ERROR; return@setOnClickListener }
                    field.error = null
                    timer = RestTimer(value * 1000L)
                }
                hasStarted = true
                timer.start(time)
            }
            persist(changed = true); schedule()
        }
        reset.setOnClickListener {
            if (!ownsTimer()) return@setOnClickListener
            timer.reset(); hasStarted = false; field.error = null
            persist(changed = true); schedule()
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
        if (finished && ownsTimer()) RestAlerts.finish(root.context, owner)
        val seconds = timer.displaySeconds(time)
        val countdown = String.format(Locale.ENGLISH, "%02d:%02d", seconds / 60, seconds % 60)
        display.text = countdown
        root.findViewById<TextView>(R.id.rsQuickRestStatus)?.apply {
            visibility=if(hasStarted) View.VISIBLE else View.GONE
            text=when { running -> "Rest · $countdown"; finished -> "Rest complete"; else -> "Rest paused · $countdown" }
        }
        val header = if (hasStarted) "Rest timer · ${display.text}" else "Rest timer"
        if (toggle.text.toString() != header) toggle.text = header
        toggle.contentDescription = "$header, ${if (expanded) "collapse" else "expand"} rest timer"
        start.text = when { running -> "Pause"; finished -> "Start again"; hasStarted -> "Resume"; else -> "Start" }
        val message = when { running -> "Rest timer running"; finished -> "Rest complete"; hasStarted -> "Paused"; else -> "Ready" }
        val visibleMessage = if (persistenceFailed) "$message · Could not save timer state" else message
        if (status.text.toString() != visibleMessage) status.text = visibleMessage
        field.isEnabled = !hasStarted || finished
        val selectedSeconds = RestMinutes.parse(input.text?.toString().orEmpty())
        presets.forEachIndexed { index, button ->
            button.isEnabled = field.isEnabled
            val selected = selectedSeconds == RestAlertPolicy.presets[index]
            button.isSelected = selected
            button.text = "${if (selected) "✓ " else ""}${RestAlertPolicy.presets[index] / 60} min"
            button.contentDescription = "${RestAlertPolicy.presets[index] / 60} minutes${if (selected) ", selected" else ""}"
        }
        notificationAccess.visibility = if (RestAlerts.notificationAllowed(root.context)) View.GONE else View.VISIBLE
        exactAccess.visibility = if (RestAlerts.exactAllowed(root.context)) View.GONE else View.VISIBLE
        val full = RestFullScreen.enabled(root.context)
        overlayAccess.visibility = if (full && Build.VERSION.SDK_INT >= 26 && !RestFullScreen.overlayPermission(root.context)) View.VISIBLE else View.GONE
        fullIntentAccess.visibility = if (full && !RestFullScreen.fullIntentPermission(root.context)) View.VISIBLE else View.GONE
    }
    private fun schedule() { handler.removeCallbacks(tick); render(); if (active && timer.running(now())) handler.postDelayed(tick, 200L) }
    fun useDuration(seconds:Int):Boolean {
        if(!ownsTimer() || seconds !in 5..600 || (hasStarted && timer.remaining(now())>0))return false
        timer=RestTimer(seconds*1000L);hasStarted=false;input.setText(RestMinutes.format(seconds));field.error=null;expanded=true;updateExpansion();persist(changed = true);schedule();return true
    }
    /** Do not reset an ongoing or paused countdown. No automatic starts on restored data. */
    fun startAfterSet(preferred:Int?):Boolean {
        val time=now()
        if(!ownsTimer() || (hasStarted && timer.remaining(time)>0)) return false
        val seconds=RestMinutes.resolve(preferred,input.text?.toString().orEmpty()) ?: return false
        timer=RestTimer(seconds*1000L);input.setText(RestMinutes.format(seconds));field.error=null
        hasStarted=true;timer.start(time);persist(changed = true);schedule();return true
    }
    private fun persist(changed: Boolean = false) {
        if (!ownsTimer()) return
        persistenceFailed = try {
            // If the deadline elapsed just as the screen was left, deliver completion before replacing the snapshot.
            if (!changed) RestAlerts.finish(root.context, owner)
            val snapshot = BackgroundRestState.capture(timer, hasStarted, input.text?.toString().orEmpty(), expanded, store.clock())
            !store.save(if (changed) snapshot else RestFullScreenPolicy.retainCompletion(store.load(), snapshot))
        } catch (_: Exception) { true }
        if (!persistenceFailed) {
            if (changed) RestAlerts.changed(root.context, owner)
            else RestAlerts.refresh(root.context, owner)
        }
    }
    fun resume() { active = ownsTimer(); if (active) RestAlerts.refresh(root.context, owner); schedule() }
    fun suspendUpdates() {
        // Stop UI work, never the countdown. Persist only once on leaving the visible screen.
        if (active) persist()
        active = false
        handler.removeCallbacks(tick)
    }
    fun save(): Bundle = Bundle().apply {
        putLong("duration", timer.durationMs); putLong("left", timer.remaining(now()))
        putLong("deadline", timer.deadline() ?: -1L); putBoolean("started", hasStarted)
        putString("input", input.text?.toString().orEmpty())
        putBoolean("inputMinutes", true)
        putBoolean("expanded", expanded)
    }
}

package com.example.repstride

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Main-thread only. One finite effect, never a repeating vibration or background loop. */
object RestVibration {
    private var active: RestVibrationWindow? = null
    private var motor: Vibrator? = null

    @Suppress("DEPRECATION")
    fun start(context: Context, owner: String, token: Long) {
        if (!RestFullScreen.current(context, owner, token)) return
        val now = SystemClock.elapsedRealtime()
        // The same completion is never replayed by opening or recreating the alert.
        if (active?.let { it.owner == owner && it.completion == token } == true) return
        cancelActive()
        try {
            val c = context.applicationContext
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                (c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (vibrator == null || !vibrator.hasVibrator()) return
            val duration = RestVibrationWindow.DURATION_MS
            val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            if (Build.VERSION.SDK_INT >= 33) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE),
                    VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_ALARM).build())
            } else if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE), audio)
            } else vibrator.vibrate(duration, audio)
            motor = vibrator
            active = RestVibrationWindow(owner, token, now)
        } catch (_: RuntimeException) { motor = null; active = null }
    }
    fun isActive(owner: String, token: Long): Boolean =
        active?.canStop(owner, token, SystemClock.elapsedRealtime()) == true
    fun stop(owner: String, token: Long) {
        if (active?.let { it.owner == owner && it.completion == token } == true) cancelActive()
    }
    fun clear(owner: String) { if (active?.owner == owner) cancelActive() }
    private fun cancelActive() {
        if ((active?.remaining(SystemClock.elapsedRealtime()) ?: 0L) > 0L) {
            try { motor?.cancel() } catch (_: RuntimeException) { }
        }
        active = null; motor = null
    }
}

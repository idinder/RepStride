package com.example.repstride

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/** Device-local and account-scoped; no activity or template records are changed. */
class BackgroundRestStore(context: Context, owner: String) {
    private val prefs = context.applicationContext.getSharedPreferences("repstride_background_rest_v1", Context.MODE_PRIVATE)
    private val prefix = "$owner:"
    private val bootCount = try {
        Settings.Global.getInt(context.contentResolver, "boot_count", -1)
    } catch (_: Exception) { -1 }
    fun clock() = RestClock(SystemClock.elapsedRealtime(), System.currentTimeMillis(), bootCount)
    fun load(): BackgroundRestState? = try {
        if (!prefs.contains(prefix + "duration")) null else BackgroundRestState(
            prefs.getLong(prefix + "duration", 120000L), prefs.getLong(prefix + "left", 120000L),
            prefs.getBoolean(prefix + "running", false), prefs.getBoolean(prefix + "started", false),
            prefs.getString(prefix + "input", "2") ?: "2", prefs.getBoolean(prefix + "expanded", false),
            RestClock(prefs.getLong(prefix + "elapsed", 0L), prefs.getLong(prefix + "wall", 0L), prefs.getInt(prefix + "boot", -1))
        )
    } catch (_: Exception) { null }
    fun save(s: BackgroundRestState): Boolean = prefs.edit()
        .putLong(prefix + "duration", s.durationMs).putLong(prefix + "left", s.remainingMs)
        .putBoolean(prefix + "running", s.running).putBoolean(prefix + "started", s.started)
        .putString(prefix + "input", s.inputMinutes).putBoolean(prefix + "expanded", s.expanded)
        .putLong(prefix + "elapsed", s.savedAt.elapsedMs).putLong(prefix + "wall", s.savedAt.wallMs)
        .putInt(prefix + "boot", s.savedAt.bootCount).commit()
}

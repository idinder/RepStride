package com.example.repstride

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/** All entry points execute on the main thread. An alarm survives ordinary process death. */
object RestAlerts {
    private const val TIMER_CHANNEL = "repstrides_rest_running_v1"
    private const val LEGACY_DONE_CHANNEL = "repstrides_rest_done_v1"
    private const val DONE_CHANNEL = "repstrides_rest_done_v2"
    private const val RUN_ID = 48101
    private const val DONE_ID = 48102
    private const val ACTION = "com.example.repstride.REST_FINISHED"
    private const val STOP_ACTION = "com.example.repstride.REST_STOP_VIBRATION"
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var pendingOwner: String? = null
    private fun manager(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private fun alarms(c: Context) = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    fun notificationAllowed(c: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            (Build.VERSION.SDK_INT < 24 || manager(c).areNotificationsEnabled())
    fun exactAllowed(c: Context): Boolean = Build.VERSION.SDK_INT < 31 || alarms(c).canScheduleExactAlarms()
    fun notificationSettings(c: Context): Intent = if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
    } else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))
    fun exactSettings(c: Context) = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${c.packageName}"))
    private fun channels(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            manager(c).createNotificationChannel(NotificationChannel(TIMER_CHANNEL, "Rest countdown", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Live countdown during workout rest"; setSound(null, null); enableVibration(false)
            })
            // Existing channel vibration cannot be changed programmatically. Use a sound-only
            // completion channel, retaining the prior importance/sound where available.
            val previous = manager(c).getNotificationChannel(LEGACY_DONE_CHANNEL)
            manager(c).createNotificationChannel(NotificationChannel(DONE_CHANNEL, "Rest complete (5-second alert)", previous?.importance ?: NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Workout rest completion; vibration is controlled by the rest alert"
                enableVibration(false)
                if (previous != null) setSound(previous.sound, previous.audioAttributes)
                else setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
            })
        }
    }
    private fun alarmIntent(c: Context, owner: String): PendingIntent = PendingIntent.getBroadcast(c, 0,
        Intent(c, RestAlarmReceiver::class.java).setAction(ACTION)
            .setData(Uri.Builder().scheme("repstrides-rest").authority("timer").appendPath(owner).build())
            .putExtra("owner", owner), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun openApp(c: Context): PendingIntent = PendingIntent.getActivity(c, 48103,
        Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    @Suppress("DEPRECATION")
    private fun builder(c: Context, channel: String): Notification.Builder =
        (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, channel) else Notification.Builder(c))
            .setSmallIcon(R.drawable.rs_ic_rest_notification).setContentIntent(openApp(c))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
    private fun cancelSchedule(c: Context, owner: String) {
        alarms(c).cancel(alarmIntent(c, owner))
        if (pendingOwner == owner) { pending?.let { handler.removeCallbacks(it) }; pending = null; pendingOwner = null }
    }
    fun clear(c: Context, owner: String) {
        RestVibration.clear(owner); RestFullScreen.hide(owner); cancelSchedule(c, owner); manager(c).cancel(owner, RUN_ID); manager(c).cancel(owner, DONE_ID)
    }
    /** Refresh first so an elapsed deadline is handled, then silence any completion vibration.
     * Do not clear the running alarm, timer state, or completion alert on app return. */
    fun onReturnToApp(c: Context, owner: String) {
        try { refresh(c, owner) } finally { RestVibration.clear(owner) }
    }
    /** On a user start/pause/reset, remove the old notification before scheduling the new state. */
    fun changed(c: Context, owner: String) {
        clear(c, owner); refresh(c, owner)
    }
    @Suppress("DEPRECATION")
    fun refresh(context: Context, owner: String) {
        val c = context.applicationContext
        if (ActiveProfile.key() != owner) { clear(c, owner); return }
        val store = BackgroundRestStore(c, owner)
        val state = store.load() ?: return
        val clock = store.clock()
        if (!state.running) { cancelSchedule(c, owner); manager(c).cancel(owner, RUN_ID); return }
        val left = state.remainingAt(clock)
        if (left == 0L) { finish(c, owner); return }
        // OS chronometer uses the saved countdown deadline; no per-second background writes.
        channels(c)
        if (notificationAllowed(c)) {
            val note = builder(c, TIMER_CHANNEL).setContentTitle("RepStrides · Rest timer")
                .setContentText("Rest in progress").setOngoing(true).setOnlyAlertOnce(true)
                .setPriority(Notification.PRIORITY_LOW).setWhen(clock.wallMs + left)
                .setShowWhen(true).setUsesChronometer(true)
            if (Build.VERSION.SDK_INT >= 24) note.setChronometerCountDown(true)
            if (Build.VERSION.SDK_INT >= 26) note.setTimeoutAfter(left + 1000L)
            try { manager(c).notify(owner, RUN_ID, note.build()) } catch (_: SecurityException) { }
        }
        cancelSchedule(c, owner)
        val deadline = clock.elapsedMs + left
        val intent = alarmIntent(c, owner)
        try {
            if (exactAllowed(c)) {
                if (Build.VERSION.SDK_INT >= 23) alarms(c).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, intent)
                else alarms(c).setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, intent)
            } else if (Build.VERSION.SDK_INT >= 23) alarms(c).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, intent)
            else alarms(c).set(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, intent)
        } catch (_: SecurityException) {
            // Exact access may have been revoked between checking and scheduling.
            if (Build.VERSION.SDK_INT >= 23) alarms(c).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, intent)
            else alarms(c).set(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, intent)
        }
        // Responsive fallback while the process is alive. Alarm covers ordinary process death/sleep.
        pendingOwner = owner
        val task = Runnable { finish(c, owner) }
        pending = task; handler.postDelayed(task, left)
    }
    @Suppress("DEPRECATION")
    fun finish(context: Context, owner: String) {
        val c = context.applicationContext
        if (ActiveProfile.key() != owner) { clear(c, owner); return }
        val store = BackgroundRestStore(c, owner)
        val state = store.load() ?: return
        val now = store.clock()
        if (!state.running) return // already handled, paused or reset
        if (state.remainingAt(now) > 0L) return // stale alarm from a previous countdown
        val finished = RestAlertPolicy.finished(state, now)
        // Reboot-expired snapshots are not real completion alarms.
        if (finished == null) { store.save(state.copy(remainingMs = 0L, running = false, savedAt = now)); clear(c, owner); return }
        if (!store.save(finished)) return // persist first: prevents duplicate completion from UI + alarm
        cancelSchedule(c, owner); manager(c).cancel(owner, RUN_ID)
        channels(c)
        val token = finished.savedAt.elapsedMs
        val enabled = RestFullScreen.enabled(c)
        // Use a finite alarm vibration, not an uncancellable channel vibration pattern.
        if (notificationAllowed(c) && (Build.VERSION.SDK_INT < 26 ||
                manager(c).getNotificationChannel(DONE_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)) {
            RestVibration.start(c, owner, token)
        }
        val overlayShown = RestFullScreen.showOverlay(c, owner, token)
        if (notificationAllowed(c)) {
            val note = builder(c, DONE_CHANNEL).setContentTitle("Rest complete!")
                .setContentText("Time for your next set.").setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_SOUND)
                .setCategory(Notification.CATEGORY_REMINDER)
            if (enabled) {
                val screen = completionIntent(c, owner, token)
                // A user tapping the notification returns to MainActivity; only the
                // system full-screen alarm launches the completion activity.
                note.setCategory(Notification.CATEGORY_ALARM)
                if (!overlayShown && RestFullScreen.fullIntentPermission(c)) note.setFullScreenIntent(screen, true)
            }
            try { manager(c).notify(owner, DONE_ID, note.build()) } catch (_: SecurityException) { }
        }
    }
    fun dismissCompletion(c: Context, owner: String, token: Long) {
        RestVibration.stop(owner, token)
        if (RestFullScreen.current(c, owner, token)) manager(c).cancel(owner, DONE_ID)
    }
    private fun completionIntent(c: Context, owner: String, token: Long): PendingIntent = PendingIntent.getActivity(c, 48105,
        Intent(c, RestCompleteActivity::class.java).setData(Uri.Builder().scheme("repstrides-rest").authority("complete").appendPath(owner).appendPath(token.toString()).build())
            .putExtra("owner", owner).putExtra("completion", token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun receive(c: Context, intent: Intent) {
        // Accept an old notification action posted by the previous release.
        if (intent.action == STOP_ACTION) {
            val owner = intent.getStringExtra("owner") ?: return
            val token = intent.getLongExtra("completion", -1L)
            if (token >= 0L && intent.data?.authority == "stop" && intent.data?.pathSegments == listOf(owner, token.toString()) &&
                RestFullScreen.current(c, owner, token)) RestVibration.stop(owner, token)
            return
        }
        if (intent.action != ACTION) return
        val owner = intent.getStringExtra("owner") ?: return
        if (intent.data?.lastPathSegment != owner) return
        finish(c, owner)
    }
}

class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { RestAlerts.receive(context, intent) }
}

package com.example.repstride

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class ThisWeekWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetRefresh.request(context)
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle?) {
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions)
        WidgetRefresh.request(context)
    }
}
class RecentActivitiesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetRefresh.request(context)
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: Bundle?) {
        super.onAppWidgetOptionsChanged(context, manager, id, newOptions)
        WidgetRefresh.request(context)
    }
}

/** Updates only installed widgets, without any network constraint or additional Firebase reads. */
object WidgetRefresh {
    const val OPEN_WEEK = "com.example.repstride.widget.OPEN_WEEK"
    const val OPEN_RECENT = "com.example.repstride.widget.OPEN_RECENT"
    private const val WORK = "repstrides-widget-refresh"
    private const val PREFS = "repstrides_widget_state"
    private const val OWNER = "rendered_owner"

    private fun ids(context: Context, week: Boolean): IntArray = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, if (week) ThisWeekWidget::class.java else RecentActivitiesWidget::class.java))
    fun installed(context: Context) = ids(context, true).isNotEmpty() || ids(context, false).isNotEmpty()

    @Synchronized fun request(context: Context) {
        val app = context.applicationContext
        try {
            if (!installed(app)) return
            val owner = ActiveProfile.key()
            // Clear cached previous-profile content immediately, before any asynchronous read.
            if (app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(OWNER, null) != owner) {
                render(app, null, emptyList(), "Updating…")
            }
            WorkManager.getInstance(app).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<WidgetRefreshWorker>().build())
        } catch (_: Exception) {
            Log.w("RepStridesWidget", "Widget refresh could not be scheduled.")
        }
    }

    @Synchronized fun publish(context: Context, owner: String, summary: DashboardSummary?, recent: List<ActivityRecord>, error: String? = null) {
        if (ActiveProfile.key() != owner) return
        render(context, summary, recent, error)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(OWNER, owner).apply()
    }

    private fun launch(context: Context, week: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = if (week) OPEN_WEEK else OPEN_RECENT
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(context, if (week) 2501 else 2502, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    // Android 12+ selects a layout by available width AND height. A short
    // widget shows only as many recent records as can fit comfortably.
    private fun responsive(manager: AppWidgetManager, id: Int, create: (Boolean, Boolean, Int) -> RemoteViews): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RemoteViews(mapOf(
                SizeF(100f, 40f) to create(true, true, 1),
                SizeF(100f, 56f) to create(true, true, 2),
                SizeF(100f, 76f) to create(true, true, 3),
                SizeF(180f, 40f) to create(false, true, 1),
                SizeF(180f, 56f) to create(false, true, 2),
                SizeF(180f, 76f) to create(false, true, 3),
                SizeF(100f, 100f) to create(true, false, 3),
                SizeF(180f, 100f) to create(false, false, 3)
            ))
        }
        val options = manager.getAppWidgetOptions(id)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val count = when {
            height >= 76 -> 3
            height >= 56 -> 2
            else -> 1
        }
        return create(width < 180, height < 100, count)
    }

    private fun render(context: Context, summary: DashboardSummary?, recent: List<ActivityRecord>, status: String?) {
        val manager = AppWidgetManager.getInstance(context)
        for (id in ids(context, true)) {
            val views = responsive(manager, id) { compact, short, _ ->
                val v = RemoteViews(context.packageName, when {
                    short -> R.layout.rs_widget_week_short
                    compact -> R.layout.rs_widget_week_compact
                    else -> R.layout.rs_widget_week
                })
                v.setOnClickPendingIntent(R.id.rsWidgetWeekRoot, launch(context, true))
                v.setTextViewText(R.id.rsWidgetSessions, summary?.let { WidgetData.sessionText(it.sessions) } ?: if (short) (status ?: "Updating…") else "—")
                v.setTextViewText(R.id.rsWidgetBreakdown, status ?: summary?.let {
                    if (compact) "${it.runSessions} run/walk\n${it.workoutSessions} workouts"
                    else "${it.runSessions} runs/walks · ${it.workoutSessions} workouts"
                } ?: "Updating…")
                v.setTextViewText(R.id.rsWidgetDistance, summary?.let { "${ActivityRecord.decimal(it.distanceKm)} km" } ?: "— km")
                v.setTextViewText(R.id.rsWidgetReps, summary?.let { "${it.repetitions} reps" } ?: "— reps")
                v
            }
            manager.updateAppWidget(id, views)
        }
        for (id in ids(context, false)) {
            val views = responsive(manager, id) { compact, short, maxRows ->
                val v = RemoteViews(context.packageName, when {
                    short -> R.layout.rs_widget_recent_short
                    compact -> R.layout.rs_widget_recent_compact
                    else -> R.layout.rs_widget_recent
                })
                v.setOnClickPendingIntent(R.id.rsWidgetRecentRoot, launch(context, false))
                val rows = intArrayOf(R.id.rsWidgetRow1, R.id.rsWidgetRow2, R.id.rsWidgetRow3)
                val names = intArrayOf(R.id.rsWidgetName1, R.id.rsWidgetName2, R.id.rsWidgetName3)
                val details = intArrayOf(R.id.rsWidgetDetail1, R.id.rsWidgetDetail2, R.id.rsWidgetDetail3)
                val icons = intArrayOf(R.id.rsWidgetIcon1, R.id.rsWidgetIcon2, R.id.rsWidgetIcon3)
                for (i in rows.indices) {
                    val r = if (i < maxRows) recent.getOrNull(i) else null
                    v.setViewVisibility(rows[i], if (r == null) View.GONE else View.VISIBLE)
                    v.setTextViewText(names[i], r?.title.orEmpty())
                    v.setTextViewText(details[i], r?.let(WidgetData::compact).orEmpty())
                    v.setImageViewResource(icons[i], if (r?.isRun == true) R.drawable.rs_widget_run else R.drawable.rs_widget_strength)
                }
                v.setViewVisibility(R.id.rsWidgetRecentEmpty, if (recent.isEmpty()) View.VISIBLE else View.GONE)
                v.setTextViewText(R.id.rsWidgetRecentEmpty, status ?: "No activities yet · Tap to open")
                v
            }
            manager.updateAppWidget(id, views)
        }
    }
}

class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext
        if (!WidgetRefresh.installed(app)) return@withContext Result.success()
        val owner = ActiveProfile.key()
        try {
            val db = RepStrideDatabase.get(app)
            // Finish the existing migration without loading lifetime history into memory.
            LegacyHistoryMigration(db) {
                app.getSharedPreferences("repstride_history", Context.MODE_PRIVATE).getString("records_v1", null)
            }.migrate()
            val now = System.currentTimeMillis()
            val zone = java.util.TimeZone.getDefault()
            val range = WidgetData.week(now, zone)
            val (week, recent) = db.withTransaction {
                val dao = db.activities()
                val records = mutableListOf<ActivityRecord>()
                var batch = dao.historyFirst(owner, range.from, range.until, 100)
                while (batch.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    records.addAll(batch.map { CloudLocalStore.decode(it) })
                    if (batch.size < 100) break
                    val last = batch.last()
                    batch = dao.historyAfter(owner, range.from, range.until, last.savedAt, last.recordId, 100)
                }
                records to dao.page(owner, 3, 0).map { CloudLocalStore.decode(it) }
            }
            val summary = DashboardCalculator.summarize(week, now, zone)
            currentCoroutineContext().ensureActive()
            WidgetRefresh.publish(app, owner, summary, recent)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            WidgetRefresh.publish(app, owner, null, emptyList(), "Open app to refresh")
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

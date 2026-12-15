package com.example.repstride

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Dashboard presentation only: uses existing weekly/lifetime summaries without writing history. */
internal class DashboardPanelViews(private val context: Context) {
    private val ui = StrengthVisuals(context)
    private fun dp(n: Int) = ui.dp(n)
    private fun color(id: Int) = ContextCompat.getColor(context, id)
    enum class Metric(val label: String, val description: String) {
        DISTANCE("Distance", "Running and walking distance"),
        REPS("Reps", "Completed repetitions"),
        HOLDS("Holds", "Recorded hold duration");
        fun value(day: DailyActivity): Double = when (this) {
            DISTANCE -> day.distanceCentiKm / 100.0
            REPS -> day.repetitions.toDouble()
            HOLDS -> day.holdSeconds.toDouble()
        }
        fun format(value: Double): String = when (this) {
            DISTANCE -> "${ActivityRecord.decimal(value)} km"
            REPS -> "${value.toLong()} reps"
            HOLDS -> "${value.toLong()} s"
        }
    }

    private fun heading(host: LinearLayout, title: String, subtitle: String) {
        host.addView(ui.text(title, 20f, false, true))
        host.addView(ui.muted(subtitle))
    }
    private fun week(summary: DashboardSummary): String {
        val fmt = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
        return "${fmt.format(Date(summary.days.first().date))} – ${fmt.format(Date(summary.days.last().date))}"
    }
    private fun metrics(host: LinearLayout, items: List<Pair<String, String>>) {
        val config = context.resources.configuration
        if (config.screenWidthDp < 360 || config.fontScale >= 1.3f) {
            items.forEach { ui.tiles(host, listOf(it)) }
        } else ui.tiles(host, items)
    }
    private fun detail(host: LinearLayout, label: String, value: String, note: String? = null) {
        host.addView(ui.muted(label))
        host.addView(ui.text(value, 18f, true, true))
        note?.let { host.addView(ui.muted(it)) }
    }
    private fun share(host: LinearLayout, label: String, count: Int, total: Int, secondary: Boolean = false) {
        host.addView(ui.text("$label · $count", 14f, false, true))
        ui.bar(host, if (total > 0) count.toDouble() / total else 0.0, secondary)
    }

    fun training(host: LinearLayout, summary: DashboardSummary) {
        val h = summary.hybrid
        val s = summary.strength
        heading(host, "Your hybrid training", week(summary))
        val overview = ui.card(host, true)
        ui.heading(overview, "Training balance")
        overview.addView(ui.text("${summary.sessions} sessions", 26f, true, true))
        share(overview, "Strength", h.strengthSessions, summary.sessions)
        share(overview, "Running", h.runningSessions, summary.sessions)
        share(overview, "Walking", h.walkingSessions, summary.sessions, true)
        ui.divider(overview)
        metrics(overview, listOf("Active days" to h.activeDays.toString(), "Days without a log" to h.daysWithoutLoggedActivity.toString()))
        overview.addView(ui.muted("Elapsed days through today. No log does not necessarily mean rest."))

        val strength = ui.card(host)
        ui.heading(strength, "Strength training")
        metrics(strength, listOf("Completed sets" to summary.sets.toString(), "Repetitions" to summary.repetitions.toString(),
            "Total hold time" to ProgressFormat.duration(summary.holdSeconds.toLong()),
            "Recorded workout time" to if (s.durationSessions > 0) ProgressFormat.duration(s.recordedDurationSeconds) else "—"))
        strength.addView(ui.muted("Workout duration recorded for ${s.durationSessions}/${s.sessions} strength sessions."))
        ui.divider(strength)
        detail(strength, "Sets at 1–2 RIR", if (s.rirRecordedSets > 0) "${s.rirOneTwoSets}/${s.rirRecordedSets}" else "Not recorded",
            "RIR measured for ${s.rirRecordedSets}/${s.repSets} repetition sets.")
        if (s.rirRecordedSets > 0) ui.bar(strength, s.rirOneTwoSets.toDouble() / s.rirRecordedSets)

        val running = ui.card(host)
        ui.heading(running, "Running training")
        metrics(running, listOf("Distance" to "${ActivityRecord.decimal(h.runningKm)} km",
            "Average pace" to (h.runningPace?.let { "${RunningCalculator.paceText(it)} /km" } ?: "—"),
            "Running duration" to ProgressFormat.duration(h.runningSeconds)))
        running.addView(ui.muted("Running-only values; walking excluded."))
        ui.divider(running)
        detail(running, "Session-RPE training load", h.runningLoad?.let { String.format(Locale.US, "%.1f AU", it) } ?: "Not recorded",
            "${h.loadSessions}/${h.runningSessions} runs with RPE.")
        ui.divider(running)
        val hard = h.hardSeconds?.let { ProgressFormat.duration(kotlin.math.round(it).toLong()) } ?: "Not recorded"
        val coverage = if (h.hardSessions == 0) "No interval, tempo or hard-run sessions." else
            "${h.hardKnownSessions}/${h.hardSessions} sessions with hard-phase data" +
                (if (h.hardEstimatedSessions > 0) " · ${h.hardEstimatedSessions} estimated" else "") +
                (if (h.hardPartialSessions > 0) " · ${h.hardPartialSessions} partial" else "")
        detail(running, "Hard-phase duration", hard, coverage)
        running.addView(ui.muted("Interval and tempo work phases only; unknown hard-run phases are not inferred."))
    }

    fun activity(host: LinearLayout, summary: DashboardSummary, selected: Metric, onSelect: (Metric) -> Unit) {
        heading(host, "Your week at a glance", week(summary))
        val card = ui.card(host, true)
        ui.heading(card, "Daily activity")
        val config = context.resources.configuration
        val group = MaterialButtonToggleGroup(context).apply {
            orientation = if (config.screenWidthDp < 360 || config.fontScale >= 1.3f) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            setSingleSelection(true)
            setSelectionRequired(true)
        }
        val ids = Metric.entries.associateWith { View.generateViewId() }
        Metric.entries.forEach { metric ->
            val button = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                id = ids.getValue(metric); text = metric.label; textSize = 13f
                isAllCaps = false; minHeight = dp(48); minWidth = 0; minimumWidth = 0
                setPadding(dp(4), paddingTop, dp(4), paddingBottom)
                contentDescription = metric.description
            }
            group.addView(button, if (group.orientation == LinearLayout.HORIZONTAL)
                LinearLayout.LayoutParams(0, -2, 1f) else LinearLayout.LayoutParams(-1, -2))
        }
        group.check(ids.getValue(selected))
        card.addView(group)
        val chartHost = ui.column(); card.addView(chartHost)
        fun draw(metric: Metric) {
            chartHost.removeAllViews()
            val values = summary.days.map(metric::value)
            val peak = values.maxOrNull() ?: 0.0
            chartHost.addView(ui.muted(metric.description))
            metrics(chartHost, listOf("Weekly total" to metric.format(values.sum()), "Highest daily total" to metric.format(peak)))
            if (peak == 0.0) chartHost.addView(ui.muted("No recorded ${metric.label.lowercase(Locale.ROOT)} this week."))
            val scale = peak.takeIf { it > 0.0 } ?: 1.0
            chartHost.addView(ui.muted("Scale: 0 to ${metric.format(scale)}"))
            val chart = object : View(context) {
                private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(canvas: Canvas) {
                    super.onDraw(canvas)
                    val left = dp(4).toFloat(); val right = width - left
                    val top = dp(8).toFloat(); val bottom = height - dp(8).toFloat()
                    if (right <= left || bottom <= top || values.isEmpty()) return
                    paint.color = color(R.color.rs_outline); paint.strokeWidth = dp(1).toFloat()
                    for (i in 0..4) {
                        val y = bottom - (bottom - top) * i / 4f
                        canvas.drawLine(left, y, right, y, paint)
                    }
                    val step = (right - left) / values.size
                    values.forEachIndexed { i, value ->
                        if (value <= 0.0) return@forEachIndexed
                        paint.color = color(if (value == peak) R.color.rs_primary else R.color.rs_muted)
                        val cx = left + step * (i + .5f)
                        val y = bottom - (value / scale).coerceIn(0.0, 1.0).toFloat() * (bottom - top)
                        canvas.drawRoundRect(cx - step * .29f, y, cx + step * .29f, bottom, dp(4).toFloat(), dp(4).toFloat(), paint)
                    }
                }
            }.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
            chartHost.addView(chart, LinearLayout.LayoutParams(-1, dp(154)))
            val dayFormat = SimpleDateFormat("EEE", Locale.ENGLISH)
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), 0, dp(4), 0) }
            summary.days.forEach { day -> row.addView(ui.muted(dayFormat.format(Date(day.date))).apply { gravity = Gravity.CENTER; textSize = 11f }, LinearLayout.LayoutParams(0, -2, 1f)) }
            chartHost.addView(row)
            ui.divider(chartHost)
            ui.heading(chartHost, "Daily totals")
            summary.days.forEachIndexed { i, day ->
                ui.setRow(chartHost, listOf(dayFormat.format(Date(day.date)), metric.format(values[i])))
            }
            chartHost.addView(ui.muted("Zero means no recorded amount for this metric, not necessarily a rest day."))
        }
        draw(selected)
        group.addOnButtonCheckedListener { _, checkedId, checked ->
            if (checked) ids.entries.firstOrNull { it.value == checkedId }?.key?.let { metric -> onSelect(metric); draw(metric) }
        }
    }

    fun records(host: LinearLayout, summary: DashboardSummary) {
        heading(host, "Your milestones", "All retained activities in the current profile")
        val running = ui.card(host, true)
        ui.heading(running, "Running & walking records")
        detail(running, "Longest recorded activity", summary.longestRun?.run?.let { "${ActivityRecord.decimal(it.distanceKm)} km" } ?: "No record yet", summary.longestRun?.title)
        ui.divider(running)
        detail(running, "Fastest recorded average pace", summary.fastestRun?.run?.let { "${RunningCalculator.paceText(it.paceSeconds)} /km" } ?: "No record yet", summary.fastestRun?.title)
        running.addView(ui.muted("Different activity types and distances are not directly comparable as fitness measures."))
        val section = ui.card(host)
        ui.heading(section, "Calisthenics records")
        section.addView(ui.muted("Lifetime recorded maxima across variations and added loads. Unilateral repetition totals include both legs. For like-for-like comparisons, use Strength analytics."))
        if (summary.exerciseBests.isEmpty()) section.addView(ui.text("Save a workout to see your first records."))
        summary.exerciseBests.forEach { best ->
            val exercise = ui.card(section, true)
            exercise.addView(ui.text(best.name, 17f, false, true))
            metrics(exercise, listOf("Best session" to "${best.sessionReps} ${best.unit}", "Best set" to "${best.singleSetReps} ${best.unit}"))
            best.maxLoadCentiKg?.let { detail(exercise, "Heaviest logged added load", "${AddedLoad.text(it)} kg") }
            if (best.maxLoadCentiKg == null) exercise.addView(ui.muted("Added load not recorded"))
        }
    }
}

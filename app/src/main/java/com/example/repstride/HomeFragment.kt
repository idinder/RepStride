package com.example.repstride

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeFragment : Fragment(R.layout.fragment_home) {
    private var refreshJob: Job? = null
    private enum class DashboardPanel(val title: String, val layout: Int) {
        TRAINING("Weekly Training Details", R.layout.rs_dashboard_training),
        ACTIVITY("Weekly Activity", R.layout.rs_dashboard_activity),
        RECORDS("Personal Records", R.layout.rs_dashboard_records)
    }
    private var detailDialog: AlertDialog? = null
    private var detailRoot: View? = null
    private var detailPanel: DashboardPanel? = null
    private var detailOwner: String? = null
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Preserve the manually customised Rep/Stride title if the optional ID exists.
        val titleId = resources.getIdentifier("txtHomeTitle", "id", requireContext().packageName)
        if (titleId != 0) view.findViewById<TextView>(titleId)?.let { titleView ->
            val title = android.text.SpannableString(titleView.text.toString())
            if (title.length > 3 && title.startsWith("Rep")) {
                title.setSpan(android.text.style.ForegroundColorSpan(androidx.core.content.ContextCompat.getColor(requireContext(), R.color.rs_primary)),
                    3, title.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                titleView.text = title
            }
        }
        val profile = ActiveProfile.key()
        val dao = RepStrideDatabase.get(requireContext()).activities()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    dao.observeActivityChanges(profile).collect {
                        if (ActiveProfile.key() == profile) refresh(view)
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { /* Existing onResume load reports database errors. */ }
            }
        }
        // Stack cards on compact screens or when larger text is requested.
        val config = resources.configuration
        val metrics = view.findViewById<LinearLayout>(R.id.rsMetricRow)
        if (config.screenWidthDp < 360 || config.fontScale >= 1.3f) {
            metrics.orientation = LinearLayout.VERTICAL
            for (i in 0 until metrics.childCount) {
                val card = metrics.getChildAt(i)
                val params = card.layoutParams as LinearLayout.LayoutParams
                params.width = LinearLayout.LayoutParams.MATCH_PARENT
                params.weight = 0f
                params.marginStart = 0
                params.marginEnd = 0
                params.topMargin = if (i == 0) 0 else (12 * resources.displayMetrics.density).toInt()
                card.layoutParams = params
            }
        }
        view.findViewById<MaterialButton>(R.id.btnLogActivity).setOnClickListener {
            (activity as? MainActivity)?.openTrack()
        }
        view.findViewById<View>(R.id.rsDashboardRunningCard).setOnClickListener {
            (activity as? MainActivity)?.openTrack(running = true)
        }
        view.findViewById<View>(R.id.rsDashboardWorkoutCard).setOnClickListener {
            (activity as? MainActivity)?.openTrack(running = false)
        }
    }

    override fun onResume() {
        super.onResume()
        view?.let { refresh(it) }
    }

    override fun onStop() {
        closePanel()
        super.onStop()
    }

    override fun onDestroyView() {
        refreshJob?.cancel()
        refreshJob = null
        closePanel()
        super.onDestroyView()
    }

    private fun closePanel() {
        val dialog = detailDialog
        closePanelReferences()
        dialog?.dismiss()
    }

    private fun showPanel(panel: DashboardPanel, summary: DashboardSummary, owner: String) {
        if (!isResumed || ActiveProfile.key() != owner) return
        closePanel()
        val builder = MaterialAlertDialogBuilder(requireContext())
        val panelRoot = android.view.LayoutInflater.from(builder.context).inflate(panel.layout, null, false)
        renderPanel(panelRoot, panel, summary)
        val dialog = builder.setTitle(panel.title)
            .setView(panelRoot)
            .setPositiveButton("Close", null)
            .create()
        detailDialog = dialog
        detailRoot = panelRoot
        detailPanel = panel
        detailOwner = owner
        dialog.setOnDismissListener {
            if (detailDialog === dialog) closePanelReferences()
        }
        dialog.show()
    }

    private fun closePanelReferences() {
        detailDialog = null
        detailRoot = null
        detailPanel = null
        detailOwner = null
    }

    private fun refresh(root: View) {
        refreshJob?.cancel()
        val storage = StorageManager(requireContext())
        refreshJob = viewLifecycleOwner.lifecycleScope.launch {
            val content = root.findViewById<View>(R.id.rsDashboardContent)
            val error = root.findViewById<TextView>(R.id.rsDashboardError)
            content.visibility = View.GONE
            error.visibility = View.VISIBLE
            error.text = "Loading ${ActiveProfile.label(storage.owner)} history…"
            val summary = try {
                storage.dashboard()
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) {
                closePanel()
                error.text = "Saved activities could not be read. Existing data has not been modified. Reopen Home to retry."
                return@launch
            }
            if (ActiveProfile.key() != storage.owner) {
                closePanel()
                return@launch
            }
            render(root, summary, storage.owner)
        }
    }

    private fun render(root: View, summary: DashboardSummary, owner: String) {
        fun text(id: Int, value: String) { root.findViewById<TextView>(id).text = value }
        val content = root.findViewById<View>(R.id.rsDashboardContent)
        val error = root.findViewById<TextView>(R.id.rsDashboardError)
        content.visibility = View.VISIBLE
        error.visibility = View.GONE
        val rangeFormat = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
        val weekLabel = "${rangeFormat.format(Date(summary.days.first().date))} – ${rangeFormat.format(Date(summary.days.last().date))}"
        text(R.id.rsWeekRange, weekLabel)
        text(R.id.txtWeeklySessions, "${summary.sessions} ${if (summary.sessions == 1) "session" else "sessions"}")
        text(R.id.rsSessionBreakdown, "${summary.runSessions} runs/walks • ${summary.workoutSessions} workouts")
        text(R.id.txtWeeklyDistance, ActivityRecord.decimal(summary.distanceKm))
        text(R.id.txtWeeklyReps, summary.repetitions.toString())
        root.findViewById<View>(R.id.rsDashboardWeekCard).apply {
            contentDescription = "This week, $weekLabel, ${summary.sessions} sessions. View this week's history."
            setOnClickListener {
                if (ActiveProfile.key() == owner) {
                    (activity as? MainActivity)?.openWeekHistory(summary.days.first().date, summary.days.last().date)
                }
            }
        }
        root.findViewById<View>(R.id.rsDashboardRunningCard).contentDescription =
            "Running and walking, ${ActivityRecord.decimal(summary.distanceKm)} kilometres this week. Open running tracker."
        root.findViewById<View>(R.id.rsDashboardWorkoutCard).contentDescription =
            "Calisthenics, ${summary.repetitions} repetitions this week. Open calisthenics tracker."
        root.findViewById<MaterialButton>(R.id.rsBtnTrainingDetails).setOnClickListener {
            showPanel(DashboardPanel.TRAINING, summary, owner)
        }
        root.findViewById<MaterialButton>(R.id.rsBtnWeeklyActivity).setOnClickListener {
            showPanel(DashboardPanel.ACTIVITY, summary, owner)
        }
        root.findViewById<MaterialButton>(R.id.rsBtnPersonalRecords).setOnClickListener {
            showPanel(DashboardPanel.RECORDS, summary, owner)
        }
        if (detailOwner != null && detailOwner != owner) closePanel()
        val panel = detailPanel
        val panelRoot = detailRoot
        if (panel != null && panelRoot != null && detailOwner == owner) {
            renderPanel(panelRoot, panel, summary)
        }
        val recent = root.findViewById<LinearLayout>(R.id.rsRecentList)
        recent.removeAllViews()
        val recentFormat = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
        if (summary.recent.isEmpty()) addRow(recent, "No activities recorded yet", "Log and save your first activity.")
        else summary.recent.forEach { record ->
            val row = layoutInflater.inflate(R.layout.item_rs_recent_activity, recent, false)
            row.isSaveFromParentEnabled = false
            val detail = "${recentFormat.format(Date(record.timestamp))}\n${record.summary}"
            row.findViewById<TextView>(R.id.rsDetailTitle).text = record.title
            row.findViewById<TextView>(R.id.rsDetailSummary).text = detail
            row.contentDescription = "${record.title}. $detail. Find in history."
            row.setOnClickListener {
                if (ActiveProfile.key() == owner) {
                    (activity as? MainActivity)?.openActivityHistory(record.id, owner)
                }
            }
            recent.addView(row)
        }
    }

    private fun renderPanel(root: View, panel: DashboardPanel, summary: DashboardSummary) {
        when (panel) {
            DashboardPanel.TRAINING -> renderTraining(root, summary)
            DashboardPanel.ACTIVITY -> {
                renderChart(root, summary)
                root.findViewById<RadioGroup>(R.id.rsChartMode)
                    .setOnCheckedChangeListener { _, _ -> renderChart(root, summary) }
            }
            DashboardPanel.RECORDS -> renderRecords(root, summary)
        }
    }

    private fun renderTraining(root: View, summary: DashboardSummary) {
        fun text(id: Int, value: String) { root.findViewById<TextView>(id).text = value }
        text(R.id.rsWeeklySets, "${summary.sets} sets")
        text(R.id.rsWeeklyHolds, "${summary.holdSeconds / 60}m ${summary.holdSeconds % 60}s")
        val h = summary.hybrid
        text(R.id.rsWeeklyPace, h.runningPace?.let { "${RunningCalculator.paceText(it)} min/km" } ?: "—")
        text(R.id.rsWeeklyDuration, ProgressFormat.duration(h.runningSeconds))
        text(R.id.rsHybridSessions, "${h.strengthSessions} strength • ${h.runningSessions} runs • ${h.walkingSessions} walks")
        text(R.id.rsHybridDistance, "${ActivityRecord.decimal(h.runningKm)} km")
        text(R.id.rsHybridLoad, h.runningLoad?.let { String.format(Locale.US, "%.1f AU • %d/%d runs with RPE", it, h.loadSessions, h.runningSessions) } ?: "Not recorded")
        val hard = h.hardSeconds?.let { ProgressFormat.duration(kotlin.math.round(it).toLong()) } ?: "Not recorded"
        val coverage = if (h.hardSessions == 0) "No interval, tempo or hard-run sessions" else
            "${h.hardKnownSessions}/${h.hardSessions} sessions with hard-phase data" +
            (if (h.hardEstimatedSessions > 0) " • ${h.hardEstimatedSessions} estimated" else "") +
            (if (h.hardPartialSessions > 0) " • ${h.hardPartialSessions} partial" else "")
        text(R.id.rsHybridHardTime, "$hard\n$coverage")
        text(R.id.rsHybridDays, "${h.activeDays} active • ${h.daysWithoutLoggedActivity} without logged activity")
    }

    private fun renderChart(root: View, summary: DashboardSummary) {
        fun text(id: Int, value: String) { root.findViewById<TextView>(id).text = value }
        val dayFormat = SimpleDateFormat("EEE", Locale.ENGLISH)
        val mode = root.findViewById<RadioGroup>(R.id.rsChartMode).checkedRadioButtonId
        val workoutMode = mode == R.id.rsChartReps
        val holdMode = mode == R.id.rsChartHolds
        val chart = root.findViewById<LinearLayout>(R.id.rsChartRows)
        chart.removeAllViews()
        val values = summary.days.map { if (holdMode) it.holdSeconds else if (workoutMode) it.repetitions else it.distanceCentiKm }
        val maximum = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        summary.days.forEachIndexed { index, day ->
            val row = android.view.LayoutInflater.from(chart.context).inflate(R.layout.item_rs_dashboard_day, chart, false)
            row.isSaveFromParentEnabled = false
            val name = dayFormat.format(Date(day.date))
            val value = if (holdMode) "${values[index]} sec" else if (workoutMode) "${values[index]} reps" else "${ActivityRecord.decimal(values[index] / 100.0)} km"
            row.findViewById<TextView>(R.id.rsDayName).text = name
            row.findViewById<TextView>(R.id.rsDayValue).text = value
            row.findViewById<ProgressBar>(R.id.rsDayBar).apply { max = maximum; progress = values[index] }
            chart.addView(row)
        }
        text(R.id.rsChartCaption, if (holdMode) "Daily hold seconds • bars scaled to longest daily hold total" else if (workoutMode) "Daily repetitions • bars scaled to busiest day" else "Daily distance • bars scaled to longest daily distance")
    }

    private fun renderRecords(root: View, summary: DashboardSummary) {
        fun text(id: Int, value: String) { root.findViewById<TextView>(id).text = value }
        text(R.id.rsLongestRun, summary.longestRun?.let { "${ActivityRecord.decimal(it.run!!.distanceKm)} km • ${it.title}" } ?: "No running records yet")
        text(R.id.rsFastestRun, summary.fastestRun?.let { "${RunningCalculator.paceText(it.run!!.paceSeconds)} min/km • ${it.title}" } ?: "No running records yet")
        val bests = root.findViewById<LinearLayout>(R.id.rsExerciseBests)
        bests.removeAllViews()
        if (summary.exerciseBests.isEmpty()) addRow(bests, "No exercise records yet", "Save a workout to see your personal records.")
        else summary.exerciseBests.forEach { addRow(bests, it.name, "Best session: ${it.sessionReps} ${it.unit} • Best set: ${it.singleSetReps} ${it.unit}" + (it.maxLoadCentiKg?.let { load -> " • Heaviest logged: ${AddedLoad.text(load)} kg" } ?: "")) }
    }

    private fun addRow(parent: LinearLayout, title: String, detail: String) {
        val row = android.view.LayoutInflater.from(parent.context).inflate(R.layout.item_rs_dashboard_detail, parent, false)
        row.isSaveFromParentEnabled = false
        row.findViewById<TextView>(R.id.rsDetailTitle).text = title
        row.findViewById<TextView>(R.id.rsDetailSummary).text = detail
        parent.addView(row)
    }
}

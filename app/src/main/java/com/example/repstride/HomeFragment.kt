package com.example.repstride

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeFragment : Fragment(R.layout.fragment_home) {
    private var refreshJob: Job? = null
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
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
        view.findViewById<RadioGroup>(R.id.rsChartMode).setOnCheckedChangeListener { _, _ -> refresh(view) }
    }

    override fun onResume() {
        super.onResume()
        view?.let { refresh(it) }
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
                val records = storage.load()
                withContext(Dispatchers.Default) { DashboardCalculator.summarize(records) }
            } catch (e: CancellationException) { throw e }
              catch (e: Exception) {
                error.text = "Saved activities could not be read. Existing data has not been modified. Reopen Home to retry."
                return@launch
            }
            if (ActiveProfile.key() != storage.owner) return@launch
            render(root, summary, storage.owner)
        }
    }

    private fun render(root: View, summary: DashboardSummary, owner: String) {
        fun text(id: Int, value: String) { root.findViewById<TextView>(id).text = value }
        val content = root.findViewById<View>(R.id.rsDashboardContent)
        val error = root.findViewById<TextView>(R.id.rsDashboardError)
        content.visibility = View.VISIBLE
        error.visibility = View.GONE
        GoalPanel.render(root, summary, this) { refresh(root) }
        val rangeFormat = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
        val dayFormat = SimpleDateFormat("EEE", Locale.ENGLISH)
        val weekLabel = "${rangeFormat.format(Date(summary.days.first().date))} – ${rangeFormat.format(Date(summary.days.last().date))}"
        text(R.id.rsWeekRange, weekLabel)
        root.findViewById<MaterialButton>(R.id.rsShareWeek).setOnClickListener {
            if (ActiveProfile.key() == owner) ShareManager.send(requireContext(), ShareText.weekly(summary, weekLabel))
        }
        text(R.id.txtWeeklySessions, "${summary.sessions} ${if (summary.sessions == 1) "session" else "sessions"}")
        text(R.id.rsSessionBreakdown, "${summary.runSessions} runs • ${summary.workoutSessions} workouts")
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
            "Running, ${ActivityRecord.decimal(summary.distanceKm)} kilometres this week. Open running tracker."
        root.findViewById<View>(R.id.rsDashboardWorkoutCard).contentDescription =
            "Calisthenics, ${summary.repetitions} repetitions this week. Open calisthenics tracker."
        text(R.id.rsWeeklySets, "${summary.sets} sets")
        text(R.id.rsWeeklyHolds, "${summary.holdSeconds / 60}m ${summary.holdSeconds % 60}s")
        text(R.id.rsWeeklyPace, summary.averagePaceSeconds?.let { "${RunningCalculator.paceText(it)} min/km" } ?: "—")
        val minutes = summary.durationSeconds / 60
        text(R.id.rsWeeklyDuration, "${minutes / 60}h ${minutes % 60}m ${summary.durationSeconds % 60}s")
        val mode = root.findViewById<RadioGroup>(R.id.rsChartMode).checkedRadioButtonId
        val workoutMode = mode == R.id.rsChartReps
        val holdMode = mode == R.id.rsChartHolds
        val chart = root.findViewById<LinearLayout>(R.id.rsChartRows)
        chart.removeAllViews()
        val values = summary.days.map { if (holdMode) it.holdSeconds else if (workoutMode) it.repetitions else it.distanceCentiKm }
        val maximum = (values.maxOrNull() ?: 0).coerceAtLeast(1)
        summary.days.forEachIndexed { index, day ->
            val row = layoutInflater.inflate(R.layout.item_rs_dashboard_day, chart, false)
            row.isSaveFromParentEnabled = false
            val name = dayFormat.format(Date(day.date))
            val value = if (holdMode) "${values[index]} sec" else if (workoutMode) "${values[index]} reps" else "${ActivityRecord.decimal(values[index] / 100.0)} km"
            row.findViewById<TextView>(R.id.rsDayName).text = name
            row.findViewById<TextView>(R.id.rsDayValue).text = value
            row.findViewById<ProgressBar>(R.id.rsDayBar).apply { max = maximum; progress = values[index] }
            chart.addView(row)
        }
        text(R.id.rsChartCaption, if (holdMode) "Daily hold seconds • bars scaled to longest daily hold total" else if (workoutMode) "Daily repetitions • bars scaled to busiest day" else "Daily distance • bars scaled to longest daily distance")
        text(R.id.rsLongestRun, summary.longestRun?.let { "${ActivityRecord.decimal(it.run!!.distanceKm)} km • ${it.title}" } ?: "No running records yet")
        text(R.id.rsFastestRun, summary.fastestRun?.let { "${RunningCalculator.paceText(it.run!!.paceSeconds)} min/km • ${it.title}" } ?: "No running records yet")
        val bests = root.findViewById<LinearLayout>(R.id.rsExerciseBests)
        bests.removeAllViews()
        val recent = root.findViewById<LinearLayout>(R.id.rsRecentList)
        recent.removeAllViews()
        fun addRow(parent: LinearLayout, title: String, detail: String) {
            val row = layoutInflater.inflate(R.layout.item_rs_dashboard_detail, parent, false)
            row.isSaveFromParentEnabled = false
            row.findViewById<TextView>(R.id.rsDetailTitle).text = title
            row.findViewById<TextView>(R.id.rsDetailSummary).text = detail
            parent.addView(row)
        }
        if (summary.exerciseBests.isEmpty()) addRow(bests, "No exercise records yet", "Save a workout to see your personal records.")
        else summary.exerciseBests.forEach { addRow(bests, it.name, "Best session: ${it.sessionReps} ${it.unit} • Best set: ${it.singleSetReps} ${it.unit}" + (it.maxLoadCentiKg?.let { load -> " • Heaviest logged: ${AddedLoad.text(load)} kg" } ?: "")) }
        val recentFormat = SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
        if (summary.recent.isEmpty()) addRow(recent, "No activities recorded yet", "Log and save your first activity.")
        else summary.recent.forEach { addRow(recent, it.title, "${recentFormat.format(Date(it.timestamp))}\n${it.summary}") }
    }
}

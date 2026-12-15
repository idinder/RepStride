package com.example.repstride

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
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
    private var recordsJob: Job? = null
    private enum class DashboardPanel(val title: String) {
        TRAINING("Weekly Training Details"),
        ACTIVITY("Weekly Activity"),
        RECORDS("Personal Records")
    }
    private var chartMetric = DashboardPanelViews.Metric.DISTANCE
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
        val dashboard = view.findViewById<LinearLayout>(R.id.rsDashboardContent)
        val strengthCard = layoutInflater.inflate(R.layout.rs_dashboard_strength_summary, dashboard, false)
        val metricRow = view.findViewById<View>(R.id.rsMetricRow)
        dashboard.addView(strengthCard, dashboard.indexOfChild(metricRow) + 1)
        strengthCard.findViewById<MaterialButton>(R.id.rsHomeStrengthAnalytics).setOnClickListener {
            StrengthProgressDialog.open(parentFragmentManager)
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
        recordsJob?.cancel()
        closePanel()
        super.onStop()
    }

    override fun onDestroyView() {
        refreshJob?.cancel()
        refreshJob = null
        recordsJob?.cancel(); recordsJob = null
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
        val panelRoot = android.view.LayoutInflater.from(builder.context).inflate(R.layout.rs_dashboard_insights_panel, null, false)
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
        recordsJob?.cancel()
        // An open lifetime report must never be refreshed with weekly-only records.
        if (detailPanel == DashboardPanel.RECORDS) closePanel()
        val storage = StorageManager(requireContext())
        refreshJob = viewLifecycleOwner.lifecycleScope.launch {
            val content = root.findViewById<View>(R.id.rsDashboardContent)
            val error = root.findViewById<TextView>(R.id.rsDashboardError)
            content.visibility = View.GONE
            error.visibility = View.VISIBLE
            error.text = "Loading ${ActiveProfile.label(storage.owner)} history…"
            val summary = try {
                storage.dashboard(weeklyOnly = true)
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
        val strength = summary.strength
        text(R.id.rsHomeStrengthTotals, "${strength.sessions} strength sessions · ${strength.sets} sets")
        val workoutTime = if (strength.durationSessions == 0) "Workout duration: not recorded" else
            "Recorded workout time: ${ProgressFormat.duration(strength.recordedDurationSeconds)} (${strength.durationSessions}/${strength.sessions} sessions)"
        text(R.id.rsHomeStrengthHolds, "Hold time: ${ProgressFormat.duration(summary.holdSeconds.toLong())}\n$workoutTime")
        val rir = if (strength.rirRecordedSets == 0) "RIR: not recorded" else
            "RIR: ${strength.rirOneTwoSets}/${strength.rirRecordedSets} measured sets at 1–2"
        text(R.id.rsHomeStrengthRir, "$rir · ${strength.rirRecordedSets}/${strength.repSets} rep sets measured")
        text(R.id.rsHomeStrengthWeight, strength.latestBodyweightCentiKg?.let {
            "Latest bodyweight this week: ${AddedLoad.text(it)} kg"
        } ?: "Bodyweight this week: not recorded")
        text(R.id.rsHomeStrengthLatest, strength.latestSessionName?.let { "Latest workout this week: $it" }
            ?: "No strength sessions recorded this week")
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
            loadRecords(owner)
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

    /** Lifetime maxima are only calculated when requested, not on every Home refresh. */
    private fun loadRecords(owner: String) {
        if (!isResumed || ActiveProfile.key() != owner) return
        recordsJob?.cancel()
        val storage = StorageManager(requireContext(), owner)
        recordsJob = viewLifecycleOwner.lifecycleScope.launch {
            val button = view?.findViewById<MaterialButton>(R.id.rsBtnPersonalRecords)
            button?.isEnabled = false
            try {
                val summary = storage.dashboard()
                showPanel(DashboardPanel.RECORDS, summary, owner)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (isResumed && ActiveProfile.key() == owner) {
                    android.widget.Toast.makeText(requireContext(), "Records unavailable. Saved history is unchanged.", android.widget.Toast.LENGTH_LONG).show()
                }
            } finally { button?.isEnabled = true }
        }
    }

    private fun renderPanel(root: View, panel: DashboardPanel, summary: DashboardSummary) {
        val host = root.findViewById<LinearLayout>(R.id.rsDashboardInsightsContent)
        host.removeAllViews()
        val visuals = DashboardPanelViews(host.context)
        when (panel) {
            DashboardPanel.TRAINING -> visuals.training(host, summary)
            DashboardPanel.ACTIVITY -> visuals.activity(host, summary, chartMetric) { chartMetric = it }
            DashboardPanel.RECORDS -> visuals.records(host, summary)
        }
    }

    private fun addRow(parent: LinearLayout, title: String, detail: String) {
        val row = android.view.LayoutInflater.from(parent.context).inflate(R.layout.item_rs_dashboard_detail, parent, false)
        row.isSaveFromParentEnabled = false
        row.findViewById<TextView>(R.id.rsDetailTitle).text = title
        row.findViewById<TextView>(R.id.rsDetailSummary).text = detail
        parent.addView(row)
    }
}

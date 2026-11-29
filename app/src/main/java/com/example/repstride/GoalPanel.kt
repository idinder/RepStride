package com.example.repstride

import android.view.View
import android.widget.TextView
import android.widget.ProgressBar
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Locale

object GoalPanel {
    fun render(root: View, summary: DashboardSummary, fragment: Fragment, refresh: () -> Unit) {
        val settings = GoalSettings(fragment.requireContext())
        val message = root.findViewById<TextView>(R.id.rsGoalsMessage)
        val rows = root.findViewById<View>(R.id.rsGoalRows)
        val goals = try { settings.load() } catch (_: Exception) { null }
        rows.visibility = if (goals == null) View.GONE else View.VISIBLE
        message.text = if (goals == null) "Set weekly goals to track your progress." else "Based on saved activities this week."
        if (goals != null) {
            fun show(text: Int, bar: Int, actual: Int, target: Int, distance: Boolean, unit: String) {
                val p = GoalProgress(actual, target)
                fun format(value: Int) = if (distance) ActivityRecord.decimal(value / 100.0) else value.toString()
                root.findViewById<TextView>(text).text = "${format(actual)} / ${format(target)} $unit • ${String.format(Locale.US, "%.1f", p.percent)}%\n${p.status} • ${format(p.remaining)} $unit remaining"
                root.findViewById<ProgressBar>(bar).progress = p.bar
            }
            show(R.id.rsGoalRunText, R.id.rsGoalRunBar, summary.distanceCentiKm, goals.distanceCentiKm, true, "km")
            show(R.id.rsGoalRepsText, R.id.rsGoalRepsBar, summary.repetitions, goals.repetitions, false, "reps")
            show(R.id.rsGoalWorkoutsText, R.id.rsGoalWorkoutsBar, summary.workoutSessions, goals.workouts, false, "sessions")
        }
        root.findViewById<MaterialButton>(R.id.rsEditGoals).setOnClickListener { edit(fragment, settings, goals, refresh) }
    }
    private fun edit(fragment: Fragment, settings: GoalSettings, existing: WeeklyGoals?, refresh: () -> Unit) {
        val form = fragment.layoutInflater.inflate(R.layout.dialog_rs_goals, null)
        val distance = form.findViewById<TextInputEditText>(R.id.rsGoalDistance)
        val reps = form.findViewById<TextInputEditText>(R.id.rsGoalRepetitions)
        val sessions = form.findViewById<TextInputEditText>(R.id.rsGoalSessions)
        existing?.let { distance.setText(ActivityRecord.decimal(it.distanceCentiKm / 100.0)); reps.setText(it.repetitions.toString()); sessions.setText(it.workouts.toString()) }
        val dialog = MaterialAlertDialogBuilder(fragment.requireContext()).setTitle("Weekly goals").setView(form)
            .setPositiveButton("Save", null).setNegativeButton("Cancel", null)
            .setNeutralButton("Clear goals", null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val d = GoalCalculator.distance(distance.text?.toString().orEmpty())
                val r = GoalCalculator.whole(reps.text?.toString().orEmpty(), 100000)
                val s = GoalCalculator.whole(sessions.text?.toString().orEmpty(), 50)
                form.findViewById<TextInputLayout>(R.id.rsGoalDistanceField).error = if (d == null) "Enter 0.10–200 km (up to 2 decimals)." else null
                form.findViewById<TextInputLayout>(R.id.rsGoalRepetitionsField).error = if (r == null) "Enter 1–100,000 whole repetitions." else null
                form.findViewById<TextInputLayout>(R.id.rsGoalSessionsField).error = if (s == null) "Enter 1–50 whole sessions." else null
                if (d != null && r != null && s != null) {
                    if (settings.save(WeeklyGoals(d, r, s))) { dialog.dismiss(); refresh() }
                    else android.widget.Toast.makeText(fragment.requireContext(), "Could not save goals. Try again.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                if (settings.clear()) { dialog.dismiss(); refresh() }
                else android.widget.Toast.makeText(fragment.requireContext(), "Could not clear goals. Try again.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
        // Close a dialog tied to a destroyed view (for example during rotation).
        val lifecycle = fragment.viewLifecycleOwner.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_DESTROY) dialog.dismiss()
        }
        lifecycle.addObserver(observer)
        dialog.setOnDismissListener { lifecycle.removeObserver(observer) }
        dialog.show()
    }
}

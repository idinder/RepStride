package com.example.repstride

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

class WorkoutFragment : Fragment(R.layout.fragment_track) {
    private data class ExerciseViews(val card: View, val sets: MutableList<View> = mutableListOf(), var timed: Boolean = false, var perLeg: Boolean = false, var previousJob: Job? = null)
    private val exercises = mutableListOf<ExerciseViews>()
    private val exerciseNames = (listOf("Select exercise") + ExerciseCatalog.names).toTypedArray()
    private lateinit var container: LinearLayout
    private lateinit var report: View
    private lateinit var message: TextView
    private lateinit var addExerciseButton: MaterialButton
    private var restTimer: RestTimerController? = null
    private var holdDialog: HoldStopwatchDialog? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        restTimer = RestTimerController(view, savedInstanceState?.getBundle("rs_rest_timer"))
        container = view.findViewById(R.id.rsExercises)
        report = view.findViewById(R.id.rsWorkoutReport)
        message = view.findViewById(R.id.rsWorkoutMessage)
        addExerciseButton = view.findViewById(R.id.rsAddExercise)
        addExerciseButton.setOnClickListener { addExercise() }
        view.findViewById<MaterialButton>(R.id.rsAnalyzeWorkout).setOnClickListener { analyze() }
        val count = savedInstanceState?.getInt("rs_count", 0) ?: 0
        if (count in 1..10) {
            repeat(count) { i ->
                val draft = savedInstanceState?.getBundle("rs_exercise_$i")
                addExercise(draft)
            }
        } else addExercise()
    }

    private fun addExercise(draft: Bundle? = null) {
        if (exercises.size >= 10) return
        val card = layoutInflater.inflate(R.layout.item_rs_exercise, container, false)
        // Repeated XML IDs are intentional; save and restore each draft explicitly.
        card.isSaveFromParentEnabled = false
        val entry = ExerciseViews(card)
        exercises.add(entry)
        container.addView(card)
        val spinner = card.findViewById<Spinner>(R.id.rsExerciseType)
        spinner.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, exerciseNames).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        val selection = (draft?.getInt("type") ?: 0).coerceIn(exerciseNames.indices)
        spinner.setSelection(selection)
        entry.timed = ExerciseUnits.timed(exerciseNames[selection])
        entry.perLeg = ExerciseCatalog.perLeg(exerciseNames[selection])
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, selected: View?, position: Int, id: Long) {
                card.findViewById<TextView>(R.id.rsExerciseError).visibility = View.GONE
                val timed = ExerciseUnits.timed(exerciseNames.getOrElse(position) { "" })
                val perLeg = ExerciseCatalog.perLeg(exerciseNames.getOrElse(position) { "" })
                if (timed != entry.timed || perLeg != entry.perLeg) {
                    entry.timed = timed
                    entry.perLeg = perLeg
                    entry.sets.forEach { it.findViewById<TextInputEditText>(R.id.rsActualReps).setText("") }
                }
                showPrevious(entry, exerciseNames.getOrElse(position) { exerciseNames[0] })
                refreshLabels()
                invalidateReport()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) { invalidateReport() }
        }
        card.findViewById<MaterialButton>(R.id.rsAddSet).setOnClickListener { addSet(entry) }
        card.findViewById<MaterialButton>(R.id.rsRemoveExercise).setOnClickListener {
            if (exercises.size > 1) {
                entry.previousJob?.cancel()
                exercises.remove(entry)
                container.removeView(card)
                refreshLabels()
                invalidateReport()
            }
        }
        val values = draft?.getStringArrayList("reps") ?: arrayListOf("")
        val loads = draft?.getStringArrayList("loads").orEmpty()
        values.take(10).forEachIndexed { i, value -> addSet(entry, value, loads.getOrElse(i) { "" }) }
        if (entry.sets.isEmpty()) addSet(entry)
        refreshLabels()
        invalidateReport()
    }

    private fun showPrevious(entry: ExerciseViews, name: String) {
        entry.previousJob?.cancel()
        val label = entry.card.findViewById<TextView>(R.id.rsPreviousSets)
        if (name == exerciseNames[0]) { label.text = "Select an exercise to view previous sets."; return }
        val storage = StorageManager(requireContext())
        label.text = "Loading previous sets…"
        entry.previousJob = viewLifecycleOwner.lifecycleScope.launch {
            val text = try {
                val page = storage.historyPage(HistoryFilter(name, HistoryFilter.Kind.EXERCISE, name), HistoryRange(), null)
                val last = page.records.firstOrNull()?.workout?.exercises?.firstOrNull { it.input.name.equals(name, true) }
                if (last == null) "No previous sets recorded." else "Previous: ${last.input.setsText()}"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { "Previous sets unavailable." }
            if (entry in exercises && ActiveProfile.key() == storage.owner) label.text = text
        }
    }

    private fun addSet(entry: ExerciseViews, value: String = "", load: String = "") {
        if (entry.sets.size >= 10) return
        val setContainer = entry.card.findViewById<LinearLayout>(R.id.rsSetContainer)
        val row = layoutInflater.inflate(R.layout.item_rs_set, setContainer, false)
        entry.sets.add(row)
        setContainer.addView(row)
        val input = row.findViewById<TextInputEditText>(R.id.rsActualReps)
        input.setText(value)
        val weight = row.findViewById<TextInputEditText>(R.id.rsAddedLoad)
        weight.setText(load)
        watch(weight, row.findViewById(R.id.rsAddedLoadLayout))
        row.findViewById<MaterialButton>(R.id.rsTimeSet).setOnClickListener {
            if (entry.timed) {
                holdDialog?.dismiss()
                holdDialog = HoldStopwatchDialog(requireContext()) { seconds -> input.setText(seconds.toString()) }
                holdDialog?.show()
            }
        }
        watch(input, row.findViewById(R.id.rsActualRepsLayout))
        row.findViewById<MaterialButton>(R.id.rsRemoveSet).setOnClickListener {
            if (entry.sets.size > 1) {
                entry.sets.remove(row)
                setContainer.removeView(row)
                refreshLabels()
                invalidateReport()
            }
        }
        refreshLabels()
        invalidateReport()
    }

    private fun refreshLabels() {
        addExerciseButton.isEnabled = exercises.size < 10
        exercises.forEachIndexed { index, entry ->
            entry.card.findViewById<TextView>(R.id.rsExerciseTitle).text = "Exercise ${index + 1}"
            entry.card.findViewById<MaterialButton>(R.id.rsRemoveExercise).apply {
                isEnabled = exercises.size > 1
                contentDescription = "Remove exercise ${index + 1}"
            }
            entry.card.findViewById<MaterialButton>(R.id.rsAddSet).apply {
                isEnabled = entry.sets.size < 10
                contentDescription = "Add set to exercise ${index + 1}"
            }
            entry.sets.forEachIndexed { setIndex, row ->
                row.findViewById<TextInputLayout>(R.id.rsActualRepsLayout).hint = if (entry.timed) "Set ${setIndex + 1} seconds" else if (entry.perLeg) "Set ${setIndex + 1} reps per leg" else "Set ${setIndex + 1} repetitions"
                row.findViewById<MaterialButton>(R.id.rsTimeSet).apply {
                    visibility = if (entry.timed) View.VISIBLE else View.GONE
                    contentDescription = "Time exercise ${index + 1}, set ${setIndex + 1}"
                }
                row.findViewById<MaterialButton>(R.id.rsRemoveSet).apply {
                    isEnabled = entry.sets.size > 1
                    contentDescription = "Remove exercise ${index + 1}, set ${setIndex + 1}"
                }
            }
        }
    }

    private fun watch(input: TextInputEditText, layout: TextInputLayout) {
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                layout.error = null
                invalidateReport()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun invalidateReport() {
        report.visibility = View.GONE
        message.visibility = View.GONE
    }

    private fun readNumber(root: View, inputId: Int, layoutId: Int, max: Int, field: String): Int? {
        val raw = root.findViewById<TextInputEditText>(inputId).text.toString().trim()
        val layout = root.findViewById<TextInputLayout>(layoutId)
        val value = raw.toIntOrNull()
        layout.error = when {
            raw.isEmpty() -> "Enter $field."
            value == null || !raw.all { it in '0'..'9' } || value !in 1..max -> "Enter a whole number from 1 to $max."
            else -> null
        }
        return if (layout.error == null) value else null
    }

    private fun analyze() {
        invalidateReport()
        val inputs = mutableListOf<ExerciseInput>()
        val selected = mutableSetOf<String>()
        var firstInvalid: View? = null
        for (entry in exercises) {
            val card = entry.card
            val spinner = card.findViewById<Spinner>(R.id.rsExerciseType)
            val name = exerciseNames.getOrElse(spinner.selectedItemPosition) { exerciseNames[0] }
            val error = card.findViewById<TextView>(R.id.rsExerciseError)
            val nameError = when {
                name == exerciseNames[0] -> "Select an exercise."
                !selected.add(name) -> "Exercise already added. Use its existing set list."
                else -> null
            }
            error.text = nameError.orEmpty()
            error.visibility = if (nameError == null) View.GONE else View.VISIBLE
            val max = ExerciseUnits.max(name)
            val unit = if (ExerciseUnits.timed(name)) "seconds" else "repetitions"
            val actual = entry.sets.map { readNumber(it, R.id.rsActualReps, R.id.rsActualRepsLayout, max, "actual $unit") }
            var invalidLoad = false
            val loads = entry.sets.map { row ->
                val raw = row.findViewById<TextInputEditText>(R.id.rsAddedLoad).text.toString().trim()
                val value = AddedLoad.parse(raw)
                val bad = raw.isNotEmpty() && value == null
                row.findViewById<TextInputLayout>(R.id.rsAddedLoadLayout).error = if (bad) "Enter 0–500 kg (up to 2 decimals), or leave blank." else null
                if (bad) invalidLoad = true
                value
            }
            if (nameError != null || invalidLoad || actual.any { it == null }) {
                if (firstInvalid == null) firstInvalid = card
            } else {
                inputs.add(ExerciseInput(name, null, null, actual.filterNotNull(), loads))
            }
        }
        if (firstInvalid != null) {
            message.text = "Check the highlighted fields before analysing."
            message.visibility = View.VISIBLE
            val invalidCard = firstInvalid
            invalidCard.post { invalidCard.requestRectangleOnScreen(android.graphics.Rect(0, 0, invalidCard.width, invalidCard.height), false) }
            return
        }
        val result = try { FitnessCalculator.analyzeWorkout(inputs) } catch (e: IllegalArgumentException) {
            message.text = e.message ?: "Check your workout inputs."
            message.visibility = View.VISIBLE
            return
        }
        showReport(result)
    }

    private fun showReport(result: WorkoutResult) {
        report.findViewById<TextView>(R.id.rsSummary).text = result.totalsText()
        report.findViewById<TextView>(R.id.rsBreakdown).text = result.breakdownText()
        ReportSaver.bind(requireContext(), viewLifecycleOwner, ActivityRecord(workout = result),
            report.findViewById(R.id.rsWorkoutComparison), report.findViewById(R.id.rsWorkoutSaveFeedback),
            report.findViewById(R.id.rsWorkoutSave), report.findViewById(R.id.rsWorkoutShare))
        report.visibility = View.VISIBLE
        // Dismiss the keyboard so the report is easy to read.
        val keyboard = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        keyboard?.hideSoftInputFromWindow(report.windowToken, 0)
        val scroll = view?.findViewById<ScrollView>(R.id.rsTrackScroll)
        scroll?.post { scroll.smoothScrollTo(0, report.top) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        restTimer?.let { outState.putBundle("rs_rest_timer", it.save()) }
        outState.putInt("rs_count", exercises.size)
        exercises.forEachIndexed { i, entry ->
            outState.putBundle("rs_exercise_$i", Bundle().apply {
                putInt("type", entry.card.findViewById<Spinner>(R.id.rsExerciseType).selectedItemPosition)
                putStringArrayList("loads", ArrayList(entry.sets.map { it.findViewById<TextInputEditText>(R.id.rsAddedLoad).text.toString() }))
                putStringArrayList("reps", ArrayList(entry.sets.map { it.findViewById<TextInputEditText>(R.id.rsActualReps).text.toString() }))
            })
        }
    }

    override fun onResume() {
        super.onResume()
        restTimer?.resume()
    }

    override fun onPause() {
        restTimer?.suspendUpdates()
        holdDialog?.dismiss() // Unapplied stopwatch time is not a recorded set.
        holdDialog = null
        super.onPause()
    }

    override fun onDestroyView() {
        restTimer?.suspendUpdates()
        restTimer = null
        holdDialog?.dismiss()
        holdDialog = null
        exercises.forEach { it.previousJob?.cancel() }
        exercises.clear()
        super.onDestroyView()
    }
}

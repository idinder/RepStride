package com.example.repstride

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Locale

class RunningFragment : Fragment(R.layout.fragment_running) {
    private val types = listOf("Select run type") + RunningCalculator.runTypes

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val spinner = view.findViewById<Spinner>(R.id.rsRunType)
        spinner.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, types).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, selected: View?, position: Int, id: Long) {
                view.findViewById<View>(R.id.rsRunTypeError).visibility = View.GONE
                invalidate(view)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) { invalidate(view) }
        }
        listOf(R.id.rsRunDistance to R.id.rsRunDistanceLayout,
            R.id.rsRunMinutes to R.id.rsRunMinutesLayout,
            R.id.rsRunSeconds to R.id.rsRunSecondsLayout,
            R.id.rsAvgHr to R.id.rsAvgHrLayout, R.id.rsMaxHr to R.id.rsMaxHrLayout, R.id.rsRpe to R.id.rsRpeLayout).forEach { (input, layout) ->
            view.findViewById<TextInputEditText>(input).addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    view.findViewById<TextInputLayout>(layout).error = null
                    if (input == R.id.rsRunSeconds || input == R.id.rsRunMinutes) {
                        view.findViewById<TextInputLayout>(R.id.rsRunMinutesLayout).error = null
                        view.findViewById<TextInputLayout>(R.id.rsRunSecondsLayout).error = null
                    }
                    invalidate(view)
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        view.findViewById<MaterialButton>(R.id.rsAnalyzeRun).setOnClickListener { analyze(view) }
    }

    private fun invalidate(root: View) {
        root.findViewById<View>(R.id.rsRunReport).visibility = View.GONE
        root.findViewById<View>(R.id.rsRunMessage).visibility = View.GONE
    }

    private fun text(root: View, id: Int) = root.findViewById<TextInputEditText>(id).text.toString().trim()
    private fun distance(root: View, input: Int, layout: Int, name: String): Int? {
        val raw = text(root, input)
        val parsed = RunningCalculator.parseDistance(raw)
        root.findViewById<TextInputLayout>(layout).error = when {
            raw.isEmpty() -> "Enter $name."
            parsed == null -> "Enter 0.10–100 km (up to 2 decimals)."
            else -> null
        }
        return parsed
    }
    private fun whole(root: View, input: Int, layout: Int, max: Int, name: String): Int? {
        val raw = text(root, input)
        val value = raw.toIntOrNull()?.takeIf { it in 0..max && raw.all { c -> c in '0'..'9' } }
        root.findViewById<TextInputLayout>(layout).error = when {
            raw.isEmpty() -> "Enter $name (0 if none)."
            value == null -> "Enter a whole number from 0 to $max."
            else -> null
        }
        return value
    }

    private fun analyze(root: View) {
        invalidate(root)
        val spinner = root.findViewById<Spinner>(R.id.rsRunType)
        val type = types.getOrElse(spinner.selectedItemPosition) { types[0] }
        root.findViewById<TextView>(R.id.rsRunTypeError).visibility = if (type == types[0]) View.VISIBLE else View.GONE
        val distance = distance(root, R.id.rsRunDistance, R.id.rsRunDistanceLayout, "distance")
        var invalidEffort = false
        fun optional(input: Int, layout: Int, range: IntRange): Int? {
            val raw = text(root, input)
            val value = raw.toIntOrNull()?.takeIf { it in range && raw.all { c -> c in '0'..'9' } }
            val bad = raw.isNotEmpty() && value == null
            root.findViewById<TextInputLayout>(layout).error = if (bad) "Enter ${range.first}–${range.last}, or leave blank." else null
            if (bad) invalidEffort = true
            return value
        }
        val avgHr = optional(R.id.rsAvgHr, R.id.rsAvgHrLayout, 30..250)
        val maxHr = optional(R.id.rsMaxHr, R.id.rsMaxHrLayout, 30..250)
        val rpe = optional(R.id.rsRpe, R.id.rsRpeLayout, 1..10)
        if (avgHr != null && maxHr != null && maxHr < avgHr) {
            root.findViewById<TextInputLayout>(R.id.rsMaxHrLayout).error = "Maximum HR cannot be below average HR."
            invalidEffort = true
        }
        val minutes = whole(root, R.id.rsRunMinutes, R.id.rsRunMinutesLayout, 600, "minutes")
        val seconds = whole(root, R.id.rsRunSeconds, R.id.rsRunSecondsLayout, 59, "seconds")
        val zeroDuration = minutes == 0 && seconds == 0
        if (zeroDuration) root.findViewById<TextInputLayout>(R.id.rsRunMinutesLayout).error = "Total duration must be greater than zero."
        if (type == types[0] || distance == null || invalidEffort || minutes == null || seconds == null || zeroDuration) {
            showError(root, "Check the highlighted fields before analysing.")
            return
        }
        val result = try { RunningCalculator.analyze(RunInput(type, distance, minutes, seconds, null, avgHr, maxHr, rpe)) }
        catch (e: IllegalArgumentException) { showError(root, e.message ?: "Check your running inputs."); return }
        showReport(root, result)
    }

    private fun showError(root: View, message: String) {
        root.findViewById<TextView>(R.id.rsRunMessage).apply { text = message; visibility = View.VISIBLE }
    }
    private fun format(value: Double) = String.format(Locale.US, "%.2f", value)
    private fun showReport(root: View, result: RunResult) {
        val report = root.findViewById<View>(R.id.rsRunReport)
        report.findViewById<TextView>(R.id.rsRunPace).text = "${RunningCalculator.paceText(result.paceSeconds)} /km"
        report.findViewById<TextView>(R.id.rsRunSpeed).text = "${format(result.speedKmh)} km/h"
        report.findViewById<TextView>(R.id.rsRunSummary).text = "Run type: ${result.input.type}\nDistance: ${format(result.distanceKm)} km\nDuration: ${result.input.minutes}m ${result.input.seconds}s" + result.effortText()
        ReportSaver.bind(requireContext(), viewLifecycleOwner, ActivityRecord(run = result),
            report.findViewById(R.id.rsRunComparison), report.findViewById(R.id.rsRunSaveFeedback),
            report.findViewById(R.id.rsRunSave), report.findViewById(R.id.rsRunShare))
        report.visibility = View.VISIBLE
        val keyboard = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        keyboard?.hideSoftInputFromWindow(root.windowToken, 0)
        val scroll = root as ScrollView
        scroll.post { scroll.smoothScrollTo(0, report.top) }
    }
}

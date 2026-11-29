package com.example.repstride

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.DateFormat
import java.util.Date

class HistoryFragment : Fragment(R.layout.fragment_history) {
    private val filters = listOf("All activities", "Calisthenics", "Running")

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val filter = view.findViewById<Spinner>(R.id.rsHistoryFilter)
        filter.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, filters).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        filter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, selected: View?, position: Int, id: Long) { render(view) }
            override fun onNothingSelected(parent: AdapterView<*>?) { render(view) }
        }
        render(view)
    }

    override fun onResume() {
        super.onResume()
        view?.let { render(it) }
    }

    private fun date(record: ActivityRecord): String = DateFormat.getDateTimeInstance(
        DateFormat.MEDIUM, DateFormat.SHORT).format(Date(record.timestamp))

    private fun render(root: View) {
        val list = root.findViewById<LinearLayout>(R.id.rsHistoryList)
        val count = root.findViewById<TextView>(R.id.rsHistoryCount)
        val message = root.findViewById<TextView>(R.id.rsHistoryMessage)
        list.removeAllViews()
        message.visibility = View.GONE
        val all = try { StorageManager(requireContext()).load() } catch (e: Exception) {
            count.text = "History unavailable"
            message.text = "Saved history could not be read. Existing data has not been overwritten."
            message.visibility = View.VISIBLE
            return
        }
        val selection = root.findViewById<Spinner>(R.id.rsHistoryFilter).selectedItemPosition
        val visible = all.filter { when (selection) { 1 -> !it.isRun; 2 -> it.isRun; else -> true } }
        count.text = "${visible.size} shown • ${all.size} saved"
        if (visible.isEmpty()) {
            message.text = if (all.isEmpty()) "No saved activities yet. Analyse a workout or run, then tap Save activity." else "No activities match this filter."
            message.visibility = View.VISIBLE
        }
        visible.forEach { record ->
            val card = layoutInflater.inflate(R.layout.item_rs_history, list, false)
            card.isSaveFromParentEnabled = false
            card.findViewById<TextView>(R.id.rsHistoryDate).text = date(record)
            card.findViewById<TextView>(R.id.rsHistoryTitle).text = record.title
            card.findViewById<TextView>(R.id.rsHistorySummary).text = record.summary
            card.findViewById<MaterialButton>(R.id.rsHistoryOpen).apply {
                contentDescription = "View ${record.title} recorded ${date(record)}"
                setOnClickListener {
                    val earlier = all.dropWhile { it.id != record.id }.drop(1)
                    MaterialAlertDialogBuilder(requireContext()).setTitle(record.title)
                        .setMessage("${date(record)}\n\n${record.details()}\n\nPrevious performance\n${ActivityComparison.describe(record, earlier)}")
                        .setNeutralButton("Share") { _, _ -> ShareManager.send(requireContext(), ShareText.activity(record)) }
                        .setPositiveButton("Close", null).show()
                }
            }
            card.findViewById<MaterialButton>(R.id.rsHistoryDelete).apply {
                contentDescription = "Delete ${record.title} recorded ${date(record)}"
                setOnClickListener {
                    MaterialAlertDialogBuilder(requireContext()).setTitle("Delete activity?")
                        .setMessage("Delete ${record.title} from ${date(record)}? This cannot be undone.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            val success = try { StorageManager(requireContext()).delete(record.id) } catch (e: Exception) { false }
                            if (success) render(root)
                            else MaterialAlertDialogBuilder(requireContext()).setTitle("Could not delete")
                                .setMessage("Your history could not be updated. Please try again.").setPositiveButton("OK", null).show()
                        }.show()
                }
            }
            list.addView(card)
        }
    }
}

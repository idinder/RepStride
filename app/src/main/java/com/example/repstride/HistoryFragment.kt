package com.example.repstride

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.DateFormat
import java.util.Date

class HistoryFragment : Fragment(R.layout.fragment_history) {
    private var renderJob: Job? = null
    private var visibleLimit = 50
    private var activeDialog: androidx.appcompat.app.AlertDialog? = null

    override fun onDestroyView() {
        activeDialog?.dismiss()
        activeDialog = null
        super.onDestroyView()
    }
    private val filters = listOf("All activities", "Calisthenics", "Running")

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val profile = ActiveProfile.key()
        val dao = RepStrideDatabase.get(requireContext()).activities()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    dao.observeActivityChanges(profile).collect {
                        if (ActiveProfile.key() == profile) render(view)
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { /* Existing onResume load reports database errors. */ }
            }
        }
        val filter = view.findViewById<Spinner>(R.id.rsHistoryFilter)
        filter.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, filters).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        filter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, selected: View?, position: Int, id: Long) { visibleLimit = 50; render(view) }
            override fun onNothingSelected(parent: AdapterView<*>?) { visibleLimit = 50; render(view) }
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
        renderJob?.cancel()
        val storage = StorageManager(requireContext())
        renderJob = viewLifecycleOwner.lifecycleScope.launch {
            val list = root.findViewById<LinearLayout>(R.id.rsHistoryList)
            val count = root.findViewById<TextView>(R.id.rsHistoryCount)
            list.removeAllViews()
            count.text = "Loading ${ActiveProfile.label(storage.owner)} history…"
            val message = root.findViewById<TextView>(R.id.rsHistoryMessage)
            message.visibility = View.GONE
            val all = try { storage.load() } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    count.text = "History unavailable"
                    message.text = "Saved history could not be read. Existing data has not been overwritten. Reopen History to retry."
                    message.visibility = View.VISIBLE
                    return@launch
                }
            if (ActiveProfile.key() == storage.owner) showRecords(root, storage, all)
        }
    }

    private fun showRecords(root: View, storage: StorageManager, all: List<ActivityRecord>) {
        val list = root.findViewById<LinearLayout>(R.id.rsHistoryList)
        val count = root.findViewById<TextView>(R.id.rsHistoryCount)
        val message = root.findViewById<TextView>(R.id.rsHistoryMessage)
        list.removeAllViews()
        message.visibility = View.GONE
        val selection = root.findViewById<Spinner>(R.id.rsHistoryFilter).selectedItemPosition
        val visible = all.filter { when (selection) { 1 -> !it.isRun; 2 -> it.isRun; else -> true } }
        count.text = "${minOf(visible.size, visibleLimit)} of ${visible.size} matching • ${all.size} saved • ${ActiveProfile.label(storage.owner)}"
        if (visible.isEmpty()) {
            message.text = if (all.isEmpty()) "No saved activities yet. Analyse a workout or run, then tap Save activity." else "No activities match this filter."
            message.visibility = View.VISIBLE
        }
        visible.take(visibleLimit).forEach { record ->
            val card = layoutInflater.inflate(R.layout.item_rs_history, list, false)
            card.isSaveFromParentEnabled = false
            card.findViewById<TextView>(R.id.rsHistoryDate).text = date(record)
            card.findViewById<TextView>(R.id.rsHistoryTitle).text = record.title
            card.findViewById<TextView>(R.id.rsHistorySummary).text = record.summary
            card.findViewById<MaterialButton>(R.id.rsHistoryOpen).apply {
                contentDescription = "View ${record.title} recorded ${date(record)}"
                setOnClickListener {
                    if (ActiveProfile.key() != storage.owner) return@setOnClickListener
                    val earlier = all.dropWhile { it.id != record.id }.drop(1)
                    activeDialog = MaterialAlertDialogBuilder(requireContext()).setTitle(record.title)
                        .setMessage("${date(record)}\n\n${record.details()}\n\nPrevious performance\n${ActivityComparison.describe(record, earlier)}")
                        .setNeutralButton("Share") { _, _ -> if (ActiveProfile.key() == storage.owner) ShareManager.send(requireContext(), ShareText.activity(record)) }
                        .setPositiveButton("Close", null).show()
                }
            }
            card.findViewById<MaterialButton>(R.id.rsHistoryDelete).apply {
                contentDescription = "Delete ${record.title} recorded ${date(record)}"
                setOnClickListener {
                    if (ActiveProfile.key() != storage.owner) return@setOnClickListener
                    activeDialog = MaterialAlertDialogBuilder(requireContext()).setTitle("Delete activity?")
                        .setMessage("Delete ${record.title} from ${date(record)}? This cannot be undone.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            viewLifecycleOwner.lifecycleScope.launch {
                                val success = try { storage.delete(record.id) } catch (e: CancellationException) { throw e }
                                    catch (e: Exception) { false }
                                if (ActiveProfile.key() != storage.owner) return@launch
                                if (success) render(root)
                                else activeDialog = MaterialAlertDialogBuilder(requireContext()).setTitle("Could not delete")
                                    .setMessage("Your history could not be updated. Please try again.").setPositiveButton("OK", null).show()
                            }
                        }.show()
                }
            }
            list.addView(card)
        }
        if (visible.size > visibleLimit) {
            val more = MaterialButton(requireContext()).apply {
                text = "Show 50 more activities"
                setOnClickListener { visibleLimit += 50; showRecords(root, storage, all) }
            }
            list.addView(more)
        }
    }
}

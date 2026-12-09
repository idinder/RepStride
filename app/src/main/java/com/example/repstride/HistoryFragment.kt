package com.example.repstride

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

class HistoryFragment : Fragment(R.layout.fragment_history) {
    private var renderJob: Job? = null
    private var detailJob: Job? = null
    private var activeDialog: androidx.appcompat.app.AlertDialog? = null
    private var picker: DatePickerDialog? = null
    private var start: HistoryDay? = null
    private var end: HistoryDay? = null
    private var filter = HistoryFilter.all.first()
    private var range = HistoryRange()
    private val cursors = mutableListOf<HistoryCursor?>(null)
    private var next: HistoryCursor? = null
    private lateinit var storage: StorageManager

    companion object {
        private const val ARG_WEEK_FIRST = "rs_week_first"
        private const val ARG_WEEK_LAST = "rs_week_last"
        private const val STATE_FROM = "rs_history_applied_from"
        private const val STATE_UNTIL = "rs_history_applied_until"
        private const val STATE_FILTER = "rs_history_applied_filter"

        fun weekArguments(firstDay: Long, lastDay: Long): Bundle = Bundle().apply {
            putLong(ARG_WEEK_FIRST, firstDay)
            putLong(ARG_WEEK_LAST, lastDay)
        }
    }

    private fun dayAt(timestamp: Long): HistoryDay = HistoryDay.at(timestamp)

    private fun initialRange(state: Bundle?): HistoryRange {
        if (state != null && state.containsKey(STATE_FROM) && state.containsKey(STATE_UNTIL)) {
            return HistoryRange(state.getLong(STATE_FROM), state.getLong(STATE_UNTIL))
        }
        val args = arguments
        if (args != null && args.containsKey(ARG_WEEK_FIRST) && args.containsKey(ARG_WEEK_LAST)) {
            return HistoryRange.dashboardWeek(args.getLong(ARG_WEEK_FIRST), args.getLong(ARG_WEEK_LAST))
        }
        return HistoryRange()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        storage = StorageManager(requireContext())
        range = initialRange(savedInstanceState)
        start = if (range.from == 0L) null else dayAt(range.from)
        end = if (range.until == Long.MAX_VALUE) null else dayAt(range.until - 1L)
        filter = HistoryFilter.all.firstOrNull { it.label == savedInstanceState?.getString(STATE_FILTER) }
            ?: HistoryFilter.all.first()
        cursors.clear(); cursors.add(null)
        val spinner = view.findViewById<Spinner>(R.id.rsHistoryFilter)
        spinner.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item,
            HistoryFilter.all.map { it.label }).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        // Restore the applied filter ourselves so the spinner and SQL range agree.
        spinner.isSaveEnabled = false
        spinner.setSelection(HistoryFilter.all.indexOf(filter))
        view.findViewById<MaterialButton>(R.id.rsHistoryFrom).setOnClickListener { chooseDate(view, true) }
        view.findViewById<MaterialButton>(R.id.rsHistoryTo).setOnClickListener { chooseDate(view, false) }
        view.findViewById<MaterialButton>(R.id.rsHistoryLast7).setOnClickListener { recent(view, 7) }
        view.findViewById<MaterialButton>(R.id.rsHistoryLast30).setOnClickListener { recent(view, 30) }
        view.findViewById<MaterialButton>(R.id.rsHistoryApply).setOnClickListener { apply(view) }
        view.findViewById<MaterialButton>(R.id.rsHistoryReset).setOnClickListener {
            start = null; end = null; spinner.setSelection(0); updateDates(view); apply(view)
        }
        view.findViewById<MaterialButton>(R.id.rsHistoryPrev).setOnClickListener {
            if (cursors.size > 1) { cursors.removeAt(cursors.lastIndex); render(view) }
        }
        view.findViewById<MaterialButton>(R.id.rsHistoryNext).setOnClickListener {
            next?.let { cursors.add(it); render(view) }
        }
        updateDates(view)
        val dao = RepStrideDatabase.get(requireContext()).activities()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    dao.observeActivityChanges(storage.owner).collect {
                        if (ActiveProfile.key() == storage.owner) resetPage(view)
                        else clearRows(view)
                    }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { /* render() reports read errors. */ }
            }
        }
        render(view)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_FROM, range.from)
        outState.putLong(STATE_UNTIL, range.until)
        outState.putString(STATE_FILTER, filter.label)
    }

    override fun onResume() {
        super.onResume()
        view?.let { if (ActiveProfile.key() == storage.owner) resetPage(it) else clearRows(it) }
    }

    override fun onDestroyView() {
        renderJob?.cancel(); detailJob?.cancel()
        activeDialog?.dismiss(); activeDialog = null
        picker?.dismiss(); picker = null
        super.onDestroyView()
    }

    private fun date(record: ActivityRecord): String = DateFormat.getDateTimeInstance(
        DateFormat.MEDIUM, DateFormat.SHORT).format(Date(record.timestamp))

    private fun dateLabel(day: HistoryDay?): String = day?.let {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(it.calendar().time)
    } ?: "Any date"

    private fun updateDates(root: View) {
        root.findViewById<MaterialButton>(R.id.rsHistoryFrom).text = "From: ${dateLabel(start)}"
        root.findViewById<MaterialButton>(R.id.rsHistoryTo).text = "To: ${dateLabel(end)}"
    }

    private fun chooseDate(root: View, isStart: Boolean) {
        val selected = (if (isStart) start else end) ?: HistoryDay.from(Calendar.getInstance())
        picker?.dismiss()
        picker = DatePickerDialog(requireContext(), { _, y, m, d ->
            val day = HistoryDay(y, m + 1, d)
            if (isStart) start = day else end = day
            updateDates(root)
        }, selected.year, selected.month - 1, selected.day).apply { show() }
    }

    private fun recent(root: View, days: Int) {
        val now = Calendar.getInstance()
        end = HistoryDay.from(now)
        now.add(Calendar.DAY_OF_MONTH, -(days - 1))
        start = HistoryDay.from(now)
        updateDates(root)
        apply(root)
    }

    private fun apply(root: View) {
        val error = root.findViewById<TextView>(R.id.rsHistoryFilterError)
        val newRange = try { HistoryRange.days(start, end) } catch (_: IllegalArgumentException) {
            error.text = "Choose a valid date range. Start date must not be after end date."
            error.visibility = View.VISIBLE
            return
        }
        error.visibility = View.GONE
        range = newRange
        filter = HistoryFilter.all.getOrElse(root.findViewById<Spinner>(R.id.rsHistoryFilter).selectedItemPosition) { HistoryFilter.all.first() }
        resetPage(root)
    }

    private fun resetPage(root: View) {
        cursors.clear(); cursors.add(null); render(root)
    }

    private fun clearRows(root: View) {
        root.findViewById<LinearLayout>(R.id.rsHistoryList).removeAllViews()
        root.findViewById<MaterialButton>(R.id.rsHistoryPrev).isEnabled = false
        root.findViewById<MaterialButton>(R.id.rsHistoryNext).isEnabled = false
        next = null
    }

    private fun render(root: View) {
        renderJob?.cancel(); detailJob?.cancel()
        activeDialog?.dismiss(); activeDialog = null
        clearRows(root)
        val count = root.findViewById<TextView>(R.id.rsHistoryCount)
        val message = root.findViewById<TextView>(R.id.rsHistoryMessage)
        message.visibility = View.GONE
        if (ActiveProfile.key() != storage.owner) { count.text = "Profile changed. Reopen History."; return }
        count.text = "Loading history…"
        val selected = filter; val selectedRange = range; val cursor = cursors.last()
        renderJob = viewLifecycleOwner.lifecycleScope.launch {
            val page = try { storage.historyPage(selected, selectedRange, cursor) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                count.text = "History unavailable"
                message.text = "Saved history could not be read. Existing data has not been overwritten. Reopen History to retry."
                message.visibility = View.VISIBLE
                return@launch
            }
            if (ActiveProfile.key() == storage.owner) showRecords(root, page)
        }
    }

    private fun showRecords(root: View, page: HistoryPage) {
        val list = root.findViewById<LinearLayout>(R.id.rsHistoryList)
        val count = root.findViewById<TextView>(R.id.rsHistoryCount)
        val message = root.findViewById<TextView>(R.id.rsHistoryMessage)
        val first = if (page.records.isEmpty()) 0 else (cursors.size - 1) * 50 + 1
        val last = if (page.records.isEmpty()) 0 else first + page.records.size - 1
        count.text = "${filter.label} • Page ${cursors.size}\nShowing $first–$last matching • ${page.totalSaved} total saved\n${ActiveProfile.label(storage.owner)}"
        if (page.records.isEmpty()) {
            message.text = if (page.totalSaved == 0) "No saved activities yet. Analyse a workout or run, then tap Save activity." else "No activities match this date range and filter."
            message.visibility = View.VISIBLE
        }
        next = page.next
        root.findViewById<MaterialButton>(R.id.rsHistoryPrev).isEnabled = cursors.size > 1
        root.findViewById<MaterialButton>(R.id.rsHistoryNext).isEnabled = next != null
        page.records.forEach { record ->
            val card = layoutInflater.inflate(R.layout.item_rs_history, list, false)
            card.isSaveFromParentEnabled = false
            card.findViewById<TextView>(R.id.rsHistoryDate).text = date(record)
            card.findViewById<TextView>(R.id.rsHistoryTitle).text = record.title
            card.findViewById<TextView>(R.id.rsHistorySummary).text = record.summary
            card.findViewById<MaterialButton>(R.id.rsHistoryOpen).apply {
                contentDescription = "View ${record.title} recorded ${date(record)}"
                setOnClickListener { openRecord(record) }
            }
            card.findViewById<MaterialButton>(R.id.rsHistoryDelete).apply {
                contentDescription = "Delete ${record.title} recorded ${date(record)}"
                setOnClickListener {
                    if (ActiveProfile.key() != storage.owner) return@setOnClickListener
                    detailJob?.cancel()
                    activeDialog?.dismiss()
                    activeDialog = MaterialAlertDialogBuilder(requireContext()).setTitle("Delete activity?")
                        .setMessage("Delete ${record.title} from ${date(record)}? This cannot be undone.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ ->
                            viewLifecycleOwner.lifecycleScope.launch {
                                val success = try { storage.delete(record.id) } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { false }
                                if (ActiveProfile.key() != storage.owner) return@launch
                                if (success) resetPage(root)
                                else activeDialog = MaterialAlertDialogBuilder(requireContext()).setTitle("Could not delete")
                                    .setMessage("Your history could not be updated. Please try again.").setPositiveButton("OK", null).show()
                            }
                        }.show()
                }
            }
            list.addView(card)
        }
    }

    private fun openRecord(record: ActivityRecord) {
        if (ActiveProfile.key() != storage.owner) return
        detailJob?.cancel(); activeDialog?.dismiss()
        detailJob = viewLifecycleOwner.lifecycleScope.launch {
            val comparison = try { ActivityComparison.describe(record, storage.previousFor(record)) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { "Previous performance unavailable. Reopen History to retry." }
            if (ActiveProfile.key() != storage.owner || !isResumed) return@launch
            activeDialog = MaterialAlertDialogBuilder(requireContext()).setTitle(record.title)
                .setMessage("${date(record)}\n\n${record.details()}\n\nPrevious performance\n$comparison")
                .setNeutralButton("Share") { _, _ -> if (ActiveProfile.key() == storage.owner) ShareManager.send(requireContext(), ShareText.activity(record)) }
                .setPositiveButton("Close", null).show()
        }
    }
}

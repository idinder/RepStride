package com.example.repstride

import android.animation.ValueAnimator
import android.app.DatePickerDialog
import android.widget.ScrollView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnPreDraw
import com.google.android.material.card.MaterialCardView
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
    private var sort = HistorySort.NEWEST
    private val cursors = mutableListOf<HistoryCursor?>(null)
    private var next: HistoryCursor? = null
    private lateinit var storage: StorageManager
    private var filtersExpanded = false
    private var pendingRecordId: String? = null
    private var focusAnimator: ValueAnimator? = null
    private var focusedCard: MaterialCardView? = null
    private var originalCardColor: android.content.res.ColorStateList? = null

    companion object {
        private const val ARG_WEEK_FIRST = "rs_week_first"
        private const val ARG_WEEK_LAST = "rs_week_last"
        private const val STATE_FROM = "rs_history_applied_from"
        private const val STATE_UNTIL = "rs_history_applied_until"
        private const val STATE_FILTER = "rs_history_applied_filter"
        private const val ARG_RECORD_ID = "rs_history_record_id"
        private const val ARG_RECORD_OWNER = "rs_history_record_owner"
        private const val STATE_PENDING_ID = "rs_history_pending_id"
        private const val STATE_EXPANDED = "rs_history_filters_expanded"

        fun activityArguments(recordId: String, owner: String): Bundle = Bundle().apply {
            putString(ARG_RECORD_ID, recordId)
            putString(ARG_RECORD_OWNER, owner)
        }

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
        view.findViewById<MaterialButton>(R.id.rsHistoryAnalytics).setOnClickListener { RunningProgressDialog.open(parentFragmentManager) }
        view.findViewById<MaterialButton>(R.id.rsHistoryStrengthAnalytics).setOnClickListener { StrengthProgressDialog.open(parentFragmentManager) }
        storage = StorageManager(requireContext())
        pendingRecordId = if (arguments?.getString(ARG_RECORD_OWNER) == storage.owner) {
            if (savedInstanceState == null) arguments?.getString(ARG_RECORD_ID)
            else savedInstanceState.getString(STATE_PENDING_ID)
        } else null
        filtersExpanded = savedInstanceState?.getBoolean(STATE_EXPANDED) ?: false
        range = initialRange(savedInstanceState)
        start = if (range.from == 0L) null else dayAt(range.from)
        end = if (range.until == Long.MAX_VALUE) null else dayAt(range.until - 1L)
        filter = HistoryFilter.all.firstOrNull { it.label == savedInstanceState?.getString(STATE_FILTER) }
            ?: HistoryFilter.all.first()
        sort = HistorySort.entries.firstOrNull { it.name == savedInstanceState?.getString("rs_history_sort") } ?: HistorySort.NEWEST
        if (pendingRecordId != null) { sort = HistorySort.NEWEST; filter = HistoryFilter.all.first(); range = HistoryRange(); start = null; end = null }
        val sortPicker = view.findViewById<Spinner>(R.id.rsHistorySort)
        sortPicker.adapter = ArrayAdapter(requireContext(), R.layout.rs_spinner_selected, HistorySort.entries.map { it.label }).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        sortPicker.isSaveEnabled = false
        sortPicker.setSelection(sort.ordinal)
        cursors.clear(); cursors.add(null)
        val spinner = view.findViewById<Spinner>(R.id.rsHistoryFilter)
        spinner.adapter = ArrayAdapter(requireContext(), R.layout.rs_spinner_selected,
            HistoryFilter.all.map { it.label }).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        // Restore the applied filter ourselves so the spinner and SQL range agree.
        spinner.isSaveEnabled = false
        spinner.setSelection(HistoryFilter.all.indexOf(filter))
        view.findViewById<MaterialButton>(R.id.rsHistoryFilterToggle).setOnClickListener {
            setFiltersExpanded(view, !filtersExpanded)
        }
        setFiltersExpanded(view, filtersExpanded)
        view.findViewById<MaterialButton>(R.id.rsHistoryFrom).setOnClickListener { chooseDate(view, true) }
        view.findViewById<MaterialButton>(R.id.rsHistoryTo).setOnClickListener { chooseDate(view, false) }
        view.findViewById<MaterialButton>(R.id.rsHistoryLast7).setOnClickListener { recent(view, 7) }
        view.findViewById<MaterialButton>(R.id.rsHistoryLast30).setOnClickListener { recent(view, 30) }
        view.findViewById<MaterialButton>(R.id.rsHistoryApply).setOnClickListener { apply(view) }
        view.findViewById<MaterialButton>(R.id.rsHistoryReset).setOnClickListener {
            start = null; end = null; spinner.setSelection(0); sortPicker.setSelection(0); updateDates(view); apply(view)
        }
        view.findViewById<MaterialButton>(R.id.rsHistoryPrev).setOnClickListener {
            if (cursors.size > 1) { pendingRecordId = null; cursors.removeAt(cursors.lastIndex); render(view) }
        }
        view.findViewById<MaterialButton>(R.id.rsHistoryNext).setOnClickListener {
            next?.let { pendingRecordId = null; cursors.add(it); render(view) }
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
        outState.putString("rs_history_sort",sort.name)
        outState.putString(STATE_PENDING_ID, pendingRecordId)
        outState.putBoolean(STATE_EXPANDED, filtersExpanded)
    }

    override fun onResume() {
        super.onResume()
        view?.let { if (ActiveProfile.key() == storage.owner) resetPage(it) else clearRows(it) }
    }

    override fun onDestroyView() {
        renderJob?.cancel(); detailJob?.cancel()
        clearHighlight()
        activeDialog?.dismiss(); activeDialog = null
        picker?.dismiss(); picker = null
        super.onDestroyView()
    }

    private fun date(record: ActivityRecord): String = record.run?.input?.details?.activityDate ?: DateFormat.getDateTimeInstance(
        DateFormat.MEDIUM, DateFormat.SHORT).format(Date(record.timestamp))

    private fun dateLabel(day: HistoryDay?): String = day?.let {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(it.calendar().time)
    } ?: "Any date"

    private fun setFiltersExpanded(root: View, expanded: Boolean) {
        filtersExpanded = expanded
        root.findViewById<View>(R.id.rsHistoryFilterPanel).visibility = if (expanded) View.VISIBLE else View.GONE
        root.findViewById<MaterialButton>(R.id.rsHistoryFilterToggle).apply {
            text = if (expanded) "Hide filters" else "Show filters"
            setIconResource(if (expanded) R.drawable.rs_ic_expand_less else R.drawable.rs_ic_expand_more)
        }
    }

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
        sort = HistorySort.entries.getOrElse(root.findViewById<Spinner>(R.id.rsHistorySort).selectedItemPosition) { HistorySort.NEWEST }
        if (sort.runningOnly && filter.kind !in setOf(HistoryFilter.Kind.RUN, HistoryFilter.Kind.RUN_TYPE)) {
            filter = HistoryFilter.all.first { it.kind == HistoryFilter.Kind.RUN }
            root.findViewById<Spinner>(R.id.rsHistoryFilter).setSelection(HistoryFilter.all.indexOf(filter))
        }
        pendingRecordId = null
        setFiltersExpanded(root, false)
        resetPage(root)
    }

    private fun resetPage(root: View) {
        cursors.clear(); cursors.add(null); render(root)
    }

    private fun clearRows(root: View) {
        clearHighlight()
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
        val selected = filter; val selectedRange = range; val selectedSort = sort; val cursor = cursors.last()
        val target = pendingRecordId
        renderJob = viewLifecycleOwner.lifecycleScope.launch {
            val page = try {
                if (target != null) {
                    val located = HistoryLocator.find(target) { after ->
                        storage.historyPage(HistoryFilter.all.first(), HistoryRange(), after)
                    }
                    cursors.clear(); cursors.addAll(located.cursors)
                    located.page
                } else storage.historyPage(selected, selectedRange, cursor, selectedSort)
            }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                count.text = "History unavailable"
                message.text = "Saved history could not be read. Existing data has not been overwritten. Reopen History to retry."
                message.visibility = View.VISIBLE
                return@launch
            }
            if (ActiveProfile.key() == storage.owner) {
                showRecords(root, page)
                if (target != null && page.records.none { it.id == target }) {
                    pendingRecordId = null
                    message.text = "That activity is no longer available. Showing your saved history."
                    message.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun showRecords(root: View, page: HistoryPage) {
        val list = root.findViewById<LinearLayout>(R.id.rsHistoryList)
        val count = root.findViewById<TextView>(R.id.rsHistoryCount)
        val message = root.findViewById<TextView>(R.id.rsHistoryMessage)
        val first = if (page.records.isEmpty()) 0 else (cursors.size - 1) * 50 + 1
        val last = if (page.records.isEmpty()) 0 else first + page.records.size - 1
        count.text = "${filter.label} • ${sort.label} • Page ${cursors.size}\nShowing $first–$last matching • ${page.totalSaved} total saved\n${ActiveProfile.label(storage.owner)}"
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
            card.findViewById<TextView>(R.id.rsHistoryDate).text = (if(record.workout!=null) "STRENGTH" else "RUN / WALK") + " · " + date(record)
            card.findViewById<TextView>(R.id.rsHistoryTitle).text = record.title
            card.findViewById<TextView>(R.id.rsHistorySummary).text = record.run?.let(RunningSessionReport::summary) ?: record.summary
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
            if(record.workout!=null) {
                val ui=StrengthHistoryViews(requireContext())
                val area=ui.column().apply { visibility=View.GONE }
                val parent=card.findViewById<TextView>(R.id.rsHistoryTitle).parent as LinearLayout
                val toggle=ui.exerciseToggle("Show exercises · ${record.workout.exercises.size}")
                ui.updateExerciseToggle(toggle,"Show exercises · ${record.workout.exercises.size}",false)
                val position=parent.indexOfChild(card.findViewById<TextView>(R.id.rsHistorySummary))+1
                parent.addView(toggle,position);parent.addView(area,position+1)
                toggle.setOnClickListener {
                    val show=area.visibility!=View.VISIBLE
                    if(show&&area.childCount==0)ui.exercises(area,record.workout)
                    area.visibility=if(show)View.VISIBLE else View.GONE
                    ui.updateExerciseToggle(toggle,if(show)"Hide exercises" else "Show exercises · ${record.workout.exercises.size}",show)
                }
            }
            list.addView(card)
            if (record.id == pendingRecordId) highlightWhenLaidOut(root, card as MaterialCardView, record)
        }
    }

    private fun clearHighlight() {
        focusAnimator?.cancel(); focusAnimator = null
        val card = focusedCard
        val original = originalCardColor
        if (card != null && original != null) card.setCardBackgroundColor(original)
        focusedCard = null; originalCardColor = null
    }

    private fun highlightWhenLaidOut(root: View, card: MaterialCardView, record: ActivityRecord) {
        // Wait for the new list to be measured; an obsolete render must not scroll a new list.
        root.doOnPreDraw {
            if (view !== root || !card.isAttachedToWindow || pendingRecordId != record.id ||
                ActiveProfile.key() != storage.owner) return@doOnPreDraw
            val scroll = root as ScrollView
            val scrollLocation = IntArray(2); val cardLocation = IntArray(2)
            scroll.getLocationOnScreen(scrollLocation); card.getLocationOnScreen(cardLocation)
            val inset = (12 * resources.displayMetrics.density).toInt()
            scroll.scrollTo(0, (scroll.scrollY + cardLocation[1] - scrollLocation[1] - inset).coerceAtLeast(0))
            clearHighlight()
            val original = card.cardBackgroundColor
            focusedCard = card; originalCardColor = original
            val primary = ContextCompat.getColor(card.context, R.color.rs_primary)
            val base = original.defaultColor
            val tinted = ColorUtils.blendARGB(base, primary, 0.20f)
            card.setCardBackgroundColor(tinted)
            card.announceForAccessibility("${record.title}, activity located in history")
            val animator = ValueAnimator.ofArgb(tinted, base).apply {
                startDelay = 350L
                duration = 1300L
                addUpdateListener { card.setCardBackgroundColor(it.animatedValue as Int) }
                addListener(object : android.animation.AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: android.animation.Animator) { cancelled = true }
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        card.setCardBackgroundColor(original)
                        if (focusedCard === card) {
                            if (!cancelled && pendingRecordId == record.id) pendingRecordId = null
                            focusedCard = null; originalCardColor = null; focusAnimator = null
                        }
                    }
                })
            }
            focusAnimator = animator
            animator.start()
        }
    }

    private fun showRunDetails(record: ActivityRecord, previous: List<ActivityRecord>?, comparison: String) {
        val context = requireContext()
        fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
        val scroll = ScrollView(context)
        val content = LinearLayout(context).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(20),dp(4),dp(20),dp(16)) }
        scroll.addView(content)
        fun text(value: String, heading: Boolean = false) = TextView(context).apply {
            this.text=value; textSize=if(heading) 17f else 14f
            setTextColor(ContextCompat.getColor(context,if(heading) R.color.rs_primary else R.color.rs_text))
            if(heading) setTypeface(typeface,android.graphics.Typeface.BOLD)
            setPadding(0,dp(if(heading) 14 else 4),0,dp(2))
        }
        RunningSessionReport.sections(record,previous.orEmpty()).forEach { section ->
            content.addView(text(section.title,true))
            if(section.title=="Historical comparison") content.addView(text(comparison))
            else section.lines.forEach { content.addView(text(it)) }
        }
        record.run?.let { RunningProgressViews(context).intervalBars(content,it) }
        // Keep all actions inside the scrollable detail view to fit small screens.
        fun action(label: String, block: () -> Unit) {
            content.addView(MaterialButton(context).apply { this.text=label; minHeight=dp(48); isAllCaps=false; setOnClickListener { if(ActiveProfile.key()==storage.owner) block() } })
        }
        action("Edit session") { activeDialog?.dismiss(); (activity as? MainActivity)?.openRunEditor(record,storage.owner,false) }
        action("Duplicate configuration") { activeDialog?.dismiss(); (activity as? MainActivity)?.openRunEditor(record,storage.owner,true) }
        action("Share summary") { ShareManager.send(context,ShareText.activity(record)) }
        activeDialog = MaterialAlertDialogBuilder(context).setTitle(record.title).setView(scroll).setPositiveButton("Close",null).show()
    }

    private fun openRecord(record: ActivityRecord) {
        if (ActiveProfile.key() != storage.owner) return
        detailJob?.cancel(); activeDialog?.dismiss()
        detailJob = viewLifecycleOwner.lifecycleScope.launch {
            val previous = try { storage.previousFor(record) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            if (ActiveProfile.key() != storage.owner || !isResumed) return@launch
            val comparison = previous?.let { ActivityComparison.describe(record,it) } ?: "Previous performance unavailable. Reopen History to retry."
            if (record.isRun) {
                showRunDetails(record, previous, comparison)
                return@launch
            }
            val ui=StrengthHistoryViews(requireContext())
            val visuals=StrengthVisuals(requireContext())
            val scroll=ScrollView(requireContext());val content=ui.column().apply{setPadding(visuals.dp(16),visuals.dp(8),visuals.dp(16),visuals.dp(16))};scroll.addView(content)
            content.addView(visuals.muted(date(record)))
            val equivalent=try { storage.previousStrengthSession(record) } catch(e:CancellationException){throw e} catch(_:Exception){null}
            if(ActiveProfile.key()!=storage.owner || !isResumed)return@launch
            ui.report(record,comparison,listOfNotNull(equivalent),content)
            ui.reportActions(content,{editStrength(record,true)},{editStrength(record,false)},{repeatStrength(record)},{if(ActiveProfile.key()==storage.owner)ShareManager.send(requireContext(),ShareText.activity(record))})
            activeDialog=MaterialAlertDialogBuilder(requireContext()).setTitle(record.title).setView(scroll).setPositiveButton("Close",null).show()
        }
    }
    private fun editStrength(record:ActivityRecord,renameOnly:Boolean) {
        if(ActiveProfile.key()!=storage.owner)return
        activeDialog?.dismiss()
        activeDialog=StrengthHistoryViews(requireContext()).edit(record,renameOnly) { result ->
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    if(ActiveProfile.key()!=storage.owner)return@launch
                    storage.editWorkout(record,result)
                    if(ActiveProfile.key()==storage.owner) view?.let { resetPage(it) }
                } catch(e:CancellationException){throw e} catch(e:Exception){
                    if(isAdded&&ActiveProfile.key()==storage.owner)activeDialog=MaterialAlertDialogBuilder(requireContext()).setTitle("Could not save edit").setMessage(e.message?:"Reopen History and retry.").setPositiveButton("OK",null).show()
                }
            }
        }
    }
    private fun repeatStrength(record:ActivityRecord) {
        if(ActiveProfile.key()!=storage.owner)return
        activeDialog?.dismiss()
        val draftStore=StrengthDraftStore(requireContext(),storage.owner)
        val next=try { StrengthHistory.repeat(record) } catch(e:Exception){
            activeDialog=MaterialAlertDialogBuilder(requireContext()).setTitle("Cannot repeat workout").setMessage(e.message).setPositiveButton("OK",null).show();return
        }
        // Do not overwrite an unfinished workout silently, even if its data is unreadable.
        val existing=runCatching{draftStore.load()}
        if(existing.isFailure){activeDialog=MaterialAlertDialogBuilder(requireContext()).setTitle("Draft unavailable").setMessage("Open Track to review or recover the existing draft first.").setPositiveButton("OK",null).show();return}
        fun start() {
            if(ActiveProfile.key()!=storage.owner)return
            val ok=runCatching { draftStore.save(next,true) }.getOrDefault(false)
            if(ok)(activity as? MainActivity)?.openTrack(false)
            else activeDialog=MaterialAlertDialogBuilder(requireContext()).setTitle("Could not save draft").setPositiveButton("OK",null).show()
        }
        if(existing.getOrNull()!=null)activeDialog=MaterialAlertDialogBuilder(requireContext()).setTitle("Replace unfinished draft?").setMessage("This replaces only your unfinished local workout, not saved history. Actual measurements will start blank.").setNegativeButton("Cancel",null).setPositiveButton("Replace draft"){_,_->start()}.show()
        else start()
    }
}

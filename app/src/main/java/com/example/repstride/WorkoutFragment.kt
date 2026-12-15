package com.example.repstride

import android.app.DatePickerDialog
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
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.Locale

class WorkoutFragment : Fragment(R.layout.fragment_track) {
    private data class ExerciseViews(val card: View, val sets: MutableList<View> = mutableListOf(), var selected: Int = 0, var previous: ExerciseInput? = null, var previousJob: Job? = null, var target: StrengthTarget? = null, var technique: Boolean? = null, var settingsExpanded:Boolean=false)
    private val exercises=mutableListOf<ExerciseViews>()
    private val names=(listOf("Select exercise")+ExerciseCatalog.names).toTypedArray()
    private val kinds=WorkoutSessionKind.values()
    private val rirLabels=arrayOf("RIR not recorded","0 RIR","1 RIR","2 RIR","3 RIR","4 RIR","5+ RIR")
    private lateinit var root: View
    private lateinit var container: LinearLayout
    private lateinit var report: View
    private lateinit var store: StrengthDraftStore
    private lateinit var plans: StrengthPlanStore
    private lateinit var storage: StorageManager
    private lateinit var draft: StrengthSessionDraft
    private var expandedExercise: Int? = null
    private var sessionDetailsExpanded = false
    private var rendering=false
    private var blocked=true
    private var saved=false
    private var corrupt=false
    private var restTimer: RestTimerController?=null
    private var holdDialog: HoldStopwatchDialog?=null
    private var templateLibrary: TemplateLibraryDialog?=null
    private var exercisePickerDialog: androidx.appcompat.app.AlertDialog?=null
    private fun field(id:Int)=root.findViewById<TextInputEditText>(id)
    private fun button(id:Int)=root.findViewById<MaterialButton>(id)
    private fun status(text:String) { root.findViewById<TextView>(R.id.rsSessionStatus).text=text }
    private fun message(text:String) { root.findViewById<TextView>(R.id.rsWorkoutMessage).apply { this.text=text; visibility=View.VISIBLE } }
    private fun active() = !rendering && !blocked && !saved && !draft.paused && ActiveProfile.key()==storage.owner
    private fun canWrite() = !rendering && !blocked && !saved && !corrupt && ActiveProfile.key()==storage.owner
    private fun nameOf(e:ExerciseViews)=names.getOrElse(e.selected){names[0]}
    private fun text(v:View,id:Int)=v.findViewById<TextInputEditText>(id).text?.toString().orEmpty()
    private fun spinner(v:View,id:Int)=v.findViewById<Spinner>(id)
    private fun adapt(spinner:Spinner, labels:Array<String>) { spinner.adapter=ArrayAdapter(requireContext(),R.layout.rs_spinner_selected,labels).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) } }
    private fun listen(spinner:Spinner, onSelected:(Int)->Unit) { spinner.onItemSelectedListener=object:AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent:AdapterView<*>?, selected:View?, position:Int,id:Long) { onSelected(position) }
        override fun onNothingSelected(parent:AdapterView<*>?)=Unit
    } }
    private fun watch(input:TextInputEditText, changed:()->Unit) { input.addTextChangedListener(object:TextWatcher {
        override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int)=Unit
        override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int)=changed()
        override fun afterTextChanged(s:Editable?)=Unit
    }) }
    override fun onViewCreated(view:View,state:Bundle?) {
        super.onViewCreated(view,state)
        blocked=true;saved=false;corrupt=false;rendering=false;expandedExercise=null;sessionDetailsExpanded=false
        root=view;container=view.findViewById(R.id.rsExercises);report=view.findViewById(R.id.rsWorkoutReport)
        // Our profile-scoped draft is authoritative, not Android's duplicate row IDs or old view state.
        view.isSaveFromParentEnabled=false
        view.findViewById<View>(R.id.rsSessionHeader).isSaveFromParentEnabled=false
        view.findViewById<View>(R.id.rsStrengthEditor).isSaveFromParentEnabled=false
        storage=StorageManager(requireContext());store=StrengthDraftStore(requireContext(),storage.owner);plans=StrengthPlanStore(requireContext(),storage.owner)
        button(R.id.rsWorkoutStrengthAnalytics).setOnClickListener { StrengthProgressDialog.open(parentFragmentManager) }
        restTimer=RestTimerController(view,state?.getBundle("rs_rest_timer")?.takeIf { state?.getString("rs_owner")==storage.owner },storage.owner)
        val autoRest=root.findViewById<android.widget.CheckBox>(R.id.rsAutoRest)
        val prefs=requireContext().getSharedPreferences("repstride_quick_logger_v1",android.content.Context.MODE_PRIVATE)
        val autoKey="autoRest:${storage.owner}"
        autoRest.isChecked=prefs.getBoolean(autoKey,false)
        autoRest.setOnCheckedChangeListener { _,checked -> if(active()) prefs.edit().putBoolean(autoKey,checked).apply() }
        button(R.id.rsFocusBack).setOnClickListener { if(active()) focusExercise(null) }
        button(R.id.rsFocusPrevious).setOnClickListener { if(active()) QuickSetLogger.next(expandedExercise,-1,exercises.size)?.let { focusExercise(it) } }
        button(R.id.rsFocusNext).setOnClickListener { if(active()) QuickSetLogger.next(expandedExercise,1,exercises.size)?.let { focusExercise(it) } }
        var restored:StrengthSessionDraft?=null
        try { restored=store.load() } catch(e:Exception) { corrupt=true }
        draft=restored ?: StrengthSessionDraft.fresh()
        val kind=spinner(root,R.id.rsSessionKind); adapt(kind,kinds.map { it.name }.toTypedArray())
        listen(kind) { p -> if(active() && p in kinds.indices && draft.kind!=kinds[p]) {
            draft=draft.copy(kind=kinds[p]); field(R.id.rsSessionName).setText(WorkoutSessionInfo.suggestedName(draft.kind,draft.timestamp).orEmpty()); changed()
        } }
        listOf(R.id.rsSessionName,R.id.rsSessionDuration,R.id.rsSessionRpe,R.id.rsSessionBodyweight,R.id.rsSessionNotes).forEach { watch(field(it)){ changed() } }
        button(R.id.rsSessionDate).setOnClickListener { if(active()) selectDate() }
        button(R.id.rsSessionOptions).setOnClickListener { val optional=root.findViewById<View>(R.id.rsSessionOptional);optional.visibility=if(optional.visibility==View.VISIBLE) View.GONE else View.VISIBLE }
        button(R.id.rsSessionPause).setOnClickListener { if(canWrite()) {
            capture();val before=draft;draft=draft.copy(paused=!draft.paused);if(persist(true)) { refreshState();report.visibility=View.GONE; if(!draft.paused) status("Workout draft resumed") } else draft=before
        } }
        button(R.id.rsSessionNew).setOnClickListener { if(!blocked || corrupt || saved) {
            if(ActiveProfile.key()!=storage.owner) return@setOnClickListener
            if(saved) reset() else MaterialAlertDialogBuilder(requireContext()).setTitle("Start a new session?").setMessage("Discard only this unfinished local draft? Saved history will not change.")
                .setNegativeButton("Cancel",null).setPositiveButton("Discard draft") { _,_-> reset() }.show()
        } }
        button(R.id.rsSessionDetailsToggle).setOnClickListener { if(active()) { sessionDetailsExpanded=!sessionDetailsExpanded;refreshSessionHeader() } }
        button(R.id.rsStrengthTemplates).setOnClickListener { if(active()) templates() }
        button(R.id.rsAddExercise).setOnClickListener { if(active()) chooseExercise() }
        button(R.id.rsAnalyzeWorkout).setOnClickListener { if(active()) analyze() }
        renderDraft()
        if(corrupt) { status("Draft could not be read. Saved history is unchanged. Choose New session to discard only the unreadable draft.");refreshState();return }
        if(restored==null) { blocked=false;refreshState() } else {
            status("Checking recovered draft…");refreshState()
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val existing=storage.savedSession(draft.id)
                    blocked=false
                    if(existing!=null) {
                        saved=true
                        status("This session ID is already saved. Open History to view it; start a new session when ready.")
                    } else status("Recovered local workout draft")
                    refreshState()
                } catch(e:CancellationException){ throw e } catch(e:Exception){ status("Could not verify draft against local history. Reopen Track to retry; draft retained.") }
            }
        }
    }
    private fun selectDate() {
        val day=HistoryDay.at(draft.timestamp)
        DatePickerDialog(requireContext(), { _,y,m,d -> if(active()) {
            val oldSuggestion=WorkoutSessionInfo.suggestedName(draft.kind,draft.timestamp)
            val newDate=String.format(Locale.US,"%04d-%02d-%02d",y,m+1,d)
            draft=draft.copy(timestamp=RunActivityDates.timestamp(newDate));button(R.id.rsSessionDate).text=dateText()
            if(field(R.id.rsSessionName).text.toString()==oldSuggestion) field(R.id.rsSessionName).setText(WorkoutSessionInfo.suggestedName(draft.kind,draft.timestamp))
            changed();exercises.forEach { previous(it) }
        } },day.year,day.month-1,day.day).apply { datePicker.maxDate=System.currentTimeMillis();show() }
    }
    private fun dateText():String=HistoryDay.at(draft.timestamp).let { String.format(Locale.US,"%04d-%02d-%02d",it.year,it.month,it.day) }
    private fun renderDraft() {
        rendering=true
        expandedExercise=null;sessionDetailsExpanded=false
        exercises.forEach { it.previousJob?.cancel() };exercises.clear();container.removeAllViews()
        spinner(root,R.id.rsSessionKind).setSelection(draft.kind.ordinal)
        button(R.id.rsSessionDate).text=dateText()
        field(R.id.rsSessionName).setText(draft.name);field(R.id.rsSessionDuration).setText(draft.durationMinutes);field(R.id.rsSessionRpe).setText(draft.rpe);field(R.id.rsSessionBodyweight).setText(draft.bodyweight);field(R.id.rsSessionNotes).setText(draft.notes)
        draft.exercises.forEach { addExercise(it) }
        report.visibility=View.GONE
        rendering=false
        refreshLabels();refreshState();exercises.forEach { previous(it) }
    }
    private fun reset() {
        // Overwrite only the selected profile's unfinished draft; never delete history.
        draft=StrengthSessionDraft.fresh();saved=false;corrupt=false;blocked=false
        renderDraft();if(persist(true))status("New workout draft")
    }
    private fun capture() {
        draft=draft.copy(name=field(R.id.rsSessionName).text.toString(),notes=field(R.id.rsSessionNotes).text.toString(),durationMinutes=field(R.id.rsSessionDuration).text.toString(),rpe=field(R.id.rsSessionRpe).text.toString(),bodyweight=field(R.id.rsSessionBodyweight).text.toString(),exercises=exercises.map { e ->
            DraftStrengthExercise(nameOf(e).takeUnless { it==names[0] }.orEmpty(),text(e.card,R.id.rsExerciseVariation),e.sets.map { row ->
                DraftStrengthSet(text(row,R.id.rsActualReps),text(row,R.id.rsAddedLoad),if(ExerciseUnits.timed(nameOf(e))) "" else (spinner(row,R.id.rsSetRir).selectedItemPosition-1).takeIf { it in 0..5 }?.toString().orEmpty(),row.findViewById<MaterialCheckBox>(R.id.rsSetDone).isChecked)
            }, e.target,e.technique)
        })
    }
    private fun persist(durable:Boolean=false):Boolean {
        if(!canWrite()) return false
        return try { store.save(draft,durable).also { if(!it) status("Draft storage failed; retry before leaving.") } } catch(e:Exception){ status("Draft storage unavailable; retry before leaving.");false }
    }
    private fun changed() {
        if(!active()) return
        capture();val written=persist();report.visibility=View.GONE;root.findViewById<View>(R.id.rsWorkoutMessage).visibility=View.GONE
        refreshCompact();refreshSessionHeader()
        if(written) status("Workout draft · ${CompactWorkout.progress(draft.exercises).label}")
    }
    private fun refreshSessionHeader() {
        val editable=active()
        val label=draft.name.trim().ifBlank { "Unnamed session" }+" · "+dateText()
        val toggle=button(R.id.rsSessionDetailsToggle)
        StrengthVisuals(requireContext()).expanded(toggle,label,sessionDetailsExpanded)
        toggle.visibility=if(editable)View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.rsSessionFields).visibility=if(editable&&sessionDetailsExpanded)View.VISIBLE else View.GONE
        button(R.id.rsStrengthTemplates).visibility=if(editable)View.VISIBLE else View.GONE
    }
    private fun refreshState() {
        val editable=active()
        root.findViewById<View>(R.id.rsStrengthEditor).visibility=if(editable || saved) View.VISIBLE else View.GONE
        refreshSessionHeader()
        button(R.id.rsSessionPause).isEnabled=!blocked&&!saved&&!corrupt
        button(R.id.rsSessionPause).text=if(draft.paused) "Resume" else "Pause"
        button(R.id.rsSessionNew).isEnabled=!blocked||corrupt||saved
        if(draft.paused&&!blocked&&!saved&&!corrupt) status("Paused · draft retained on this device")
        root.findViewById<View>(R.id.rsWorkoutFooter).visibility=if(editable)View.VISIBLE else View.GONE
        container.visibility=if(saved)View.GONE else View.VISIBLE
        if(editable) refreshLabels() else refreshCompact()
    }
    private fun refreshCompact() {
        val visuals=StrengthVisuals(requireContext())
        val focus=expandedExercise?.takeIf { active() && it in exercises.indices }
        root.findViewById<View>(R.id.rsWorkoutOverview).visibility=if(focus==null) View.VISIBLE else View.GONE
        root.findViewById<View>(R.id.rsFocusNavigation).visibility=if(focus!=null) View.VISIBLE else View.GONE
        if(focus!=null) root.findViewById<TextView>(R.id.rsFocusTitle).text="Exercise ${focus+1} of ${exercises.size} · ${nameOf(exercises[focus])}"
        button(R.id.rsFocusPrevious).isEnabled=focus!=null&&focus>0
        button(R.id.rsFocusNext).isEnabled=focus!=null&&focus<exercises.lastIndex
        var done=0;var total=0
        exercises.forEachIndexed { index,entry ->
            val count=entry.sets.count { it.findViewById<MaterialCheckBox>(R.id.rsSetDone).isChecked }
            val progress=CompactWorkout.Progress(count,entry.sets.size)
            done+=count;total+=entry.sets.size
            val label=if(entry.selected==0) "Exercise ${index+1} · Select exercise" else nameOf(entry)
            val expanded=index==focus
            entry.card.visibility=if(focus==null||expanded)View.VISIBLE else View.GONE
            val toggle=entry.card.findViewById<MaterialButton>(R.id.rsExerciseExpand)
            visuals.expanded(toggle,label,expanded)
            val variation=text(entry.card,R.id.rsExerciseVariation).trim()
            entry.card.findViewById<TextView>(R.id.rsExerciseCompactStatus).text= listOfNotNull(variation.takeIf { it.isNotBlank() },progress.label).joinToString(" · ")
            entry.card.findViewById<android.widget.ProgressBar>(R.id.rsExerciseProgress).apply{max=progress.total.coerceAtLeast(1);this.progress=progress.marked}
            entry.card.findViewById<View>(R.id.rsExerciseBody).visibility=if(expanded)View.VISIBLE else View.GONE
        }
        root.findViewById<TextView>(R.id.rsCompactProgress).text="${exercises.size} exercise(s) · ${CompactWorkout.Progress(done,total).label}"
        root.findViewById<android.widget.ProgressBar>(R.id.rsCompactProgressBar).apply{max=total.coerceAtLeast(1);progress=done}
        button(R.id.rsAddExercise).isEnabled=active()&&exercises.size<10
    }
    private fun focusExercise(index:Int?) {
        // Collapse other cards without discarding their input views or draft values.
        root.findFocus()?.clearFocus()
        val keyboard=requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        keyboard?.hideSoftInputFromWindow(root.windowToken,0)
        expandedExercise=index?.takeIf { it in exercises.indices }
        if(expandedExercise!=null) report.visibility=View.GONE
        if(expandedExercise!=null) sessionDetailsExpanded=false
        refreshSessionHeader();refreshCompact()
        if(expandedExercise==null) root.findViewById<ScrollView>(R.id.rsTrackScroll).post { if(view===root&&expandedExercise==null) root.findViewById<ScrollView>(R.id.rsTrackScroll).scrollTo(0,0) }
        expandedExercise?.let { i ->
            val header=exercises[i].card.findViewById<MaterialButton>(R.id.rsExerciseExpand)
            header.post { if(view===root&&expandedExercise==i&&header.isAttachedToWindow) header.requestRectangleOnScreen(android.graphics.Rect(0,0,header.width,header.height),false) }
        }
    }
    private fun chooseExercise() {
        if (!active()) return
        capture()
        val available = ExercisePicker.available(draft.exercises)
        val capacity = ExercisePicker.capacity(draft.exercises)
        if (capacity == 0 || available.isEmpty()) { message("No more exercises can be added to this workout."); return }
        exercisePickerDialog?.dismiss()
        val originalId = draft.id
        val picker = ExercisePickerDialog(requireContext(), available, capacity,
            ExerciseFavourites(requireContext(), storage.owner),
            canUse = { view === root && active() && draft.id == originalId },
            onAdd = { selected ->
                capture()
                val next = runCatching {
                    draft.copy(exercises = ExercisePicker.append(draft.exercises, selected) { name ->
                        runCatching { plans.target(name, "") }.getOrNull()
                    })
                }.getOrNull()
                // Persist the complete replacement draft before changing any editor views.
                if (next == null || !runCatching { store.save(next, true) }.getOrDefault(false)) {
                    message("Could not save exercise selection. Retry before leaving.");false
                } else {
                    draft = next;renderDraft()
                    if (selected.size == 1) focusExercise(exercises.lastIndex)
                    status("${selected.size} exercise(s) added · draft saved")
                    true
                }
            })
        val dialog = picker.show();exercisePickerDialog = dialog
        val recentJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val page = storage.historyPage(HistoryFilter("Calisthenics", HistoryFilter.Kind.WORKOUT), HistoryRange(), null)
                if (dialog.isShowing && active() && draft.id == originalId) picker.setRecent(ExercisePicker.recent(page.records))
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                if (dialog.isShowing && active() && draft.id == originalId) picker.setRecent(emptyList(), true)
            }
        }
        dialog.setOnDismissListener { recentJob.cancel();if (exercisePickerDialog === dialog) exercisePickerDialog = null }
    }
    private fun addExercise(data:DraftStrengthExercise) {
        if(exercises.size>=10) return
        val card=layoutInflater.inflate(R.layout.item_rs_exercise,container,false);card.isSaveFromParentEnabled=false
        val entry=ExerciseViews(card,selected=names.indexOf(data.name).coerceAtLeast(0),target=data.target,technique=data.techniqueConsistent);exercises.add(entry);container.addView(card)
        card.findViewById<MaterialButton>(R.id.rsExerciseExpand).setOnClickListener { if(active()) focusExercise(CompactWorkout.toggle(expandedExercise,exercises.indexOf(entry),exercises.size)) }
        val type=spinner(card,R.id.rsExerciseType);adapt(type,names);type.setSelection(entry.selected)
        val variation=card.findViewById<TextInputEditText>(R.id.rsExerciseVariation);variation.setText(data.variation)
        watch(variation){ if(active()) { entry.target=runCatching{plans.target(nameOf(entry),variation.text.toString().trim())}.getOrNull();entry.technique=null;refreshLabels();changed();previous(entry) } }
        listen(type){ position -> if(active() && position in names.indices && position!=entry.selected) {
            val prior=entry.selected
            val populated=entry.sets.any { text(it,R.id.rsActualReps).isNotBlank()||text(it,R.id.rsAddedLoad).isNotBlank()||spinner(it,R.id.rsSetRir).selectedItemPosition>0||it.findViewById<MaterialCheckBox>(R.id.rsSetDone).isChecked }
            fun applyType() { if(!active()) return;rendering=true;entry.selected=position;entry.previous=null;entry.target=null;entry.technique=null;variation.setText("");entry.sets.forEach { row -> row.findViewById<TextInputEditText>(R.id.rsActualReps).setText("");row.findViewById<TextInputEditText>(R.id.rsAddedLoad).setText("");spinner(row,R.id.rsSetRir).setSelection(0);row.findViewById<MaterialCheckBox>(R.id.rsSetDone).isChecked=false };type.setSelection(position);rendering=false;entry.target=runCatching{plans.target(nameOf(entry),"")}.getOrNull();while(entry.sets.size<(entry.target?.sets?:1))addSet(entry,DraftStrengthSet());refreshLabels();changed();previous(entry) }
            if(populated) { type.setSelection(prior);MaterialAlertDialogBuilder(requireContext()).setTitle("Change exercise?").setMessage("The entered sets for this exercise will be cleared.").setNegativeButton("Cancel",null).setPositiveButton("Change") { _,_->applyType() }.show() } else applyType()
        } }
        card.findViewById<MaterialButton>(R.id.rsExerciseSettings).setOnClickListener { if(active()) { entry.settingsExpanded=!entry.settingsExpanded;refreshLabels() } }
        card.findViewById<MaterialButton>(R.id.rsStrengthTarget).setOnClickListener { if(active()) editTarget(entry) }
        card.findViewById<MaterialButton>(R.id.rsStrengthRest).setOnClickListener { if(active()) { val seconds=entry.target?.restSeconds; if(seconds!=null && restTimer?.useDuration(seconds)==true) message("Rest timer set to ${RestMinutes.format(seconds)} min. Press Start when ready.") else message("Reset the active rest timer first.") } }
        card.findViewById<MaterialButton>(R.id.rsAddSet).setOnClickListener { if(active()) { addSet(entry,QuickSetLogger.newSet(entry.sets.lastOrNull()?.let { rowData(entry,it) }));refreshLabels();changed() } }
        card.findViewById<MaterialButton>(R.id.rsRemoveExercise).setOnClickListener { if(active()&&exercises.size>1) MaterialAlertDialogBuilder(requireContext()).setTitle("Remove this exercise?").setNegativeButton("Cancel",null).setPositiveButton("Remove") { _,_-> if(active()&&exercises.size>1) { val index=exercises.indexOf(entry);if(index>=0){ entry.previousJob?.cancel();exercises.removeAt(index);container.removeView(card);expandedExercise=CompactWorkout.afterRemoval(expandedExercise,index,exercises.size);refreshLabels();changed() } } }.show() }
        data.sets.forEach { addSet(entry,it) };refreshLabels();if(!rendering) previous(entry)
    }
    private fun rowData(entry:ExerciseViews,row:View):DraftStrengthSet=DraftStrengthSet(
        text(row,R.id.rsActualReps),text(row,R.id.rsAddedLoad),
        if(ExerciseUnits.timed(nameOf(entry))) "" else (spinner(row,R.id.rsSetRir).selectedItemPosition-1).takeIf { it in 0..5 }?.toString().orEmpty(),
        row.findViewById<MaterialCheckBox>(R.id.rsSetDone).isChecked)
    private fun addSet(entry:ExerciseViews,data:DraftStrengthSet) {
        if(entry.sets.size>=10)return
        val list=entry.card.findViewById<LinearLayout>(R.id.rsSetContainer);val row=layoutInflater.inflate(R.layout.item_rs_set,list,false);entry.sets.add(row);list.addView(row)
        val quantity=row.findViewById<TextInputEditText>(R.id.rsActualReps);quantity.setText(data.quantity)
        val load=row.findViewById<TextInputEditText>(R.id.rsAddedLoad);load.setText(data.load)
        val rir=spinner(row,R.id.rsSetRir);adapt(rir,rirLabels);rir.setSelection((data.rir.toIntOrNull()?.takeIf { it in 0..5 } ?: -1)+1)
        val done=row.findViewById<MaterialCheckBox>(R.id.rsSetDone);done.isChecked=data.done
        watch(quantity){changed()};watch(load){changed()};listen(rir){changed()}
        done.setOnCheckedChangeListener { _,checked ->
            if(active()&&entry in exercises&&row in entry.sets) {
                if(checked&&!QuickSetLogger.valid(nameOf(entry),rowData(entry,row))) {
                    rendering=true;done.isChecked=false;rendering=false;changed();message("Enter valid repetitions or seconds, added kg and RIR before marking this set done.")
                } else {
                    changed()
                    if(checked&&root.findViewById<android.widget.CheckBox>(R.id.rsAutoRest).isChecked) restTimer?.startAfterSet(entry.target?.restSeconds)
                }
            }
        }
        fun step(direction:Int) { if(active()) QuickSetLogger.step(nameOf(entry),quantity.text?.toString().orEmpty(),direction)?.let { quantity.setText(it) } }
        row.findViewById<MaterialButton>(R.id.rsSetMinus).setOnClickListener { step(-1) }
        row.findViewById<MaterialButton>(R.id.rsSetPlus).setOnClickListener { step(1) }
        row.findViewById<MaterialButton>(R.id.rsCopySet).setOnClickListener {
            if(!active()) return@setOnClickListener
            val index=entry.sets.indexOf(row);val prior=entry.sets.getOrNull(index-1)?:return@setOnClickListener
            val old=rowData(entry,row);val copied=QuickSetLogger.copy(nameOf(entry),rowData(entry,prior),old)
            if(copied==null){message("Complete a valid set above first. Copied sets must be unchecked.");return@setOnClickListener}
            fun applyCopy(){if(!active()||entry !in exercises||row !in entry.sets||prior !in entry.sets||rowData(entry,row)!=old)return
                val latest=QuickSetLogger.copy(nameOf(entry),rowData(entry,prior),old)?:return
                rendering=true;quantity.setText(latest.quantity);load.setText(latest.load);rir.setSelection((latest.rir.toIntOrNull()?:-1)+1);rendering=false;changed()
            }
            if((old.quantity.isNotBlank()&&old.quantity!=copied.quantity)||(old.load.isNotBlank()&&old.load!=copied.load)||(old.rir.isNotBlank()&&old.rir!=copied.rir)) MaterialAlertDialogBuilder(requireContext()).setTitle("Copy set above?").setMessage("Replace this unchecked set's entered values? It will remain unchecked.").setNegativeButton("Cancel",null).setPositiveButton("Copy"){_,_->applyCopy()}.show() else applyCopy()
        }
        row.findViewById<MaterialButton>(R.id.rsTimeSet).setOnClickListener { if(active()&&ExerciseUnits.timed(nameOf(entry))) { holdDialog?.dismiss();holdDialog=HoldStopwatchDialog(requireContext()){ seconds->if(active()) quantity.setText(seconds.toString()) };holdDialog?.show() } }
        row.findViewById<MaterialButton>(R.id.rsRemoveSet).setOnClickListener { if(active()&&entry.sets.size>1) MaterialAlertDialogBuilder(requireContext()).setTitle("Remove this set?").setNegativeButton("Cancel",null).setPositiveButton("Remove") { _,_-> if(active()&&entry.sets.size>1) { entry.sets.remove(row);list.removeView(row);refreshLabels();changed() } }.show() }
    }
    private fun previous(entry:ExerciseViews) {
        entry.previousJob?.cancel();entry.previous=null;refreshLabels()
        val name=nameOf(entry);val label=entry.card.findViewById<TextView>(R.id.rsPreviousSets)
        if(name==names[0]) { label.text="Select an exercise to see previous sets.";return }
        val variation=text(entry.card,R.id.rsExerciseVariation).trim().ifBlank { null }
        val time=draft.timestamp
        label.text="Loading previous sets…"
        entry.previousJob=viewLifecycleOwner.lifecycleScope.launch {
            try {
                var cursor:HistoryCursor?=null;var found:ExerciseInput?=null
                val probe=ExerciseInput(name,null,null,listOf(1),variation=variation)
                do {
                    val page=storage.historyPage(HistoryFilter(name,HistoryFilter.Kind.EXERCISE,name),HistoryRange(0,time),cursor)
                    found=page.records.asSequence().filter { it.id!=draft.id }.mapNotNull { it.workout?.exercises?.firstOrNull { x->StrengthProgression.sameVariation(x.input,probe) }?.input }.firstOrNull()
                    cursor=page.next
                } while(found==null&&cursor!=null)
                if(entry in exercises&&ActiveProfile.key()==storage.owner&&name==nameOf(entry)&&time==draft.timestamp&&variation==text(entry.card,R.id.rsExerciseVariation).trim().ifBlank { null }) {
                    entry.previous=found;label.text=if(found==null) "No earlier matching exercise variation." else "Previous session · same exercise variation";refreshLabels()
                }
            } catch(e:CancellationException){throw e}catch(e:Exception){if(entry in exercises) label.text="Previous sets unavailable."}
        }
    }
    private fun refreshLabels() {
        exercises.forEachIndexed { i,e ->
            val timed=ExerciseUnits.timed(nameOf(e));val perLeg=ExerciseCatalog.perLeg(nameOf(e));val unit=if(timed) "sec" else if(perLeg) "reps/leg" else "reps"
            val settings=e.card.findViewById<MaterialButton>(R.id.rsExerciseSettings)
            // Unselected legacy placeholder must expose its type selector.
            val showSettings=e.selected==0||e.settingsExpanded
            StrengthVisuals(requireContext()).expanded(settings,"Exercise settings",showSettings)
            e.card.findViewById<View>(R.id.rsExerciseSettingsPanel).visibility=if(showSettings)View.VISIBLE else View.GONE
            e.card.findViewById<MaterialButton>(R.id.rsStrengthTarget).text=e.target?.let{StrengthPlanRules.description(it,nameOf(e))}?:"Set exercise target"
            e.card.findViewById<MaterialButton>(R.id.rsStrengthRest).visibility=if(e.target?.restSeconds!=null) View.VISIBLE else View.GONE
            e.card.findViewById<TextView>(R.id.rsExerciseTitle).text="Exercise ${i+1}"
            e.card.findViewById<MaterialButton>(R.id.rsRemoveExercise).isEnabled=exercises.size>1
            e.card.findViewById<MaterialButton>(R.id.rsAddSet).isEnabled=e.sets.size<10
            e.sets.forEachIndexed { j,row ->
                row.findViewById<TextInputLayout>(R.id.rsActualRepsLayout).hint="${j+1} · $unit"
                row.findViewById<MaterialButton>(R.id.rsSetMinus).contentDescription="Set ${j+1}: decrease $unit by ${if(timed)5 else 1}"
                row.findViewById<MaterialButton>(R.id.rsSetPlus).contentDescription="Set ${j+1}: increase $unit by ${if(timed)5 else 1}"
                row.findViewById<MaterialCheckBox>(R.id.rsSetDone).contentDescription="Set ${j+1} done"
                row.findViewById<MaterialButton>(R.id.rsCopySet).visibility=if(j>0)View.VISIBLE else View.GONE
                row.findViewById<MaterialButton>(R.id.rsTimeSet).visibility=if(timed) View.VISIBLE else View.GONE
                spinner(row,R.id.rsSetRir).visibility=if(timed) View.GONE else View.VISIBLE
                row.findViewById<MaterialButton>(R.id.rsRemoveSet).isEnabled=e.sets.size>1
                val before=e.previous
                row.findViewById<TextView>(R.id.rsPreviousSet).text=before?.actualReps?.getOrNull(j)?.let { q ->
                    val weight=before?.loadsCentiKg.orEmpty().getOrNull(j)?.let { "${AddedLoad.text(it)} kg added" } ?: "load not logged"
                    val rir=before?.rirBySet.orEmpty().getOrNull(j)?.let { " · ${if(it==5) "5+" else it.toString()} RIR" }.orEmpty()
                    "Previous set ${j+1}: $q $unit · $weight$rir"
                } ?: "Previous set ${j+1}: —"
            }
        }
        refreshCompact()
    }
    private fun editTarget(entry:ExerciseViews) {
        val name=nameOf(entry); if(name !in ExerciseCatalog.names){message("Select an exercise first.");return}
        val variation=text(entry.card,R.id.rsExerciseVariation).trim()
        val existing=entry.target?:try{plans.target(name,variation)}catch(e:Exception){message("Could not read saved target.");return}
        val timed=ExerciseUnits.timed(name)
        val layout=LinearLayout(requireContext()).apply{orientation=LinearLayout.VERTICAL;setPadding(24,8,24,8)}
        fun number(label:String,value:Int?):android.widget.EditText = android.widget.EditText(requireContext()).apply{hint=label;inputType=android.text.InputType.TYPE_CLASS_NUMBER;setText(value?.toString().orEmpty());layout.addView(TextView(requireContext()).apply{text=label});layout.addView(this)}
        val sets=number("Target sets (1–10)",existing?.sets?:entry.sets.size)
        val min=number(if(timed) "Minimum hold seconds" else "Minimum repetitions",existing?.minQuantity)
        val max=number(if(timed) "Maximum hold seconds" else "Maximum repetitions",existing?.maxQuantity)
        val low=if(timed)null else number("Minimum RIR (optional)",existing?.minRir)
        val high=if(timed)null else number("Maximum RIR (optional; 5 = 5+)",existing?.maxRir)
        val rest=number("Rest minutes (optional, e.g. 1.5)",null).apply { inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL; setText(existing?.restSeconds?.let(RestMinutes::format).orEmpty()) }
        val technique=android.widget.CheckBox(requireContext()).apply{text="Confirm consistent technique for this exercise in this session";isChecked=entry.technique==true;layout.addView(this)}
        val remember=android.widget.CheckBox(requireContext()).apply{text="Save as personal target for this variation";layout.addView(this)}
        val scroll=ScrollView(requireContext()).apply{addView(layout)}
        val dialog=MaterialAlertDialogBuilder(requireContext()).setTitle("$name target").setView(scroll).setNegativeButton("Cancel",null).setNeutralButton("Clear target",null).setPositiveButton("Apply",null).create()
        dialog.setOnShowListener {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                if(!active()||entry !in exercises){dialog.dismiss();return@setOnClickListener}
                try {
                    val t=StrengthPlanRules.target(name,sets.text.toString(),min.text.toString(),max.text.toString(),low?.text?.toString().orEmpty(),high?.text?.toString().orEmpty(),RestMinutes.optionalSeconds(rest.text.toString()))
                    if(remember.isChecked&&!plans.saveTarget(name,variation,t))error("Could not save personal target.")
                    entry.target=t;entry.technique=if(technique.isChecked)true else null
                    // Never remove already entered sets just to match a target.
                    while(entry.sets.size<t.sets)addSet(entry,DraftStrengthSet())
                    refreshLabels();changed();dialog.dismiss()
                }catch(e:Exception){max.error=e.message?:"Check target values."}
            }
            dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                if(!active()||entry !in exercises){dialog.dismiss();return@setOnClickListener}
                try{if(remember.isChecked&&!plans.saveTarget(name,variation,null))error("Could not remove saved target.");entry.target=null;entry.technique=null;refreshLabels();changed();dialog.dismiss()}catch(e:Exception){max.error="Could not clear target."}
            }
        };dialog.show()
    }
    private fun templates() {
        if(!active())return
        capture()
        templateLibrary?.dismiss()
        val originalId=draft.id
        templateLibrary=TemplateLibraryDialog(requireContext(),plans,ExerciseFavourites(requireContext(),storage.owner),
            canUse={view===root && active() && draft.id==originalId},
            currentPlan={capture();runCatching{StrengthTemplate.fromDraft(draft.name.ifBlank{"My workout"},draft)}.getOrNull()},
            start={t->try{val next=t.start();if(!store.save(next,true))false else {draft=next;renderDraft();status("Template loaded · blank working sets");true}}catch(_:Exception){false}},
            sync=if(storage.owner.startsWith("uid:")) ({ keepBoth: Boolean, done: (String)->Unit ->
                val owner=storage.owner
                viewLifecycleOwner.lifecycleScope.launch {
                    val message=try {
                        val r=kotlinx.coroutines.withTimeout(120_000L){TemplateCloudSync(requireContext()).sync(owner,keepBoth)}
                        if(r.pending)plans.requestSync()
                        templateSyncStatus(r)
                    } catch(_:kotlinx.coroutines.TimeoutCancellationException){"Template sync timed out. Local plans retained."}
                    catch(e:CancellationException){throw e}
                    catch(_:Exception){"Template sync incomplete. Check internet and Phase 6 Firestore rules. Local plans retained."}
                    if(ActiveProfile.key()==owner){plans.setCloudStatus(message);done(message)}
                }
            }) else null)
        plans.requestSync()
        val library=templateLibrary ?: return
        library.show()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val page=storage.historyPage(HistoryFilter("Calisthenics",HistoryFilter.Kind.WORKOUT),HistoryRange(),null)
                if(templateLibrary===library && active() && draft.id==originalId)library.setRecent(ExercisePicker.recent(page.records))
            } catch(e:CancellationException){throw e} catch(_:Exception){if(templateLibrary===library && active())library.setRecent(emptyList(),true)}
        }
    }
    private fun analyze() {
        capture();val record=try { draft.record() }catch(e:IllegalArgumentException){if(draft.name.isBlank()){sessionDetailsExpanded=true;refreshSessionHeader();button(R.id.rsSessionDetailsToggle).requestRectangleOnScreen(android.graphics.Rect(0,0,button(R.id.rsSessionDetailsToggle).width,button(R.id.rsSessionDetailsToggle).height),false)};message(e.message?:"Check completed sets.");return}
        if(!persist(true)){message("Could not save the local draft. Try again.");return}
        if(draft.incompleteSets>0) MaterialAlertDialogBuilder(requireContext()).setTitle("Review completed sets?").setMessage("${draft.incompleteSets} unchecked set(s) will not be saved to history. You can go back to finish them.").setNegativeButton("Go back",null).setPositiveButton("Review completed") { _,_->if(active()&&runCatching { draft.record()==record }.getOrDefault(false)) showReport(record) }.show() else showReport(record)
    }
    private fun showReport(record:ActivityRecord) {
        val result=requireNotNull(record.workout);report.findViewById<TextView>(R.id.rsSummary).text="${record.title}\n${result.totalsText()}"
        report.findViewById<TextView>(R.id.rsBreakdown).text=result.breakdownText()+"\n\nProgression suggestions\n"+result.exercises.joinToString("\n\n"){ "${it.input.name}: ${StrengthPlanRules.advice(it.input)}" }
        val comparison=report.findViewById<TextView>(R.id.rsWorkoutComparison);comparison.text="Loading previous history…"
        val feedback=report.findViewById<TextView>(R.id.rsWorkoutSaveFeedback);feedback.text="Save to ${ActiveProfile.label(storage.owner)} history."
        val save=button(R.id.rsWorkoutSave);save.text="Save session";save.isEnabled=true
        val share=button(R.id.rsWorkoutShare);share.setOnClickListener { if(active()) ShareManager.send(requireContext(),ShareText.activity(record)) }
        viewLifecycleOwner.lifecycleScope.launch { try { val prior=storage.previousFor(record);if(active()&&report.visibility==View.VISIBLE&&runCatching { draft.record()==record }.getOrDefault(false)) comparison.text=ActivityComparison.describe(record,prior) }catch(e:CancellationException){throw e}catch(e:Exception){comparison.text="Previous history unavailable."} }
        save.setOnClickListener { if(active()&&runCatching { draft.record()==record }.getOrDefault(false)) {
            if(!persist(true)) {feedback.text="Could not persist the draft. Retry.";return@setOnClickListener}
            blocked=true;save.isEnabled=false;feedback.text="Saving session…";status("Saving session…");refreshState()
            viewLifecycleOwner.lifecycleScope.launch {
                val ok=try { storage.saveWorkoutSession(record) }catch(e:CancellationException){throw e}catch(e:Exception){false}
                if(ActiveProfile.key()!=storage.owner)return@launch
                blocked=false
                if(ok){saved=true;runCatching { store.clearIf(record.id) };status("Session saved to history");feedback.text="Saved on this device. Open History to view your session.";save.text="Saved to history";save.isEnabled=false;refreshState();report.visibility=View.VISIBLE}
                else {status("Save not confirmed · draft retained");refreshState();report.visibility=View.VISIBLE;save.isEnabled=true;feedback.text="Could not confirm save. Retry or reopen Track; the same session ID is retained."}
            }
        } }
        expandedExercise=null;sessionDetailsExpanded=false;refreshSessionHeader();refreshCompact()
        report.visibility=View.VISIBLE
        val keyboard=requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        keyboard?.hideSoftInputFromWindow(report.windowToken,0)
        root.findViewById<ScrollView>(R.id.rsTrackScroll).post { report.requestRectangleOnScreen(android.graphics.Rect(0,0,report.width,report.height),false) }
    }
    override fun onSaveInstanceState(outState:Bundle){super.onSaveInstanceState(outState);restTimer?.let {outState.putBundle("rs_rest_timer",it.save())};if(::storage.isInitialized)outState.putString("rs_owner",storage.owner)}
    override fun onResume(){super.onResume();restTimer?.resume()}
    override fun onPause(){templateLibrary?.dismiss();templateLibrary=null;exercisePickerDialog?.dismiss();exercisePickerDialog=null;if(::draft.isInitialized&&canWrite()){capture();persist(true)};restTimer?.suspendUpdates();holdDialog?.dismiss();holdDialog=null;super.onPause()}
    override fun onDestroyView(){templateLibrary?.dismiss();templateLibrary=null;exercisePickerDialog?.dismiss();exercisePickerDialog=null;restTimer?.suspendUpdates();restTimer=null;holdDialog?.dismiss();holdDialog=null;exercises.forEach{it.previousJob?.cancel()};exercises.clear();super.onDestroyView()}
}

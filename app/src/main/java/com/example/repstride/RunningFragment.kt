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
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

class RunningFragment : Fragment(R.layout.fragment_running) {
    private val types = listOf("Select run type", "Easy run", "Long run", "Interval run", "Tempo run", "Recovery run", "Other run", "Brisk Walking", "MAF run", "Hard run")
    private val fields = mutableMapOf<String,String>()
    private var detailed = false
    private var notesOpen = false
    private var date = ""
    private var lastInput: RunInput? = null
    private var lastRecord: ActivityRecord? = null
    private lateinit var form: RunningEntryForm
    private lateinit var owner: String
    private var renderedType = ""
    private var originalEdit: ActivityRecord? = null
    private var sourceDuplicate = false

    private fun today(): String = HistoryDay.at(System.currentTimeMillis()).let { iso(it.year,it.month,it.day) }
    private fun iso(y: Int,m: Int,d: Int) = String.format(Locale.US,"%04d-%02d-%02d",y,m,d)
    private fun raw(root: View, id: Int) = root.findViewById<TextInputEditText>(id).text.toString().trim()
    private fun selected(root: View) = types.getOrElse(root.findViewById<Spinner>(R.id.rsRunType).selectedItemPosition) { types.first() }
    private fun format(value: Double) = String.format(Locale.US,"%.2f",value)
    private fun spin(spinner: Spinner, list: List<String>) { spinner.adapter = ArrayAdapter(requireContext(),R.layout.rs_spinner_selected,list).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) } }
    private fun listener(action: () -> Unit) = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = action()
        override fun onNothingSelected(p: AdapterView<*>?) = action()
    }
    override fun onViewCreated(root: View, state: Bundle?) {
        super.onViewCreated(root,state)
        root.findViewById<MaterialButton>(R.id.rsRunningAnalytics).setOnClickListener { RunningProgressDialog.open(parentFragmentManager) }
        owner=ActiveProfile.key()
        val source = arguments?.takeIf { it.getString("rs_run_owner") == owner }?.getString("rs_run_source")?.let {
            runCatching { ActivityRecordCodec.decode(org.json.JSONObject(it)) }.getOrNull()?.takeIf { it.isRun }
        }
        sourceDuplicate = arguments?.getBoolean("rs_run_duplicate") == true
        originalEdit = source?.takeUnless { sourceDuplicate }
        if (state == null && source != null) {
            fields.clear(); fields.putAll(RunHistoryForm.fields(source,sourceDuplicate))
            detailed = !sourceDuplicate && (source.run?.input?.details?.intervals?.isNotEmpty()==true || source.run?.input?.details?.tempo!=null)
            notesOpen = !sourceDuplicate && !source.run?.input?.details?.notes.isNullOrBlank()
            date = if(sourceDuplicate) today() else RunHistoryForm.date(source)
        }
        detailed=state?.getBoolean("detailed") ?: detailed
        notesOpen=state?.getBoolean("notesOpen") ?: notesOpen
        date=state?.getString("activityDate") ?: date.ifBlank { today() }
        state?.getBundle("runFields")?.let { b -> fields.clear(); b.keySet().forEach { fields[it]=b.getString(it).orEmpty() } }
        // Saved review identity is retained across rotation to make an unchanged repeat save idempotent.
        state?.getString("reviewRecord")?.let { raw -> runCatching { ActivityRecordCodec.decode(org.json.JSONObject(raw)) }.getOrNull()?.let { lastRecord=it; lastInput=it.run?.input } }
        val type=root.findViewById<Spinner>(R.id.rsRunType)
        val rpe=root.findViewById<Spinner>(R.id.rsRpeSelect)
        spin(type,types); spin(rpe,listOf("Not recorded")+(1..10).map { "$it — ${RunningAnalytics.rpeLabel(it)}" })
        if (state == null && source != null) {
            val input = requireNotNull(source.run).input
            type.setSelection(types.indexOf(input.type).coerceAtLeast(0))
            if (!sourceDuplicate) {
                fun fill(id: Int, value: String) { root.findViewById<TextInputEditText>(id).setText(value) }
                fill(R.id.rsRunDistance,format(input.distanceCentiKm/100.0)); fill(R.id.rsRunHours,(input.minutes/60).toString())
                fill(R.id.rsRunMinutes,(input.minutes%60).toString()); fill(R.id.rsRunSeconds,input.seconds.toString())
                fill(R.id.rsAvgHr,input.avgHr?.toString().orEmpty()); fill(R.id.rsMaxHr,input.maxHr?.toString().orEmpty()); fill(R.id.rsRunNotes,input.details?.notes.orEmpty())
                rpe.setSelection(input.rpe ?: 0)
            }
        }
        root.findViewById<TextView>(R.id.rsRunHeader).text = if(originalEdit != null) "Edit run" else "Log run"
        if (originalEdit != null) root.findViewById<MaterialButton>(R.id.rsRunNew).text = "Cancel editing"
        form=RunningEntryForm(root.findViewById<LinearLayout>(R.id.rsRunExtraHost),fields,{ invalidate(root); live(root) },
            { choosePreset(root) }, { savePreset(root) }, { deletePreset(root) }, { previous(root) })
        renderedType=""
        fun render() { renderedType=selected(root); form.render(renderedType,detailed); invalidate(root); live(root) }
        type.onItemSelectedListener=listener { root.findViewById<View>(R.id.rsRunTypeError).visibility=View.GONE; if (renderedType != selected(root)) render() }
        rpe.onItemSelectedListener=listener { invalidate(root); live(root) }
        root.findViewById<MaterialButton>(R.id.rsRunMode).apply {
            fun title() { text=if(detailed) "Detailed Log · switch to Quick Log" else "Quick Log · switch to Detailed Log" }
            title(); setOnClickListener { detailed=!detailed; title(); render() }
        }
        root.findViewById<MaterialButton>(R.id.rsRunDate).apply {
            text=date; setOnClickListener {
                val d=RunActivityDates.parse(date)
                DatePickerDialog(requireContext(), { _,y,m,day -> date=iso(y,m+1,day); text=date; invalidate(root); live(root) },d.year,d.month-1,d.day).apply {
                    datePicker.maxDate=System.currentTimeMillis(); show()
                }
            }
        }
        root.findViewById<MaterialButton>(R.id.rsRunNotesToggle).apply {
            fun showNotes() { text=if(notesOpen) "Notes (optional) ▴" else "Notes (optional) ▾"; root.findViewById<View>(R.id.rsRunNotesLayout).visibility=if(notesOpen) View.VISIBLE else View.GONE }
            showNotes(); setOnClickListener { notesOpen=!notesOpen; showNotes() }
        }
        listOf(R.id.rsRunDistance,R.id.rsRunHours,R.id.rsRunMinutes,R.id.rsRunSeconds,R.id.rsAvgHr,R.id.rsMaxHr,R.id.rsRunNotes).forEach { id ->
            root.findViewById<TextInputEditText>(id).addTextChangedListener(object: TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int)=Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { invalidate(root); live(root) }
                override fun afterTextChanged(s: Editable?)=Unit
            })
        }
        root.findViewById<MaterialButton>(R.id.rsAnalyzeRun).setOnClickListener { analyze(root) }
        root.findViewById<MaterialButton>(R.id.rsRunNew).setOnClickListener {
            originalEdit?.let { original ->
                MaterialAlertDialogBuilder(requireContext()).setTitle("Discard unsaved edits?").setMessage("The original saved session will remain unchanged.").setNegativeButton("Keep editing",null).setPositiveButton("Discard") { _,_ -> (activity as? MainActivity)?.openActivityHistory(original.id,owner) }.show()
                return@setOnClickListener
            }
            MaterialAlertDialogBuilder(requireContext()).setTitle("Start a new log?").setMessage("This clears the current form, not any saved history.")
                .setNegativeButton("Cancel",null).setPositiveButton("New log") { _,_ ->
                    lastInput=null; lastRecord=null; fields.clear(); date=today(); root.findViewById<MaterialButton>(R.id.rsRunDate).text=date
                    listOf(R.id.rsRunDistance,R.id.rsAvgHr,R.id.rsMaxHr,R.id.rsRunNotes).forEach { root.findViewById<TextInputEditText>(it).setText("") }
                    listOf(R.id.rsRunHours,R.id.rsRunMinutes,R.id.rsRunSeconds).forEach { root.findViewById<TextInputEditText>(it).setText("0") }
                    type.setSelection(0); rpe.setSelection(0); render(); (root as ScrollView).smoothScrollTo(0,0)
                }.show()
        }
        render()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("detailed",detailed); outState.putBoolean("notesOpen",notesOpen); outState.putString("activityDate",date)
        outState.putBundle("runFields", Bundle().apply { fields.forEach { (k,v) -> putString(k,v) } })
        lastRecord?.let { outState.putString("reviewRecord",ActivityRecordCodec.encode(it).toString()) }
    }
    private fun invalidate(root: View) {
        root.findViewById<View>(R.id.rsRunReport).visibility=View.GONE
        root.findViewById<View>(R.id.rsRunMessage).visibility=View.GONE
        root.findViewById<View>(R.id.rsRunSave).tag=null
    }
    private fun error(root: View, message: String) { val v=root.findViewById<TextView>(R.id.rsRunMessage).apply { text=message; visibility=View.VISIBLE }; val scroll=root as ScrollView; scroll.post { if (isAdded && view === root) scroll.smoothScrollTo(0,v.top) } }
    private fun effort(root: View): Int? = root.findViewById<Spinner>(R.id.rsRpeSelect).selectedItemPosition.takeIf { it in 1..10 }
    private fun live(root: View) {
        val line = root.findViewById<TextView>(R.id.rsRunLive)
        val d=RunningCalculator.parseDistance(raw(root,R.id.rsRunDistance))
        val t=runCatching { RunningEntryInput.duration(raw(root,R.id.rsRunHours),raw(root,R.id.rsRunMinutes),raw(root,R.id.rsRunSeconds)) }.getOrNull()
        line.text=if(d==null || t==null) "Enter valid distance and duration to see pace and load." else {
            val sec=t.first*60+t.second
            val load=RunningAnalytics.trainingLoad(sec,effort(root))
            "Pace ${RunningCalculator.paceText(sec/(d/100.0))}/km • ${format(d/100.0*3600/sec)} km/h" + (load?.let { "\nSession load: ${format(it)} AU" } ?: "")
        }
    }
    private fun analyze(root: View) {
        invalidate(root)
        try {
            ActiveProfile.requireCurrent(owner)
            val type=selected(root)
            require(type in RunningCalculator.supportedRunTypes) { "Select a run type." }
            if (renderedType!=type) { form.render(type,detailed); renderedType=type }
            val distance=RunningCalculator.parseDistance(raw(root,R.id.rsRunDistance)) ?: throw IllegalArgumentException("Enter distance from 0.10 to 100 km (up to two decimals).")
            val (minutes,seconds)=RunningEntryInput.duration(raw(root,R.id.rsRunHours),raw(root,R.id.rsRunMinutes),raw(root,R.id.rsRunSeconds))
            val original = originalEdit
            // Legacy interval logs may have no configuration. Editing their general fields must remain possible.
            val legacyInterval = original?.run?.input?.type=="Interval run" && original?.run?.input?.details?.interval==null && type=="Interval run" && listOf("work","recovery","planned","completed").all { fields[it].isNullOrBlank() }
            val details=if(legacyInterval) RunningDetails(date,raw(root,R.id.rsRunNotes).ifBlank { null }) else form.details(date,raw(root,R.id.rsRunNotes))
            val result=RunningCalculator.analyze(RunInput(type,distance,minutes,seconds,original?.run?.input?.targetCentiKm,
                RunningEntryInput.whole(raw(root,R.id.rsAvgHr),"Average HR",30..250),
                RunningEntryInput.whole(raw(root,R.id.rsMaxHr),"Maximum HR",30..250),effort(root),details))
            RunningEntryInput.validateSession(result)
            val timestamp=if(original==null) RunActivityDates.timestamp(date) else RunHistoryForm.editTimestamp(original,date)
            val record=if(original!=null) original.copy(timestamp=timestamp,run=result) else if(lastInput==result.input && lastRecord!=null) lastRecord!! else ActivityRecord(timestamp=timestamp,run=result)
            // Validate the existing cloud payload limit before the save button becomes available.
            ActivityRecordCodec.encode(record)
            lastInput=result.input; lastRecord=record
            showReport(root,record)
        } catch(e: Exception) { error(root,e.message ?: "Check your running inputs.") }
    }
    private fun showReport(root: View, record: ActivityRecord) {
        val result=requireNotNull(record.run); val report=root.findViewById<View>(R.id.rsRunReport)
        report.findViewById<TextView>(R.id.rsRunPace).text="${RunningCalculator.paceText(result.paceSeconds)} /km"
        report.findViewById<TextView>(R.id.rsRunSpeed).text="${format(result.speedKmh)} km/h"
        report.findViewById<TextView>(R.id.rsRunSummary).text=RunningEntryReport.describe(result)
        val original = originalEdit
        if(original==null) ReportSaver.bind(requireContext(),viewLifecycleOwner,record,report.findViewById(R.id.rsRunComparison),report.findViewById(R.id.rsRunSaveFeedback),report.findViewById(R.id.rsRunSave),report.findViewById(R.id.rsRunShare))
        else bindEdit(root,record,original)
        report.visibility=View.VISIBLE
        val keyboard=requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        keyboard?.hideSoftInputFromWindow(root.windowToken,0)
        val scroll=root as ScrollView; scroll.post { if (view===root) scroll.smoothScrollTo(0,report.top) }
    }
    private fun bindEdit(root: View, record: ActivityRecord, original: ActivityRecord) {
        val button=root.findViewById<MaterialButton>(R.id.rsRunSave)
        val feedback=root.findViewById<TextView>(R.id.rsRunSaveFeedback)
        val comparison=root.findViewById<TextView>(R.id.rsRunComparison)
        val storage=StorageManager(requireContext(),owner)
        val token=Any(); button.tag=token; button.text="Save changes"; button.isEnabled=true
        feedback.text="Updates the existing session, not a new activity. Sync when online."
        comparison.text="Loading previous history…"
        fun current()=view===root && ActiveProfile.key()==owner && button.tag===token
        viewLifecycleOwner.lifecycleScope.launch {
            val value=try { ActivityComparison.describe(record,storage.previousFor(record)) } catch(e:CancellationException) { throw e } catch(_:Exception) { "Previous history unavailable." }
            if(current()) comparison.text=value
        }
        root.findViewById<MaterialButton>(R.id.rsRunShare).setOnClickListener { if(current()) ShareManager.send(requireContext(),ShareText.activity(record)) }
        button.setOnClickListener {
            if(!current()) return@setOnClickListener
            MaterialAlertDialogBuilder(requireContext()).setTitle("Save session changes?")
                .setMessage("This replaces the saved performance for this session. Changing the running type or reducing completed rounds can remove the associated interval or tempo details.")
                .setNegativeButton("Cancel",null).setPositiveButton("Save changes") { _,_ ->
                    if(!current()) return@setPositiveButton
                    button.isEnabled=false; feedback.text="Saving changes…"
                    viewLifecycleOwner.lifecycleScope.launch {
                        try {
                            val saved=storage.editRun(original,requireNotNull(record.run))
                            if(view===root && ActiveProfile.key()==owner) (activity as? MainActivity)?.openActivityHistory(saved.id,owner)
                        } catch(e:CancellationException) { throw e } catch(e:Exception) {
                            if(current()) { button.isEnabled=true; feedback.text=e.message ?: "Could not edit. Existing data retained." }
                        }
                    }
                }.show()
        }
    }
    private fun store()=IntervalPresetStore(requireContext(),owner)
    private fun confirmTemplate(root: View, action: () -> Unit) {
        // A template only changes interval configuration. Confirm before discarding actual rounds.
        if (form.hasRoundData() || fields["completed"].orEmpty().isNotBlank()) MaterialAlertDialogBuilder(requireContext()).setTitle("Replace interval configuration?").setMessage("Current completed rounds and individual results will be cleared. Saved activities are not changed.")
            .setNegativeButton("Cancel",null).setPositiveButton("Replace") { _,_ -> if(view===root) action() }.show() else action()
    }
    private fun choosePreset(root: View) {
        try {
            val built=IntervalPresets.builtIn; val custom=store().load()
            val names=built.map { it.name }+custom.map { "Saved: ${it.name}" }
            MaterialAlertDialogBuilder(requireContext()).setTitle("Interval logging presets").setItems(names.toTypedArray()) { _,i ->
                confirmTemplate(root) {
                    if(i>=built.size) form.applyTemplate(custom[i-built.size]) else {
                        val p=built[i]; val w=p.work; val r=p.recovery; val n=p.rounds
                        if(w==null||r==null||n==null) form.clearConfiguration() else form.applyTemplate(IntervalConfiguration(p.name,w,r,n,0))
                    }
                }
            }.setNegativeButton("Cancel",null).show()
        } catch(e:Exception) { error(root,e.message ?: "Could not load presets.") }
    }
    private fun savePreset(root: View) {
        try {
            // A preset can be created before recording completed rounds; do not store performance.
            val config=RunningEntryInput.config(fields.toMutableMap().apply { put("completed","0"); put("finalRecovery","") })
            val edit=TextInputEditText(requireContext()).apply { hint="Preset name"; setSingleLine(true); filters=arrayOf(android.text.InputFilter.LengthFilter(100)); setText(config.name.orEmpty()) }
            MaterialAlertDialogBuilder(requireContext()).setTitle("Save custom preset").setView(edit).setNegativeButton("Cancel",null).setPositiveButton("Save") { _,_ ->
                val name=edit.text.toString().trim()
                fun write(replace: Boolean) { try { store().save(config,name,replace); android.widget.Toast.makeText(requireContext(),"Preset saved on this device",android.widget.Toast.LENGTH_SHORT).show() } catch(e:Exception) { error(root,e.message ?: "Could not save preset.") } }
                try { if(store().load().any { it.name.equals(name,true) }) MaterialAlertDialogBuilder(requireContext()).setTitle("Update $name?").setMessage("Replace the saved configuration with these settings?").setNegativeButton("Cancel",null).setPositiveButton("Update") { _,_ -> write(true) }.show() else write(false) }
                catch(e:Exception) { error(root,e.message ?: "Could not load presets.") }
            }.show()
        } catch(e:Exception) { error(root,e.message ?: "Enter a valid interval configuration first.") }
    }
    private fun deletePreset(root: View) {
        try {
            val names=store().load().mapNotNull { it.name }
            if(names.isEmpty()) { error(root,"No custom presets saved on this device."); return }
            MaterialAlertDialogBuilder(requireContext()).setTitle("Delete custom preset").setItems(names.toTypedArray()) { _,i ->
                MaterialAlertDialogBuilder(requireContext()).setTitle("Delete ${names[i]}?").setMessage("Saved workouts will not be changed.").setNegativeButton("Cancel",null).setPositiveButton("Delete") { _,_ ->
                    try { store().delete(names[i]) } catch(e:Exception) { error(root,e.message ?: "Could not delete preset.") }
                }.show()
            }.setNegativeButton("Cancel",null).show()
        } catch(e:Exception) { error(root,e.message ?: "Could not load presets.") }
    }
    private fun previous(root: View) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val storage=StorageManager(requireContext(),owner)
                val filter=HistoryFilter("Intervals",HistoryFilter.Kind.RUN_TYPE,"Interval run")
                var cursor: HistoryCursor?=null; var config: IntervalConfiguration?=null
                val range=HistoryRange.days(null,RunActivityDates.parse(date))
                do { val page=storage.historyPage(filter,range,cursor); config=page.records.firstNotNullOfOrNull { it.run?.input?.details?.interval }; cursor=page.next } while(config==null && cursor!=null)
                if(view!==root || selected(root)!="Interval run") return@launch
                val found=config
                if(found==null) error(root,"No previous interval configuration found.") else confirmTemplate(root) { form.applyTemplate(RunningEntryInput.template(found)) }
            } catch(e:CancellationException) { throw e } catch(e:Exception) { if(view===root) error(root,e.message ?: "Previous configurations unavailable.") }
        }
    }
}

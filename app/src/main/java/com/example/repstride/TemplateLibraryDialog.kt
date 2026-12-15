package com.example.repstride

import android.content.Context
import android.content.DialogInterface
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.UUID

/** A separate plan editor: no activity or draft writes except the explicit Start action. */
internal class TemplateLibraryDialog(
    private val context: Context, private val plans: StrengthPlanStore,
    private val favourites: ExerciseFavourites, private val canUse: () -> Boolean,
    private val currentPlan: () -> StrengthTemplate?, private val start: (StrengthTemplate) -> Boolean,
    private var recent: List<String> = emptyList(),
    private val sync: ((Boolean, (String) -> Unit) -> Unit)? = null
) {
    private val ui = StrengthVisuals(context)
    private var main: AlertDialog? = null
    private var child: AlertDialog? = null
    private var activePicker: ExercisePickerDialog? = null
    fun setRecent(names: List<String>, failed: Boolean = false) { recent = names; activePicker?.setRecent(names,failed) }
    fun dismiss() { activePicker = null; child?.dismiss(); child = null; main?.dismiss(); main = null }
    private fun panel() = ui.column().apply { setPadding(ui.dp(16),ui.dp(4),ui.dp(16),ui.dp(12)) }
    private fun scroll(body: LinearLayout) = ScrollView(context).apply { addView(body); isFillViewport = false }
    private fun row(host: LinearLayout, actions: List<Pair<String, () -> Unit>>) {
        val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        actions.forEach { (label, action) -> line.addView(ui.button(label) { if (canUse()) action() },LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd = ui.dp(3) }) }
        host.addView(line)
    }
    private fun field(host: LinearLayout, label: String, value: String, numeric: Boolean = false): EditText {
        host.addView(ui.muted(label));return EditText(context).apply { setSingleLine(true); inputType = if(numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES; setText(value); contentDescription = label; host.addView(this) }
    }
    private fun confirm(title: String, message: String, positive: String, action: () -> Unit) {
        child?.dismiss();child = MaterialAlertDialogBuilder(context).setTitle(title).setMessage(message).setNegativeButton("Cancel",null).setPositiveButton(positive){_,_->if(canUse()) action()}.show()
    }
    fun show() {
        if (!canUse()) return
        dismiss()
        val body = panel();val notice = ui.muted("")
        val items = try { plans.templates() } catch (_: Exception) { null }
        body.addView(ui.text("Your routines, your way",20f,true,true));body.addView(ui.muted("Create or edit plans without starting a workout."));body.addView(notice)
        body.addView(ui.muted(plans.cloudStatus()))
        val syncAction=sync
        if(syncAction!=null){
            var syncing=false
            fun runSync(keepBoth:Boolean){
                if(syncing)return
                syncing=true
                val shown=main;notice.text="Syncing templates…"
                syncAction.invoke(keepBoth){message->syncing=false;if(canUse() && main===shown && shown?.isShowing==true && child?.isShowing!=true){show()}else if(canUse() && main===shown)notice.text=message}
            }
            body.addView(ui.button("Sync & refresh templates"){if(canUse())runSync(false)})
            body.addView(ui.button("Keep both versions of conflicts"){if(canUse())confirm("Keep both versions?","For conflicting edits, retain your local plan as a new copy and accept the cloud original. If you deleted a plan locally but it was edited elsewhere, keep the cloud plan. Saved workouts are unaffected.","Keep both"){runSync(true)}})
        }
        if (items == null) { notice.text = "Templates could not be read. No stored data has been overwritten." }
        else {
            body.addView(ui.button("+ Create template") { if(canUse()) edit(null) }.apply { isEnabled = items.size < 50 })
            body.addView(ui.button("Save current exercise plan") { if(canUse()) { val t = currentPlan(); if(t == null) notice.text = "Choose valid unique exercises in the current workout first." else edit(t, true) } }.apply { isEnabled = items.size < 50 })
            if(items.isEmpty()) body.addView(ui.muted("No templates yet. Create your first routine above."))
            for (t in items) {
                val card = ui.card(body);ui.heading(card,t.name)
                if(t.description.isNotBlank())card.addView(ui.muted(t.description))
                card.addView(ui.muted("${t.exercises.size} exercises · ${t.exercises.sumOf { TemplateEditor.effectiveSets(it) }} planned sets"))
                t.exercises.forEach { e -> card.addView(ui.text("${e.name}${if(e.variation.isBlank()) "" else " · ${e.variation}"} · ${TemplateEditor.effectiveSets(e)} sets")) }
                row(card,listOf("Start workout" to { confirm("Start ${t.name}?","Replace the unfinished draft with blank working sets? Saved history is unchanged.","Start") { if(start(t)) dismiss() else notice.text = "Could not start workout. Draft retained." } },"Edit" to { edit(t) }))
                row(card,listOf("Duplicate" to { if(items.size>=50) notice.text="Maximum 50 templates." else edit(TemplateEditor.duplicate(t),true) },"Delete" to { confirm("Delete ${t.name}?","Only this template will be deleted. Saved workouts and drafts are unchanged.","Delete") { if(runCatching{plans.deleteExpected(t)}.getOrDefault(false)) show() else notice.text="Template changed or could not be deleted. Reopen library to refresh." } }))
            }
        }
        main = MaterialAlertDialogBuilder(context).setTitle("Workout templates").setView(scroll(body)).setPositiveButton("Close",null).show()
    }
    private fun edit(existing: StrengthTemplate?, newCopy: Boolean = false) {
        if(!canUse())return;dismiss()
        val id=existing?.id ?: UUID.randomUUID().toString()
        var entries=existing?.exercises.orEmpty().toList()
        val body=panel();val name=field(body,"Template name",existing?.name.orEmpty());val description=field(body,"Description (optional)",existing?.description.orEmpty())
        val summary=ui.muted("");body.addView(summary);val notice=ui.muted("");body.addView(notice)
        val cards=ui.column()
        lateinit var render: () -> Unit
        render = {
            summary.text="${entries.size}/10 exercises · ${entries.sumOf { TemplateEditor.effectiveSets(it) }} planned sets"
            cards.removeAllViews()
            entries.forEachIndexed { index,e ->
                val card=ui.card(cards);ui.heading(card,e.name)
                if(e.variation.isNotBlank())card.addView(ui.muted(e.variation))
                card.addView(ui.text("${TemplateEditor.effectiveSets(e)} working sets",16f,true,true))
                row(card,listOf("− Set" to { if(TemplateEditor.effectiveSets(e)>1){entries=entries.mapIndexed{i,v->if(i==index)TemplateEditor.resize(v,TemplateEditor.effectiveSets(v)-1)else v};render()} },"+ Set" to { if(TemplateEditor.effectiveSets(e)<10){entries=entries.mapIndexed{i,v->if(i==index)TemplateEditor.resize(v,TemplateEditor.effectiveSets(v)+1)else v};render()} }))
                card.addView(ui.muted(e.target?.let{StrengthPlanRules.description(it,e.name)} ?: "No progression target · log actual performance"))
                card.addView(ui.button("Variation & optional targets") { if(canUse()) configure(e){next->entries=entries.mapIndexed{i,v->if(i==index)next else v};render()} })
                row(card,listOf("↑" to {if(index>0){entries=TemplateEditor.move(entries,index,index-1);render()}},"↓" to {if(index<entries.lastIndex){entries=TemplateEditor.move(entries,index,index+1);render()}},"Remove" to {entries=entries.filterIndexed{i,_->i!=index};render()}))
            }
        }
        body.addView(ui.button("+ Add exercises") {
            if(canUse()) {
                if(entries.size>=10){notice.text="Maximum 10 exercises."}
                else {
                    val picker=ExercisePickerDialog(context,ExerciseCatalog.names.filter{n->entries.none{it.name==n}},10-entries.size,favourites,canUse) { names ->
                        try { entries=TemplateEditor.append(entries,names){n->plans.target(n,"")};notice.text="";render();true } catch(_:Exception){false}
                    }
                    child?.dismiss();activePicker=picker;child=picker.show();picker.setRecent(recent)
                }
            }
        })
        body.addView(cards)
        render()
        val dialog=MaterialAlertDialogBuilder(context).setTitle(if(existing==null||newCopy)"Create template" else "Edit template").setView(scroll(body)).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        main=dialog
        dialog.setOnShowListener { dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if(!canUse()){dismiss();return@setOnClickListener}
            try { val t=TemplateEditor.build(id,name.text.toString(),description.text.toString(),entries);if(!plans.saveExpected(t,if(newCopy)null else existing))error("Template changed elsewhere or could not be saved. Copy your changes before reopening the library.");show() }
            catch(e:Exception){notice.text="Enter a name (1–100 characters), description up to 240 characters and 1–10 unique exercises. ${e.message.orEmpty()}";name.requestFocus()}
        };dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener{show()} };dialog.show()
    }
    private fun configure(e: StrengthPlanExercise, onSave: (StrengthPlanExercise)->Unit) {
        child?.dismiss();val body=panel();val timed=ExerciseUnits.timed(e.name);val t=e.target
        val variation=field(body,"Variation (optional)",e.variation)
        body.addView(ui.muted("Leave every target field blank to train without targets. Rest and RIR are optional when a range is set."))
        val min=field(body,if(timed)"Minimum seconds" else "Minimum reps",t?.minQuantity?.toString().orEmpty(),true)
        val max=field(body,if(timed)"Maximum seconds" else "Maximum reps",t?.maxQuantity?.toString().orEmpty(),true)
        val low=if(timed)null else field(body,"Minimum RIR (optional)",t?.minRir?.toString().orEmpty(),true)
        val high=if(timed)null else field(body,"Maximum RIR (optional)",t?.maxRir?.toString().orEmpty(),true)
        val rest=field(body,"Rest minutes (optional, e.g. 1.5)",t?.restSeconds?.let(RestMinutes::format).orEmpty(),true).apply { inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
        val notice=ui.muted("");body.addView(notice)
        val d=MaterialAlertDialogBuilder(context).setTitle(e.name).setView(scroll(body)).setNegativeButton("Cancel",null).setPositiveButton("Apply",null).create();child=d
        d.setOnShowListener { d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if(!canUse()){dismiss();return@setOnClickListener}
            try { val next=TemplateEditor.configure(e,variation.text.toString(),min.text.toString(),max.text.toString(),low?.text?.toString().orEmpty(),high?.text?.toString().orEmpty(),RestMinutes.optionalSeconds(rest.text.toString()));onSave(next);d.dismiss() }
            catch(ex:Exception){notice.text=ex.message ?: "Check variation, range, RIR and rest values."}
        }};d.show()
    }
}

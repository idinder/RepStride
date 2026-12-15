package com.example.repstride

import android.content.Context
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/** Lightweight nested history rows, created only when the corresponding card is expanded. */
class StrengthHistoryViews(private val context: Context) {
    private fun dp(n:Int)=(n*context.resources.displayMetrics.density).toInt()
    fun column()=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL }
    fun text(value:String, heading:Boolean=false)=TextView(context).apply {
        text=value;textSize=if(heading)16f else 14f
        setTextColor(ContextCompat.getColor(context,if(heading) R.color.rs_primary else R.color.rs_text))
        if(heading)setTypeface(typeface,android.graphics.Typeface.BOLD)
        setPadding(0,dp(5),0,dp(5))
    }
    fun button(label:String, action:()->Unit)=MaterialButton(context).apply { text=label;isAllCaps=false;minHeight=dp(48);setOnClickListener{action()} }
    private val visuals=StrengthVisuals(context)
    fun exerciseToggle(label:String)=visuals.toggle(label)
    fun updateExerciseToggle(toggle:MaterialButton,label:String,show:Boolean)=visuals.expanded(toggle,label,show)
    fun exercises(parent:LinearLayout,w:WorkoutResult) {
        w.exercises.forEach { e ->
            val input=e.input
            val block=visuals.card(parent,true)
            val unit=if(input.timed) "sec" else if(input.perLeg) "reps/leg" else "reps"
            val totalUnit=if(input.perLeg) "reps (both legs)" else unit
            block.addView(visuals.text(input.name,17f,false,true))
            input.variation?.takeIf{it.isNotBlank()}?.let{block.addView(visuals.muted(it))}
            block.addView(visuals.text("${input.actualReps.size} sets · ${e.actual} $totalUnit",14f,true,true))
            visuals.reveal(block,"Set breakdown") { body ->
                visuals.setRow(body,listOf("Set",if(input.timed)"Hold (s)" else if(input.perLeg)"Reps/leg" else "Reps","Added kg")+if(input.timed)emptyList()else listOf("RIR"),true)
                input.actualReps.indices.forEach { i ->
                    val load=input.loadsCentiKg.getOrNull(i)?.let(AddedLoad::text)?:"—"
                    val rir=input.rirBySet.getOrNull(i)?.let{if(it==5)"5+" else it.toString()}?:"—"
                    visuals.setRow(body,listOf((i+1).toString(),input.actualReps[i].toString(),load)+if(input.timed)emptyList()else listOf(rir))
                }
                body.addView(visuals.muted("— = not recorded. Added kg excludes bodyweight."))
                input.strengthTarget?.let{visuals.divider(body);body.addView(visuals.text("Saved target",14f,true,true));body.addView(visuals.text(StrengthPlanRules.description(it,input.name)))}
                input.techniqueConsistent?.let{body.addView(visuals.muted(if(it)"Technique confirmed consistent" else "Technique not confirmed consistent"))}
                if(input.strengthTarget!=null){body.addView(visuals.text("Progression guidance",14f,true,true));body.addView(visuals.text(StrengthPlanRules.advice(input)))}
            }
        }
    }
    fun report(record:ActivityRecord,comparison:String,prior:List<ActivityRecord>,parent:LinearLayout) {
        val w=requireNotNull(record.workout)
        val overview=visuals.card(parent,true);visuals.heading(overview,"Session overview")
        visuals.tiles(overview,buildList {
            add("Exercises" to w.exercises.size.toString());add("Completed sets" to w.sets.toString())
            if(w.hasReps)add("Total repetitions" to w.actual.toString())
            if(w.hasHolds)add("Total hold time" to "${w.holdSeconds} s")
        })
        w.session?.let { s ->
            val details=buildList<Pair<String,String>> {
                s.durationSeconds?.let { add("Duration" to "${it/60}m ${it%60}s") }
                s.rpe?.let{add("Session RPE" to "$it/10")}
                s.bodyweightCentiKg?.let{add("Bodyweight" to "${AddedLoad.text(it)} kg")}
            }
            if(details.isNotEmpty())visuals.tiles(overview,details)
            s.notes?.let{visuals.divider(overview);overview.addView(visuals.text("Session notes",14f,true,true));overview.addView(visuals.text(it))}
        }
        val exerciseSection=visuals.card(parent);visuals.heading(exerciseSection,"Exercises");exerciseSection.addView(visuals.muted("Expand a set breakdown for exact measurements."));exercises(exerciseSection,w)
        val history=visuals.card(parent);visuals.heading(history,"Previous exercise performance");history.addView(visuals.text(comparison))
        // Reader supplies the most recent fully comparable earlier workout.
        prior.firstOrNull { it.timestamp<record.timestamp && it.workout?.let { old -> StrengthHistory.comparablePlan(old,w) }==true }?.let { old ->
            visuals.divider(history);history.addView(visuals.text("Comparable session: ${old.title}",15f,true,true))
            val earlier=requireNotNull(old.workout)
            visuals.tiles(history,buildList {
                if(w.hasReps)add("Recorded reps" to "${earlier.actual} → ${w.actual}")
                if(w.hasHolds)add("Hold seconds" to "${earlier.holdSeconds} → ${w.holdSeconds}")
            })
            history.addView(visuals.muted("Technique, bodyweight and effort may differ."))
        }
    }
    fun reportActions(parent:LinearLayout,rename:()->Unit,edit:()->Unit,repeat:()->Unit,share:()->Unit){
        val actions=visuals.card(parent);visuals.heading(actions,"Session actions")
        actions.addView(visuals.button("Repeat workout",repeat));actions.addView(visuals.button("Rename session",rename));actions.addView(visuals.button("Edit session",edit));actions.addView(visuals.button("Share summary",share))
    }
    private fun field(parent:LinearLayout,label:String,value:String,numeric:Int?=null):TextInputEditText {
        val layout=TextInputLayout(context).apply{hint=label;setPadding(0,dp(3),0,dp(3))}
        val edit=TextInputEditText(context).apply { inputType=numeric?:InputType.TYPE_CLASS_TEXT;setText(value) }
        layout.addView(edit);parent.addView(layout);return edit
    }
    fun edit(record:ActivityRecord,renameOnly:Boolean,onSubmit:(WorkoutResult)->Unit):androidx.appcompat.app.AlertDialog {
        val original=requireNotNull(record.workout)
        val scroll=ScrollView(context);val content=column().apply{setPadding(dp(18),dp(6),dp(18),dp(10))};scroll.addView(content)
        val name=field(content,"Session name",record.title.take(100))
        val notes=if(renameOnly)null else field(content,"Session notes",original.session?.notes.orEmpty(),InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        val error=text("");content.addView(error)
        data class Fields(val quantity:TextInputEditText,val load:TextInputEditText,val rir:TextInputEditText?)
        data class Entry(val base:ExerciseInput,val card:LinearLayout,val variation:TextInputEditText,val fields:MutableList<Fields>,val toggle:MaterialButton,val body:LinearLayout)
        val entries=mutableListOf<Entry>()
        val list=column()
        fun refreshOrder() {
            list.removeAllViews()
            entries.forEach { list.addView(it.card) }
        }
        fun addEntry(edit:StrengthHistory.ExerciseEdit, expand:Boolean=false) {
            val input=edit.base
            val card=visuals.card(list,true)
            val toggle=visuals.toggle(input.name)
            card.addView(toggle)
            val body=column().apply{visibility=if(expand)View.VISIBLE else View.GONE};card.addView(body)
            visuals.expanded(toggle,input.name,expand)
            toggle.setOnClickListener {
                val show=body.visibility!=View.VISIBLE
                body.visibility=if(show)View.VISIBLE else View.GONE
                visuals.expanded(toggle,input.name,show)
            }
            val variation=field(body,"Exercise variation (optional)",edit.variation)
            body.addView(visuals.muted("Changing a variation clears its technique confirmation; saved targets are retained."))
            val fields=mutableListOf<Fields>()
            val rows=column();body.addView(rows)
            fun addRow(r:StrengthHistory.SetEdit) {
                val container=visuals.card(rows)
                val q=field(container,if(input.timed)"Hold seconds" else if(input.perLeg)"Reps per leg" else "Repetitions",r.quantity,InputType.TYPE_CLASS_NUMBER)
                val load=field(container,"Added kg (optional)",r.load,InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
                val rir=if(input.timed)null else field(container,"RIR 0–5 (5 means 5+)",r.rir,InputType.TYPE_CLASS_NUMBER)
                val f=Fields(q,load,rir);fields.add(f)
                container.addView(visuals.button("Remove set") { if(fields.size>1){fields.remove(f);rows.removeView(container)} else error.text="Keep at least one set per exercise." })
            }
            edit.sets.forEach(::addRow)
            body.addView(visuals.button("Add set") { if(fields.size<10)addRow(StrengthHistory.SetEdit("","","")) else error.text="Maximum 10 sets per exercise." })
            val entry=Entry(input,card,variation,fields,toggle,body);entries.add(entry)
            val actions=LinearLayout(context).apply{orientation=LinearLayout.HORIZONTAL};card.addView(actions)
            fun action(label:String,run:()->Unit) { actions.addView(visuals.button(label,run),LinearLayout.LayoutParams(0,-2,1f)) }
            action("Up") { val i=entries.indexOf(entry);if(i>0){java.util.Collections.swap(entries,i,i-1);refreshOrder()} }
            action("Down") { val i=entries.indexOf(entry);if(i>=0&&i<entries.lastIndex){java.util.Collections.swap(entries,i,i+1);refreshOrder()} }
            action("Remove") {
                if(entries.size<=1){error.text="Keep at least one exercise in the session."}
                else MaterialAlertDialogBuilder(context).setTitle("Remove ${input.name}?").setMessage("The exercise will only be removed from this session when you save changes.").setNegativeButton("Cancel",null).setPositiveButton("Remove"){_,_->entries.remove(entry);list.removeView(card)}.show()
            }
        }
        if(!renameOnly) {
            content.addView(visuals.muted("Add a missed exercise or expand an existing one to correct sets. Changes apply only when you save."))
            content.addView(visuals.button("Add missed exercise") {
                if(entries.size>=10){error.text="Maximum 10 exercises per session.";return@button}
                val available=ExerciseCatalog.names.filter { n -> entries.none { it.base.name.trim().equals(n,true) } }
                if(available.isEmpty()){error.text="All catalog exercises are already included.";return@button}
                MaterialAlertDialogBuilder(context).setTitle("Add exercise").setItems(available.toTypedArray()){_,i->
                    addEntry(StrengthHistory.newExercise(available[i]),true)
                    list.post { entries.lastOrNull()?.card?.requestRectangleOnScreen(android.graphics.Rect(0,0,1,1),false) }
                }.setNegativeButton("Cancel",null).show()
            })
            content.addView(list)
            original.exercises.forEach { addEntry(StrengthHistory.ExerciseEdit(it.input)) }
        }
        val dialog=MaterialAlertDialogBuilder(context).setTitle(if(renameOnly)"Rename session" else "Edit workout session")
            .setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        dialog.setOnShowListener {
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val result=try {
                    if(renameOnly) StrengthHistory.rename(original,name.text.toString())
                    else StrengthHistory.editFull(original,name.text.toString(),notes?.text?.toString().orEmpty(),entries.map { e ->
                        StrengthHistory.ExerciseEdit(e.base,e.variation.text?.toString().orEmpty(),e.fields.map { f -> StrengthHistory.SetEdit(f.quantity.text.toString(),f.load.text.toString(),f.rir?.text?.toString().orEmpty()) })
                    })
                } catch(e:IllegalArgumentException) {error.text=e.message?:"Check the entered values.";scroll.smoothScrollTo(0,0);return@setOnClickListener}
                dialog.dismiss();onSubmit(result)
            }
        };dialog.show();return dialog
    }
}

package com.example.repstride

object TemplateEditorChecks {
    private val t=StrengthTemplate(name="AM Monday",exercises=listOf(StrengthPlanExercise("Push-up",target=StrengthTarget(3,8,12,1,2,120)),StrengthPlanExercise("Plank",sets=2)))
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "Create targetless plan with blank sets" to {val p=TemplateEditor.append(emptyList(),listOf("Pull-up","Plank")){null};check(p.all{it.target==null&&it.sets==3&&it.blank().sets.all{s->s==DraftStrengthSet()}})},
        "Resize target and planned sets together" to {val e=TemplateEditor.resize(t.exercises.first(),4);check(e.sets==4&&e.target?.sets==4&&e.blank().sets.size==4)},
        "Resize targetless plan" to {check(TemplateEditor.resize(t.exercises.last(),5).blank().sets.size==5)},
        "Reject out-of-range set count" to {check(runCatching{TemplateEditor.resize(t.exercises.first(),11)}.isFailure)},
        "Reordering leaves original unchanged" to {check(TemplateEditor.move(t.exercises,0,1).first().name=="Plank");check(t.exercises.first().name=="Push-up")},
        "Duplicate creates independent identity" to {val d=TemplateEditor.duplicate(t);check(d.id!=t.id&&d.exercises==t.exercises&&d.name.endsWith(" copy"))},
        "Edit retains original identity" to {val d=TemplateEditor.build(t.id," Renamed "," Push day ",t.exercises);check(d.id==t.id&&d.name=="Renamed"&&d.description=="Push day")},
        "Reject invalid or duplicate exercise selection" to {for(n in listOf(listOf("Push-up"),listOf("Fake"),listOf("Dip","Dip")))check(runCatching{TemplateEditor.append(t.exercises,n){null}}.isFailure)},
        "Clear all optional targets" to {val e=TemplateEditor.configure(t.exercises.first(),"Wide","","","","","");check(e.target==null&&e.sets==3&&e.variation=="Wide")},
        "Timed target uses seconds without RIR" to {val e=TemplateEditor.configure(t.exercises.last(),"","30","60","","","90");check(e.target==StrengthTarget(2,30,60,restSeconds=90))},
        "Invalid optional range is rejected" to {check(runCatching{TemplateEditor.configure(t.exercises.first(),"","12","8","","","")}.isFailure)},
        "Starting template creates new session with no completed measurements" to {val d=t.start(1000);check(d.name==t.name&&d.exercises.all{e->e.sets.all{it==DraftStrengthSet()}}&&d.id!=t.id&&d.notes.isEmpty())},
        "Description bounds and empty template enforced" to {check(runCatching{TemplateEditor.build(t.id,"Name","x".repeat(241),t.exercises)}.isFailure);check(runCatching{TemplateEditor.build(t.id,"Name","",emptyList())}.isFailure)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(n,f)->f();println("PASS $n")};println("${cases().size}/${cases().size} template editor checks passed")}
}

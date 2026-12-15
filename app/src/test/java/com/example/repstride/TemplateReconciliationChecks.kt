package com.example.repstride

object TemplateReconciliationChecks {
    private val a=StrengthTemplate(name="Original",exercises=listOf(StrengthPlanExercise("Push-up",sets=3)))
    private val b=a.copy(name="Local edit")
    private val c=a.copy(name="Remote edit")
    private fun record(t:StrengthTemplate?,r:Long=1)=TemplateCloudRecord(a.id,r,t)
    private fun state(t:StrengthTemplate?,base:TemplateCloudRecord?=null,deleted:Boolean=false)=TemplateLocalState(t,deleted,base)
    private fun decision(s:TemplateLocalState,r:TemplateCloudRecord?,d:TemplateSyncDecision){check(TemplateReconciliation.decide(s,r)==d)}
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "Existing unsynced local plan uploads" to {decision(state(a),null,TemplateSyncDecision.UPLOAD)},
        "Fresh device downloads a plan" to {decision(state(null),record(a),TemplateSyncDecision.DOWNLOAD)},
        "Equal independent copies acknowledge" to {decision(state(a),record(a),TemplateSyncDecision.ACK)},
        "Divergent initial copies conflict" to {decision(state(b),record(c),TemplateSyncDecision.CONFLICT)},
        "Local edit with unchanged remote uploads" to {decision(state(b,record(a)),record(a),TemplateSyncDecision.UPLOAD)},
        "Remote edit with unchanged local downloads" to {decision(state(a,record(a)),record(c,2),TemplateSyncDecision.DOWNLOAD)},
        "Concurrent edits conflict" to {decision(state(b,record(a)),record(c,2),TemplateSyncDecision.CONFLICT)},
        "Lost acknowledgement safely recovered" to {decision(state(b,record(a)),record(b,2),TemplateSyncDecision.ACK)},
        "Explicit local deletion uploads tombstone" to {decision(state(null,record(a),true),record(a),TemplateSyncDecision.UPLOAD);check(TemplateReconciliation.next(a.id,state(null,record(a),true),record(a))==record(null,2))},
        "Remote deletion downloads if unchanged" to {decision(state(a,record(a)),record(null,2),TemplateSyncDecision.DOWNLOAD)},
        "Edited local cannot resurrect tombstone" to {decision(state(b,record(a)),record(null,2),TemplateSyncDecision.CONFLICT)},
        "Deletion versus remote edit conflicts" to {decision(state(null,record(a),true),record(c,2),TemplateSyncDecision.CONFLICT)},
        "Never interpret missing remote as deletion" to {decision(state(a,record(a)),null,TemplateSyncDecision.CONFLICT)},
        "Reject rollback or altered same revision" to {decision(state(a,record(a,2)),record(a),TemplateSyncDecision.CONFLICT);decision(state(a,record(a,2)),record(c,2),TemplateSyncDecision.CONFLICT)},
        "Conflict copy preserves plan and new identity" to {val copy=TemplateReconciliation.conflictCopy(b);check(copy.id!=b.id&&copy.exercises==b.exercises&&copy.name.endsWith(" (local copy)"));check(copy.start().exercises.all{e->e.sets.all{it==DraftStrengthSet()}})},
        "Delete before initial upload is explicit" to {decision(state(null,deleted=true),null,TemplateSyncDecision.UPLOAD);decision(state(null,deleted=true),record(a),TemplateSyncDecision.CONFLICT)},
        "Remote tombstone acknowledged with no local copy" to {decision(state(null),record(null),TemplateSyncDecision.ACK)},
        "No changes or records is no-op" to {decision(state(null),null,TemplateSyncDecision.NONE)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(n,f)->f();println("PASS $n")};println("${cases().size}/${cases().size} template reconciliation checks passed")}
}

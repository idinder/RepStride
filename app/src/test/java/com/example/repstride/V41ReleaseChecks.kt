package com.example.repstride

/** Cross-feature release checks, using only isolated in-memory sample data. */
object V41ReleaseChecks {
    private val now = 1797296400000L
    private val clock = RestClock(10000, now, 1)
    private fun template() = StrengthTemplate(name="AM Monday", exercises=listOf(StrengthPlanExercise("Push-up",sets=2)))
    fun cases(): List<Pair<String,()->Unit>> = listOf(
        "Edited template creates a fresh draft without historical actuals" to {
            val t=template(); val changed=t.copy(exercises=TemplateEditor.append(t.exercises,listOf("Plank")){null})
            val draft=changed.start(now)
            check(t.exercises.size==1 && draft.exercises.size==2)
            check(draft.exercises.flatMap{it.sets}.all{it==DraftStrengthSet()})
            check(draft.id!=changed.id && changed.start(now).id!=draft.id)
        },
        "Quick copy and multi-add keep completed-only session semantics" to {
            val draft=template().start(now); val first=DraftStrengthSet("12","0","2",true)
            val copied=QuickSetLogger.copy("Push-up",first,DraftStrengthSet())!!
            val items=ExercisePicker.append(listOf(draft.exercises.first().copy(sets=listOf(first,copied))),listOf("Pull-up")){null}
            val saved=draft.copy(exercises=items).record()
            val result=requireNotNull(saved.workout); check(saved.id==draft.id && result.sets==1 && result.actual==12)
            check(items.first().sets.first()==first && !copied.done)
        },
        "Missed exercise updates original activity without changing its existing sets" to {
            val d=template().start(now);val old=d.copy(exercises=listOf(d.exercises.first().copy(sets=listOf(DraftStrengthSet("10","0","1",true))))).record()
            val w=requireNotNull(old.workout)
            val added=StrengthHistory.newExercise("Plank").copy(sets=listOf(StrengthHistory.SetEdit("45","","")))
            val edited=old.copy(workout=StrengthHistory.editFull(w,old.title,"",w.exercises.map{StrengthHistory.ExerciseEdit(it.input)}+added))
            check(edited.id==old.id && edited.timestamp==old.timestamp && edited.workout!!.exercises.first()==w.exercises.first())
            val result=requireNotNull(edited.workout); check(result.sets==2 && result.holdSeconds==45 && w.sets==1)
        },
        "Cloud conflict copy retains plan but not activity identity or performed results" to {
            val t=template(); val base=TemplateCloudRecord(t.id,1,t)
            val local=t.copy(name="Local"); val remote=TemplateCloudRecord(t.id,2,t.copy(name="Remote"))
            check(TemplateReconciliation.decide(TemplateLocalState(local,false,base),remote)==TemplateSyncDecision.CONFLICT)
            val copy=TemplateReconciliation.conflictCopy(local)
            check(copy.id!=t.id && copy.exercises==t.exercises && copy.start(now).exercises.flatMap{it.sets}.none{it.done})
        },
        "Minute presets and custom deadline survive screen departure" to {
            check(RestAlertPolicy.DEFAULT_SECONDS==120 && RestAlertPolicy.presets==listOf(60,120,180))
            val duration=RestMinutes.parse("1.5")!!*1000L
            val timer=RestTimer(duration).apply{start(clock.elapsedMs)}
            val state=BackgroundRestState.capture(timer,true,"1.5",false,clock)
            check(state.remainingAt(clock.copy(elapsedMs=40000,wallMs=now+30000))==60000L)
            val finished=RestAlertPolicy.finished(state,clock.copy(elapsedMs=100000,wallMs=now+90000))!!
            check(RestFullScreenPolicy.current(finished,true,100000))
            check(RestAlertPolicy.finished(finished,clock.copy(elapsedMs=110000,wallMs=now+100000))==null)
        },
        "Reset and account switch invalidate old alert and vibration token" to {
            val finished=BackgroundRestState(120000,0,false,true,"2",true,clock)
            val vibration=RestVibrationWindow("owner",clock.elapsedMs,clock.elapsedMs)
            check(RestFullScreenPolicy.current(finished,true,clock.elapsedMs))
            check(!RestFullScreenPolicy.current(finished.copy(started=false,remainingMs=120000),true,clock.elapsedMs))
            check(!RestFullScreenPolicy.current(finished,false,clock.elapsedMs))
            check(vibration.canStop("owner",clock.elapsedMs,clock.elapsedMs+4999))
            check(!vibration.canStop("other",clock.elapsedMs,clock.elapsedMs+1) && vibration.remaining(clock.elapsedMs+5000)==0L)
        }
    )
    @JvmStatic fun main(args:Array<String>) { cases().forEach{(name,test)->test();println("PASS $name")}; println("${cases().size}/${cases().size} v4.1 release checks passed") }
}

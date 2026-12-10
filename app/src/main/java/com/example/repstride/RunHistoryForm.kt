package com.example.repstride

import java.util.Locale

/** Converts saved inputs back into the existing Phase 2 form; duplication omits results. */
object RunHistoryForm {
    fun date(record: ActivityRecord): String = record.run?.input?.details?.activityDate ?: HistoryDay.at(record.timestamp).let {
        String.format(Locale.US, "%04d-%02d-%02d", it.year, it.month, it.day)
    }
    fun editTimestamp(record: ActivityRecord, selectedDate: String?): Long =
        if (selectedDate == null || selectedDate == date(record)) record.timestamp else RunActivityDates.timestamp(selectedDate)

    fun fields(record: ActivityRecord, duplicate: Boolean = false): Map<String,String> = buildMap {
        val d = record.run?.input?.details ?: return@buildMap
        fun number(k: String, v: Int?) { if (v != null) put(k,v.toString()) }
        fun observation(prefix: String, o: PhaseObservation, work: Boolean = true) {
            number(prefix+"sec",o.seconds); number(prefix+"m",o.metres); number(prefix+"hr",o.avgHr)
            if (work) { number(prefix+"max",o.maxHr); o.paceSecondsPerKm?.let { put(prefix+"pace",RunningCalculator.paceText(it)) } }
        }
        d.interval?.let { c ->
            c.name?.let { put("name",it) }; put("workUnit",c.work.unit.name); put("recoveryUnit",c.recovery.unit.name)
            number("work",c.work.value); number("recovery",c.recovery.value); number("planned",c.plannedRounds)
            number("warmup",c.warmupSeconds); number("cooldown",c.cooldownSeconds); c.recoveryType?.let { put("recoveryType",it.name) }
            if (!duplicate) { number("completed",c.completedRounds); c.finalRecovery?.let { put("finalRecovery",if(it) "yes" else "no") } }
        }
        if (!duplicate) {
            d.intervals.forEach { row ->
                val key="round.${row.round}."
                observation(key+"w.",row.work); row.recovery?.let { observation(key+"r.",it,false) }; number(key+"rpe",row.rpe)
            }
            d.tempo?.let { t -> number("tempo.warm",t.warmupSeconds); observation("tempo.",t.phase); number("tempo.cool",t.cooldownSeconds) }
        }
    }
}

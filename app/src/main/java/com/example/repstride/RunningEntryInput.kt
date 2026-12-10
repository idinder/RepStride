package com.example.repstride

/** UI-independent parsing: blank optional observations remain unknown. */
object RunningEntryInput {
    fun whole(raw: String, label: String, range: IntRange, required: Boolean = false): Int? {
        val s = raw.trim()
        if (s.isEmpty() && !required) return null
        return s.takeIf { it.isNotEmpty() && it.all { c -> c in '0'..'9' } }?.toIntOrNull()
            ?.takeIf { it in range } ?: throw IllegalArgumentException("$label: enter ${range.first}–${range.last}${if (required) "" else " or leave blank"}.")
    }
    fun duration(hours: String, minutes: String, seconds: String): Pair<Int, Int> {
        val h = whole(hours, "Hours", 0..10, true)!!
        val m = whole(minutes, "Minutes", 0..59, true)!!
        val s = whole(seconds, "Seconds", 0..59, true)!!
        require(h * 60 + m <= 600 && (h + m + s > 0)) { "Duration must be positive and at most 10h 00m 59s." }
        return h * 60 + m to s
    }
    fun pace(raw: String, label: String): Double? {
        if (raw.isBlank()) return null
        val s = raw.trim()
        require(Regex("[0-9]{1,6}:[0-5][0-9]").matches(s)) { "$label: use MM:SS (e.g. 6:45)." }
        val parts = s.split(':')
        val value = parts[0].toLong() * 60 + parts[1].toInt()
        require(value in 1..36059000) { "$label must be positive and within range." }
        return value.toDouble()
    }
    fun observation(seconds: String, metres: String, pace: String, avgHr: String, maxHr: String,
                    label: String, allowZeroDistance: Boolean = false): PhaseObservation = PhaseObservation(
        whole(seconds, "$label duration (sec)", 1..36059),
        whole(metres, "$label distance (m)", (if (allowZeroDistance) 0 else 1)..100000),
        pace(pace, "$label pace"), whole(avgHr, "$label average HR", 30..250), whole(maxHr, "$label maximum HR", 30..250)
    )
    fun config(fields: Map<String, String>): IntervalConfiguration {
        fun field(k: String) = fields[k].orEmpty()
        fun measure(k: String): IntervalMeasure {
            val unit = if (field(k+"Unit") == "DISTANCE") IntervalUnit.DISTANCE else IntervalUnit.TIME
            return IntervalMeasure(unit, whole(field(k), k.replaceFirstChar { it.uppercase() }, 1..if (unit == IntervalUnit.TIME) 36059 else 100000, true)!!)
        }
        return IntervalConfiguration(field("name").trim().ifBlank { null }, measure("work"), measure("recovery"),
            whole(field("planned"), "Planned rounds", 1..60, true)!!,
            whole(field("completed"), "Completed rounds", 0..60, true)!!,
            whole(field("warmup"), "Warm-up seconds", 0..36059), whole(field("cooldown"), "Cool-down seconds", 0..36059),
            field("recoveryType").takeIf { it.isNotBlank() }?.let(RecoveryType::valueOf),
            when (field("finalRecovery")) { "yes" -> true; "no" -> false; else -> null })
    }
    /** A template is not a record of completed performance. */
    fun template(config: IntervalConfiguration, name: String = config.name.orEmpty()): IntervalConfiguration =
        config.copy(name = name.trim().ifBlank { null }, completedRounds = 0, finalRecovery = null)
    fun details(type: String, values: Map<String,String>, date: String, notes: String): RunningDetails {
        fun get(k: String) = values[k].orEmpty()
        val c = if(type=="Interval run") config(values) else null
        val rows = if(c==null) emptyList() else (1..c.completedRounds).mapNotNull { i ->
            val p="round.$i."
            val w=observation(get(p+"w.sec"),get(p+"w.m"),get(p+"w.pace"),get(p+"w.hr"),get(p+"w.max"),"Round $i work")
            val r=if(i==c.completedRounds && c.finalRecovery==false) null else observation(get(p+"r.sec"),get(p+"r.m"),"",get(p+"r.hr"),"","Round $i recovery",true).takeUnless { it==PhaseObservation() }
            val rpe=whole(get(p+"rpe"),"Round $i RPE",1..10)
            if(w==PhaseObservation() && r==null && rpe==null) null else IntervalPerformance(i,w,r,rpe)
        }
        val tempo = if(type=="Tempo run" && values.any { (k,v) -> k.startsWith("tempo.") && v.isNotBlank() }) TempoDetails(
            whole(get("tempo.warm"),"Tempo warm-up seconds",0..36059),
            observation(get("tempo.sec"),get("tempo.m"),get("tempo.pace"),get("tempo.hr"),"","Tempo"),
            whole(get("tempo.cool"),"Tempo cool-down seconds",0..36059)) else null
        return RunningDetails(date,notes.trim().ifBlank { null },c,rows,tempo)
    }
    /** Validate recorded phase totals for new entries without changing legacy record decoding. */
    fun validateSession(result: RunResult) {
        val d=result.input.details ?: return
        d.interval?.let { c ->
            val measured=d.intervals.sumOf { (it.work.resolvedSeconds ?: 0.0)+(it.recovery?.resolvedSeconds ?: 0.0) }
            require(measured + (c.warmupSeconds ?: 0) + (c.cooldownSeconds ?: 0) <= result.durationSeconds + 2.0) { "Recorded work, recovery, warm-up and cool-down exceed session duration." }
        }
        d.tempo?.let { t ->
            require((t.phase.resolvedSeconds ?: 0.0) + (t.warmupSeconds ?: 0) + (t.cooldownSeconds ?: 0) <= result.durationSeconds + 2.0) { "Tempo, warm-up and cool-down exceed session duration." }
        }
    }
}

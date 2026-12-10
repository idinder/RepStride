package com.example.repstride

/** Presentation only; no new statistics are stored. Missing values produce no rows. */
object RunningSessionReport {
    data class Section(val title: String, val lines: List<String>)
    private fun decimal(v: Double) = ActivityRecord.decimal(v)
    private fun pace(v: Double) = "${RunningCalculator.paceText(v)}/km"
    private fun quantity(m: IntervalMeasure) = "${m.value} ${if(m.unit==IntervalUnit.TIME) "sec" else "m"}"
    private fun coverage(m: RunMetric) = when {
        m.source == MetricSource.ESTIMATED -> " (estimated from configuration)"
        else -> " (${m.source.name.lowercase()}${if(m.partial) "; ${m.coveredRounds}/${m.completedRounds} rounds" else ""})"
    }
    private fun phase(p: PhaseObservation): String = listOfNotNull(
        p.resolvedSeconds?.let { "${decimal(it)} sec${if(p.seconds==null) " (derived)" else ""}" },
        p.resolvedMetres?.let { "${decimal(it)} m${if(p.metres==null) " (derived)" else ""}" },
        p.resolvedPace?.let(::pace), p.avgHr?.let { "avg HR $it bpm" }, p.maxHr?.let { "max HR $it bpm" }
    ).joinToString(" • ")
    fun summary(r: RunResult): String = buildString {
        append("${decimal(r.distanceKm)} km • ${RunningAnalytics.durationText(r.durationSeconds)} • ${pace(r.paceSeconds)}")
        r.input.avgHr?.let { append(" • $it bpm avg") }; r.input.rpe?.let { append(" • RPE $it/10") }
        r.input.details?.interval?.let { c ->
            append("\n${c.plannedRounds} × ${quantity(c.work)} / ${quantity(c.recovery)} recovery • ${c.completedRounds}/${c.plannedRounds} rounds")
            r.intervalStats?.weightedPace?.let { append("\nWork pace: ${pace(it.value)}${coverage(it)}") }
        }
    }
    fun sections(record: ActivityRecord, previous: List<ActivityRecord>): List<Section> = buildList {
        val r = requireNotNull(record.run); val d = r.input.details
        fun addSection(title: String, lines: List<String?>) { val present=lines.filterNotNull().filter { it.isNotBlank() }; if(present.isNotEmpty()) add(Section(title,present)) }
        addSection("Session overview", listOf("Date: ${RunHistoryForm.date(record)}", "Distance: ${decimal(r.distanceKm)} km", "Duration: ${RunningAnalytics.durationText(r.durationSeconds)}", "Average pace: ${pace(r.paceSeconds)}", "Average speed: ${decimal(r.speedKmh)} km/h"))
        addSection("Cardiovascular performance", listOf(r.input.avgHr?.let { "Average HR: $it bpm" },r.input.maxHr?.let { "Maximum HR: $it bpm" },r.input.rpe?.let { "Session RPE: $it/10 — ${RunningAnalytics.rpeLabel(it)}" },r.trainingLoad?.let { "Session training load: ${decimal(it)} AU" }))
        d?.interval?.let { c ->
            addSection("Workout configuration",listOf(c.name,"Planned: ${c.plannedRounds} × ${quantity(c.work)} / ${quantity(c.recovery)} recovery","Completed: ${c.completedRounds}/${c.plannedRounds}",c.warmupSeconds?.let { "Warm-up: $it sec" },c.cooldownSeconds?.let { "Cool-down: $it sec" },c.recoveryType?.let { "Recovery type: ${it.name.lowercase()}" },c.finalRecovery?.let { "Final recovery: ${if(it) "completed" else "not completed"}" }))
            addSection("Individual intervals", d.intervals.sortedBy { it.round }.flatMap { i -> listOf("Round ${i.round}",phase(i.work).takeIf { it.isNotBlank() }?.let { "Work: $it" },i.recovery?.let(::phase)?.takeIf { it.isNotBlank() }?.let { "Recovery: $it" },i.rpe?.let { "Interval RPE: $it/10" }) })
            val s=requireNotNull(r.intervalStats)
            addSection("Calculated interval statistics",listOf("Completion: ${ActivityRecord.percent(s.completionPercent)}",s.weightedPace?.let { "Average work pace: ${pace(it.value)}${coverage(it)}" },s.fastestPace?.let { "Fastest observed pace: ${pace(it)}" },s.slowestPace?.let { "Slowest observed pace: ${pace(it)}" },s.hardSeconds?.let { "Hard running: ${decimal(it.value)} sec${coverage(it)}" },s.workMetres?.let { "Work distance: ${decimal(it.value)} m${coverage(it)}" },s.weightedWorkHr?.let { "Average work HR: ${decimal(it.value)} bpm${coverage(it)}" },s.workToRecoveryRatio?.let { "Work : recovery time = ${decimal(it)} : 1" },s.deteriorationPercent?.let { "Pace deterioration: ${ActivityRecord.percent(it)}" },s.paceCvPercent?.let { "Pace variation (CV): ${ActivityRecord.percent(it)}" }))
        }
        d?.tempo?.let { t -> addSection("Tempo phase",listOf(t.warmupSeconds?.let { "Warm-up: $it sec" },phase(t.phase),t.cooldownSeconds?.let { "Cool-down: $it sec" })) }
        addSection("Historical comparison",listOf(ActivityComparison.describe(record,previous)))
        addSection("Personal notes",listOf(d?.notes))
    }
}

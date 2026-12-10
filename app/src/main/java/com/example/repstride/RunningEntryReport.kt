package com.example.repstride

/** Compact preview for the running entry flow. Full historical report follows in Phase 3. */
object RunningEntryReport {
    private fun value(v: Double) = ActivityRecord.decimal(v)
    private fun pace(v: Double) = "${RunningCalculator.paceText(v)}/km"
    private fun measure(m: IntervalMeasure) = "${m.value} ${if(m.unit==IntervalUnit.TIME) "sec" else "m"}"
    private fun coverage(m: RunMetric) = if(m.source==MetricSource.ESTIMATED) " (estimated from plan)" else " (${m.source.name.lowercase()}${if(m.partial) ", ${m.coveredRounds}/${m.completedRounds} rounds" else ""})"
    fun describe(r: RunResult): String = buildString {
        val d=r.input.details
        append("${r.input.type}\nDate: ${d?.activityDate ?: "Not recorded"}\nDistance: ${value(r.distanceKm)} km\nDuration: ${RunningAnalytics.durationText(r.durationSeconds)}")
        append(r.effortText())
        r.trainingLoad?.let { append("\nSession load: ${value(it)} AU") }
        d?.interval?.let { c ->
            append("\n\nInterval configuration\n${c.name?.let { "$it\n" }.orEmpty()}${c.plannedRounds} × ${measure(c.work)} / ${measure(c.recovery)} recovery\nCompleted: ${c.completedRounds}/${c.plannedRounds}")
            c.warmupSeconds?.let { append("\nWarm-up: $it sec") }; c.cooldownSeconds?.let { append("\nCool-down: $it sec") }
            val s=requireNotNull(r.intervalStats)
            append("\nCompletion: ${ActivityRecord.percent(s.completionPercent)}")
            s.weightedPace?.let { append("\nAverage work pace: ${pace(it.value)}${coverage(it)}") }
            s.hardSeconds?.let { append("\nHard running: ${value(it.value)} sec${coverage(it)}") }
            s.workMetres?.let { append("\nWork distance: ${value(it.value)} m${coverage(it)}") }
            s.weightedWorkHr?.let { append("\nAverage work HR: ${value(it.value)} bpm${coverage(it)}") }
            s.fastestPace?.let { append("\nFastest observed interval: ${pace(it)}") }
            s.deteriorationPercent?.let { append("\nPace deterioration: ${ActivityRecord.percent(it)}") }
            s.paceCvPercent?.let { append("\nPace variation: ${ActivityRecord.percent(it)}") }
        }
        d?.tempo?.let { t ->
            append("\n\nTempo phase")
            t.phase.resolvedPace?.let { append("\nTempo pace: ${pace(it)}") }
            t.phase.resolvedSeconds?.let { append("\nTempo duration: ${value(it)} sec${if(t.phase.seconds==null) " (derived)" else ""}") }
            t.phase.resolvedMetres?.let { append("\nTempo distance: ${value(it)} m${if(t.phase.metres==null) " (derived)" else ""}") }
            t.phase.avgHr?.let { append("\nTempo HR: $it bpm") }
        }
        d?.notes?.let { append("\n\nNotes\n$it") }
    }
}

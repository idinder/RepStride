package com.example.repstride

import org.json.JSONArray
import org.json.JSONObject

/** Additive nested payload; existing activity envelope and Firestore schemaVersion remain 1. */
object RunningDetailsCodec {
    private fun JSONObject.int(k: String): Int? = if (isNull(k)) null else getInt(k)
    private fun JSONObject.str(k: String): String? = if (isNull(k)) null else getString(k)
    private fun JSONObject.obj(k: String): JSONObject? = if (isNull(k)) null else getJSONObject(k)
    private fun JSONObject.bool(k: String): Boolean? = if (isNull(k)) null else getBoolean(k)
    private fun JSONObject.double(k: String): Double? = if (isNull(k)) null else getDouble(k)
    private fun measure(m: IntervalMeasure) = JSONObject().put("unit",m.unit.name).put("value",m.value)
    private fun measure(j: JSONObject) = IntervalMeasure(IntervalUnit.valueOf(j.getString("unit")),j.getInt("value"))
    private fun phase(p: PhaseObservation) = JSONObject().apply {
        p.seconds?.let { put("seconds",it) }; p.metres?.let { put("metres",it) }
        p.paceSecondsPerKm?.let { put("pace",it) }; p.avgHr?.let { put("avgHr",it) }; p.maxHr?.let { put("maxHr",it) }
    }
    private fun phase(j: JSONObject) = PhaseObservation(j.int("seconds"),j.int("metres"),j.double("pace"),j.int("avgHr"),j.int("maxHr"))
    fun encode(d: RunningDetails) = JSONObject().apply {
        put("version",1)
        d.activityDate?.let { put("activityDate",it) }; d.notes?.let { put("notes",it) }
        d.interval?.let { c -> put("interval",JSONObject().apply {
            c.name?.let { put("name",it) }; put("work",measure(c.work)); put("recovery",measure(c.recovery))
            put("plannedRounds",c.plannedRounds); put("completedRounds",c.completedRounds)
            c.warmupSeconds?.let { put("warmupSeconds",it) }; c.cooldownSeconds?.let { put("cooldownSeconds",it) }
            c.recoveryType?.let { put("recoveryType",it.name) }; c.finalRecovery?.let { put("finalRecovery",it) }
        }) }
        if (d.intervals.isNotEmpty()) put("intervals",JSONArray().apply { d.intervals.forEach { r -> put(JSONObject().apply {
            put("round",r.round); put("work",phase(r.work)); r.recovery?.let { put("recovery",phase(it)) }; r.rpe?.let { put("rpe",it) }
        }) } })
        d.tempo?.let { t -> put("tempo",JSONObject().apply {
            t.warmupSeconds?.let { put("warmupSeconds",it) }; put("phase",phase(t.phase)); t.cooldownSeconds?.let { put("cooldownSeconds",it) }
        }) }
    }
    fun decode(j: JSONObject): RunningDetails {
        require(j.getInt("version") == 1) { "Unsupported running details version." }
        val config = j.obj("interval")?.let { c -> IntervalConfiguration(c.str("name"),measure(c.getJSONObject("work")),measure(c.getJSONObject("recovery")),
            c.getInt("plannedRounds"),c.getInt("completedRounds"),c.int("warmupSeconds"),c.int("cooldownSeconds"),c.str("recoveryType")?.let(RecoveryType::valueOf),c.bool("finalRecovery")) }
        val rows = if (j.isNull("intervals")) emptyList() else j.getJSONArray("intervals").let { a ->
            require(a.length() <= 60)
            (0 until a.length()).map { i -> a.getJSONObject(i).let { r -> IntervalPerformance(r.getInt("round"),phase(r.getJSONObject("work")),r.obj("recovery")?.let(::phase),r.int("rpe")) } }
        }
        val tempo = j.obj("tempo")?.let { t -> TempoDetails(t.int("warmupSeconds"),phase(t.getJSONObject("phase")),t.int("cooldownSeconds")) }
        return RunningDetails(j.str("activityDate"),j.str("notes"),config,rows,tempo)
    }
}

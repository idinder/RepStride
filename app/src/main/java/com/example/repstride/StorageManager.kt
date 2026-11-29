package com.example.repstride

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Stores a small, bounded local history. No login, network or permissions required. */
class StorageManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("repstride_history", Context.MODE_PRIVATE)

    fun load(): List<ActivityRecord> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        val array = JSONArray(raw)
        require(array.length() <= MAX_RECORDS) { "Unexpected history size." }
        val records = (0 until array.length()).map { decode(array.getJSONObject(it)) }
        require(records.map { it.id }.distinct().size == records.size) { "Duplicate record IDs." }
        return records
    }

    fun save(record: ActivityRecord): Boolean {
        val previous = load() // Never overwrite unreadable history.
        if (previous.any { it.id == record.id }) return true
        return write((listOf(record.copy(timestamp = System.currentTimeMillis())) + previous).take(MAX_RECORDS))
    }

    fun delete(id: String): Boolean = write(load().filterNot { it.id == id })

    private fun write(records: List<ActivityRecord>): Boolean {
        val array = JSONArray()
        records.forEach { array.put(encode(it)) }
        return prefs.edit().putString(KEY, array.toString()).commit()
    }

    private fun encode(record: ActivityRecord): JSONObject = JSONObject().apply {
        put("id", record.id)
        put("timestamp", record.timestamp)
        val run = record.run
        if (run != null) {
            val input = run.input
            put("type", "run")
            put("runType", input.type)
            put("distance", input.distanceCentiKm)
            put("minutes", input.minutes)
            put("seconds", input.seconds)
            put("target", input.targetCentiKm)
        } else {
            put("type", "workout")
            val exercises = JSONArray()
            record.workout!!.exercises.forEach { result ->
                val e = result.input
                exercises.put(JSONObject().apply {
                    put("name", e.name); put("targetSets", e.targetSets); put("targetReps", e.targetReps)
                    put("reps", JSONArray().apply { e.actualReps.forEach { put(it) } })
                })
            }
            put("exercises", exercises)
        }
    }

    private fun decode(obj: JSONObject): ActivityRecord {
        val id = obj.getString("id")
        val time = obj.getLong("timestamp")
        return when (obj.getString("type")) {
            "run" -> ActivityRecord(id, time, run = RunningCalculator.analyze(RunInput(
                obj.getString("runType"), obj.getInt("distance"), obj.getInt("minutes"), obj.getInt("seconds"), obj.getInt("target")
            )))
            "workout" -> {
                val array = obj.getJSONArray("exercises")
                require(array.length() in 1..10)
                val inputs = (0 until array.length()).map { i ->
                    val e = array.getJSONObject(i)
                    val reps = e.getJSONArray("reps")
                    require(reps.length() in 1..10)
                    ExerciseInput(e.getString("name"), e.getInt("targetSets"), e.getInt("targetReps"),
                        (0 until reps.length()).map { reps.getInt(it) })
                }
                ActivityRecord(id, time, workout = FitnessCalculator.analyzeWorkout(inputs))
            }
            else -> error("Unknown activity type.")
        }
    }

    companion object {
        const val MAX_RECORDS = 100
        private const val KEY = "records_v1"
    }
}

package com.example.repstride

import org.json.JSONArray
import org.json.JSONObject

/** Same format as the legacy history. Retains IDs, timestamps and timed exercise units. */
object ActivityRecordCodec {
    fun encode(record: ActivityRecord): JSONObject = JSONObject().apply {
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

    fun decode(obj: JSONObject): ActivityRecord {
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

}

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
            input.targetCentiKm?.let { put("target", it) }
            input.avgHr?.let { put("avgHr", it) }
            input.maxHr?.let { put("maxHr", it) }
            input.rpe?.let { put("rpe", it) }
            input.details?.let { put("runningDetails", RunningDetailsCodec.encode(it)) }
        } else {
            put("type", "workout")
            record.workout!!.session?.let { put("workoutSession", StrengthDetailsCodec.encodeSession(it)) }
            val exercises = JSONArray()
            record.workout!!.exercises.forEach { result ->
                val e = result.input
                exercises.put(JSONObject().apply {
                    put("name", e.name)
                    e.targetSets?.let { put("targetSets", it) }
                    e.targetReps?.let { put("targetReps", it) }
                    put("reps", JSONArray().apply { e.actualReps.forEach { put(it) } })
                    if (e.loadsCentiKg.isNotEmpty()) put("loadsCentiKg", JSONArray().apply {
                        e.loadsCentiKg.forEach { put(it ?: JSONObject.NULL) }
                    })
                    StrengthDetailsCodec.encodeExercise(this, e)
                })
            }
            put("exercises", exercises)
        }
        if (record.revisionTrail.isNotEmpty()) put("revisionTrail", JSONArray().apply { record.revisionTrail.forEach { put(it) } })
    }.also { if (record.workout?.let { w -> w.session != null || w.exercises.any { e -> e.input.rirBySet.isNotEmpty() || e.input.variation != null || e.input.strengthTarget != null || e.input.techniqueConsistent != null } } == true || record.run?.input?.details != null || record.revisionTrail.isNotEmpty()) require(it.toString().length <= 20000) { "Activity exceeds the existing cloud payload limit." } }

    private fun optionalInt(obj: JSONObject, key: String): Int? = if (obj.isNull(key)) null else obj.getInt(key)

    fun decode(obj: JSONObject): ActivityRecord {
        val id = obj.getString("id")
        val time = obj.getLong("timestamp")
        val trail = if (obj.isNull("revisionTrail")) emptyList() else obj.getJSONArray("revisionTrail").let { a ->
            require(a.length() in 2..128)
            (0 until a.length()).map { a.getString(it) }
        }
        return when (obj.getString("type")) {
            "run" -> ActivityRecord(id, time, run = RunningCalculator.analyze(RunInput(
                obj.getString("runType"), obj.getInt("distance"), obj.getInt("minutes"), obj.getInt("seconds"), optionalInt(obj, "target"),
                optionalInt(obj, "avgHr"), optionalInt(obj, "maxHr"), optionalInt(obj, "rpe"),
                if (obj.isNull("runningDetails")) null else RunningDetailsCodec.decode(obj.getJSONObject("runningDetails"))
            )), revisionTrail = trail)
            "workout" -> {
                val array = obj.getJSONArray("exercises")
                require(array.length() in 1..10)
                val inputs = (0 until array.length()).map { i ->
                    val e = array.getJSONObject(i)
                    val reps = e.getJSONArray("reps")
                    require(reps.length() in 1..10)
                    val loads = if (e.has("loadsCentiKg")) e.getJSONArray("loadsCentiKg").let { arr ->
                        require(arr.length() == reps.length())
                        (0 until arr.length()).map { j -> if (arr.isNull(j)) null else arr.getInt(j) }
                    } else emptyList()
                    StrengthDetailsCodec.decodeExercise(e, ExerciseInput(e.getString("name"), optionalInt(e, "targetSets"), optionalInt(e, "targetReps"),
                        (0 until reps.length()).map { reps.getInt(it) }, loads))
                }
                ActivityRecord(id, time, workout = FitnessCalculator.analyzeWorkout(inputs,
                    if (obj.isNull("workoutSession")) null else StrengthDetailsCodec.decodeSession(obj.getJSONObject("workoutSession"))), revisionTrail = trail)
            }
            else -> error("Unknown activity type.")
        }
    }

}

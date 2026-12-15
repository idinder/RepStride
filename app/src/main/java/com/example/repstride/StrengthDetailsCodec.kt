package com.example.repstride

import org.json.JSONObject
import org.json.JSONArray

/** Optional payload extension. No legacy keys are renamed and absent fields remain absent. */
object StrengthDetailsCodec {
    private fun int(o: JSONObject,k: String): Int? = if (o.isNull(k)) null else o.getInt(k)
    private fun text(o: JSONObject,k: String): String? = if (o.isNull(k)) null else o.getString(k)
    fun encodeSession(s: WorkoutSessionInfo): JSONObject = JSONObject().apply {
        put("name",s.name); put("kind",s.kind.name)
        s.durationSeconds?.let { put("durationSeconds",it) }
        s.notes?.let { put("notes",it) }; s.rpe?.let { put("rpe",it) }
        s.bodyweightCentiKg?.let { put("bodyweightCentiKg",it) }
    }
    fun decodeSession(o: JSONObject) = WorkoutSessionInfo(o.getString("name"),WorkoutSessionKind.valueOf(o.getString("kind")),
        int(o,"durationSeconds"),text(o,"notes"),int(o,"rpe"),int(o,"bodyweightCentiKg"))
    fun encodeExercise(o: JSONObject,e: ExerciseInput) {
        if(e.rirBySet.isNotEmpty()) o.put("rirBySet",JSONArray().apply { e.rirBySet.forEach { put(it ?: JSONObject.NULL) } })
        e.variation?.let { o.put("variation",it) }
        e.techniqueConsistent?.let { o.put("techniqueConsistent",it) }
        e.strengthTarget?.let { t -> o.put("strengthTarget",JSONObject().apply {
            put("sets",t.sets);put("minQuantity",t.minQuantity);put("maxQuantity",t.maxQuantity)
            t.minRir?.let { put("minRir",it) };t.maxRir?.let { put("maxRir",it) };t.restSeconds?.let { put("restSeconds",it) }
        }) }
    }
    fun decodeExercise(o: JSONObject,base: ExerciseInput): ExerciseInput = base.copy(
        rirBySet = if(o.isNull("rirBySet")) emptyList() else o.getJSONArray("rirBySet").let { a ->
            require(a.length()==base.actualReps.size); (0 until a.length()).map { if(a.isNull(it)) null else a.getInt(it) }
        },
        variation = text(o,"variation"),
        techniqueConsistent = if(o.isNull("techniqueConsistent")) null else o.getBoolean("techniqueConsistent"),
        strengthTarget = if(o.isNull("strengthTarget")) null else o.getJSONObject("strengthTarget").let { t ->
            StrengthTarget(t.getInt("sets"),t.getInt("minQuantity"),t.getInt("maxQuantity"),int(t,"minRir"),int(t,"maxRir"),int(t,"restSeconds"))
        }
    )
}

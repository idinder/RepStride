package com.example.repstride

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One unfinished strength session per local profile; not part of cloud history. */
class StrengthDraftStore(context: Context, private val owner: String) {
    private val prefs = context.applicationContext.getSharedPreferences("repstride_strength_drafts_v1",Context.MODE_PRIVATE)
    private val key = "draft:$owner"
    fun load(): StrengthSessionDraft? = prefs.getString(key,null)?.let { StrengthDraftCodec.decode(JSONObject(it)) }
    fun save(draft: StrengthSessionDraft, durable: Boolean = false): Boolean {
        val edit=prefs.edit().putString(key,StrengthDraftCodec.encode(draft).toString())
        return if(durable) edit.commit() else { edit.apply(); true }
    }
    fun clearIf(id: String): Boolean {
        if(load()?.id != id) return false
        return prefs.edit().remove(key).commit()
    }
}

object StrengthDraftCodec {
    fun encode(d: StrengthSessionDraft): JSONObject = JSONObject().apply {
        put("version",1);put("id",d.id);put("timestamp",d.timestamp);put("kind",d.kind.name);put("name",d.name);put("paused",d.paused)
        put("notes",d.notes);put("duration",d.durationMinutes);put("rpe",d.rpe);put("bodyweight",d.bodyweight)
        put("exercises",JSONArray().apply { d.exercises.forEach { e -> put(JSONObject().apply {
            put("name",e.name);put("variation",e.variation);e.target?.let{put("target",StrengthPlanCodec.target(it))};e.techniqueConsistent?.let{put("technique",it)};put("sets",JSONArray().apply { e.sets.forEach { s -> put(JSONObject().apply {
                put("quantity",s.quantity);put("load",s.load);put("rir",s.rir);put("done",s.done)
            }) } })
        }) } })
    }
    fun decode(o: JSONObject): StrengthSessionDraft {
        require(o.getInt("version")==1)
        val exercises=o.getJSONArray("exercises");require(exercises.length() in 1..10)
        return StrengthSessionDraft(o.getString("id"),o.getLong("timestamp"),WorkoutSessionKind.valueOf(o.getString("kind")),o.getString("name"),o.getBoolean("paused"),o.getString("notes"),o.getString("duration"),o.getString("rpe"),o.getString("bodyweight"), (0 until exercises.length()).map { i ->
            val e=exercises.getJSONObject(i);val sets=e.getJSONArray("sets");require(sets.length() in 1..10)
            DraftStrengthExercise(e.getString("name"),e.getString("variation"),(0 until sets.length()).map { j ->
                val s=sets.getJSONObject(j);DraftStrengthSet(s.getString("quantity"),s.getString("load"),s.getString("rir"),s.getBoolean("done"))
            }, e.optJSONObject("target")?.let{StrengthPlanCodec.target(it)}, if(e.isNull("technique"))null else e.getBoolean("technique"))
        })
    }
}

package com.example.repstride

import android.content.Context
import org.json.JSONArray

/** Device-local, profile-scoped templates; no Firestore writes or activity records. */
class IntervalPresetStore(context: Context, private val owner: String = ActiveProfile.key(), preferenceName: String = "rs_interval_presets_v1") {
    private val prefs = context.applicationContext.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    fun load(): List<IntervalConfiguration> {
        ActiveProfile.requireCurrent(owner)
        val array = JSONArray(prefs.getString(owner, "[]") ?: "[]")
        return (0 until array.length()).map { requireNotNull(RunningDetailsCodec.decode(array.getJSONObject(it)).interval) }
    }
    fun save(config: IntervalConfiguration, name: String, replace: Boolean) {
        require(name.trim().length in 1..100) { "Enter a preset name of 1–100 characters." }
        val list = load().toMutableList()
        val i = list.indexOfFirst { it.name.equals(name.trim(), true) }
        require(i < 0 || replace) { "A preset with this name already exists." }
        val item = RunningEntryInput.template(config, name)
        if (i >= 0) list[i] = item else { require(list.size < 100) { "Maximum 100 custom presets." }; list.add(item) }
        write(list)
    }
    fun delete(name: String) = write(load().filterNot { it.name.equals(name, true) })
    private fun write(list: List<IntervalConfiguration>) {
        ActiveProfile.requireCurrent(owner)
        val array = JSONArray()
        list.forEach { array.put(RunningDetailsCodec.encode(RunningDetails(interval = it))) }
        check(prefs.edit().putString(owner, array.toString()).commit()) { "Could not save presets." }
    }
}

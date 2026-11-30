package com.example.repstride

import android.content.Context

class GoalSettings(context: Context, private val owner: String = ActiveProfile.key()) {
    private val suffix = android.util.Base64.encodeToString(owner.toByteArray(Charsets.UTF_8),
        android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
    private val prefs = context.applicationContext.getSharedPreferences(
        if (owner == LocalActivityRepository.GUEST) "repstride_goals" else "repstride_goals_$suffix", Context.MODE_PRIVATE)
    fun load(): WeeklyGoals? {
        if (!prefs.contains("distance")) return null
        return WeeklyGoals(prefs.getInt("distance", 0), prefs.getInt("reps", 0), prefs.getInt("workouts", 0))
    }
    fun save(goals: WeeklyGoals): Boolean = ActiveProfile.key() == owner && prefs.edit().putInt("distance", goals.distanceCentiKm)
        .putInt("reps", goals.repetitions).putInt("workouts", goals.workouts).commit()
    fun clear(): Boolean = ActiveProfile.key() == owner && prefs.edit().clear().commit()
}

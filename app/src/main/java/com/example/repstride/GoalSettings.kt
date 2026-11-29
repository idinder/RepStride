package com.example.repstride

import android.content.Context

class GoalSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("repstride_goals", Context.MODE_PRIVATE)
    fun load(): WeeklyGoals? {
        if (!prefs.contains("distance")) return null
        return WeeklyGoals(prefs.getInt("distance", 0), prefs.getInt("reps", 0), prefs.getInt("workouts", 0))
    }
    fun save(goals: WeeklyGoals): Boolean = prefs.edit().putInt("distance", goals.distanceCentiKm)
        .putInt("reps", goals.repetitions).putInt("workouts", goals.workouts).commit()
    fun clear(): Boolean = prefs.edit().clear().commit()
}

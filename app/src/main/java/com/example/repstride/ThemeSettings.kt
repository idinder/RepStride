package com.example.repstride

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

class ThemeSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("repstride_appearance", Context.MODE_PRIVATE)
    fun load(): Int = try {
        when (val saved = prefs.getInt("night_mode", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)) {
            AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES -> saved
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    } catch (_: ClassCastException) { AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM }

    fun save(mode: Int): Boolean {
        require(mode in listOf(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES))
        return prefs.edit().putInt("night_mode", mode).commit()
    }
}

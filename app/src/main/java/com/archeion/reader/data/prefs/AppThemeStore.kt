package com.archeion.reader.data.prefs

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/** The app's light/dark choice: follow the system (default), or always light or dark. */
class AppThemeStore(context: Context) {

    private val prefs = context.getSharedPreferences("app_theme", Context.MODE_PRIVATE)

    /** One of AppCompatDelegate's MODE_NIGHT_FOLLOW_SYSTEM, MODE_NIGHT_NO or MODE_NIGHT_YES. */
    val mode: Int
        get() = prefs.getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    /** Applies the saved mode; call once from Application.onCreate. */
    fun apply() = AppCompatDelegate.setDefaultNightMode(mode)

    /** Saves and applies [mode]; open activities recreate in the new theme. */
    fun setMode(mode: Int) {
        if (mode == this.mode) return
        prefs.edit().putInt(KEY_NIGHT_MODE, mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    private companion object {
        const val KEY_NIGHT_MODE = "night_mode"
    }
}

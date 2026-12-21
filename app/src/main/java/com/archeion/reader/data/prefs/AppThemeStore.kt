package com.archeion.reader.data.prefs

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate

/**
 * The app's light/dark choice. Until the user picks one it follows the system; after that the
 * pick is remembered and applied at startup.
 */
class AppThemeStore(context: Context) {

    private val prefs = context.getSharedPreferences("app_theme", Context.MODE_PRIVATE)

    /** Applies the saved mode; call once from Application.onCreate. */
    fun apply() {
        AppCompatDelegate.setDefaultNightMode(
            prefs.getInt(KEY_NIGHT_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
        )
    }

    /** Switches to the opposite of what [context] is showing now. Open activities recreate. */
    fun toggle(context: Context) {
        val mode = if (isDark(context)) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES
        prefs.edit().putInt(KEY_NIGHT_MODE, mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun isDark(context: Context): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    private companion object {
        const val KEY_NIGHT_MODE = "night_mode"
    }
}

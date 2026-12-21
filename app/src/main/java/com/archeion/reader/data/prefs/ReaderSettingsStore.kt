package com.archeion.reader.data.prefs

import android.content.Context
import com.archeion.reader.domain.ReaderMargin
import com.archeion.reader.domain.ReaderSettings
import com.archeion.reader.domain.ReaderTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Reader settings in SharedPreferences: tiny, synchronous to read, no extra dependency. */
class ReaderSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("reader_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<ReaderSettings> = _settings.asStateFlow()

    fun update(transform: (ReaderSettings) -> ReaderSettings) {
        val next = transform(_settings.value).let {
            it.copy(fontScale = it.fontScale.coerceIn(ReaderSettings.MIN_FONT_SCALE, ReaderSettings.MAX_FONT_SCALE))
        }
        prefs.edit()
            .putInt(KEY_FONT_SCALE, next.fontScale)
            .putString(KEY_THEME, next.theme.name)
            .putString(KEY_MARGIN, next.margin.name)
            .apply()
        _settings.value = next
    }

    private fun load(): ReaderSettings {
        val defaults = ReaderSettings()
        return ReaderSettings(
            fontScale = prefs.getInt(KEY_FONT_SCALE, defaults.fontScale),
            theme = prefs.getString(KEY_THEME, null)
                ?.let { name -> ReaderTheme.entries.firstOrNull { it.name == name } } ?: defaults.theme,
            margin = prefs.getString(KEY_MARGIN, null)
                ?.let { name -> ReaderMargin.entries.firstOrNull { it.name == name } } ?: defaults.margin,
        )
    }

    private companion object {
        const val KEY_FONT_SCALE = "font_scale"
        const val KEY_THEME = "theme"
        const val KEY_MARGIN = "margin"
    }
}

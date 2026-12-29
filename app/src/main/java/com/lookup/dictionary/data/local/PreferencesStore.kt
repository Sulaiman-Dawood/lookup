package com.lookup.dictionary.data.local

import android.content.Context
import com.lookup.dictionary.domain.model.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight preference storage backed by SharedPreferences.
 */
class PreferencesStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(readThemeMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _translateLang = MutableStateFlow(prefs.getString(KEY_TRANSLATE_LANG, "ar") ?: "ar")
    val translateLang: StateFlow<String> = _translateLang.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    fun setTranslateLang(code: String) {
        prefs.edit().putString(KEY_TRANSLATE_LANG, code).apply()
        _translateLang.value = code
    }

    private fun readThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        return runCatching { ThemeMode.valueOf(raw ?: ThemeMode.SYSTEM.name) }
            .getOrDefault(ThemeMode.SYSTEM)
    }

    companion object {
        private const val PREFS_NAME = "lookup_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_TRANSLATE_LANG = "translate_lang"
    }
}

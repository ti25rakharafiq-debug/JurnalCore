package com.jurnalcore.ai

import android.content.Context
import com.jurnalcore.domain.model.AiMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AiSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("jurnalcore_ai", Context.MODE_PRIVATE)

    private val _mode = MutableStateFlow(
        runCatching { AiMode.valueOf(prefs.getString(KEY_MODE, AiMode.HYBRID_AUTO.name).orEmpty()) }
            .getOrDefault(AiMode.HYBRID_AUTO)
    )
    val mode: StateFlow<AiMode> = _mode.asStateFlow()

    fun setMode(mode: AiMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        _mode.value = mode
    }

    var apiKey: String
        get() = prefs.getString(KEY_API, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API, value.trim()).apply()

    var model: String
        get() = prefs.getString(KEY_MODEL, DEFAULT_MODEL).orEmpty().ifBlank { DEFAULT_MODEL }
        set(value) = prefs.edit().putString(KEY_MODEL, value.trim()).apply()

    companion object {
        const val DEFAULT_MODEL = "gemini-2.5-flash"
        private const val KEY_MODE = "mode"
        private const val KEY_API = "gemini_api_key"
        private const val KEY_MODEL = "gemini_model"
    }
}

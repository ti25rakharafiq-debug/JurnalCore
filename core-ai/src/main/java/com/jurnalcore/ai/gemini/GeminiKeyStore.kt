package com.jurnalcore.ai.gemini

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.jurnalcore.ai.model.AiMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GeminiKeyStore(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs: SharedPreferences = openPrefs()
    private val _mode = MutableStateFlow(readMode())
    val modeFlow: StateFlow<AiMode> = _mode.asStateFlow()

    private fun openPrefs(): SharedPreferences {
        fun create(): SharedPreferences {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                appContext,
                FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
        return try {
            create()
        } catch (e: Exception) {
            Log.w(TAG, "Encrypted prefs unreadable, recreating", e)
            appContext.deleteSharedPreferences(FILE_NAME)
            create()
        }
    }

    private fun readMode(): AiMode {
        val stored = prefs.getString(KEY_MODE, null)
        return AiMode.values().firstOrNull { it.name == stored } ?: AiMode.HYBRID_AUTO
    }

    fun apiKey(): String = prefs.getString(KEY_API, "").orEmpty().trim()

    fun hasApiKey(): Boolean = apiKey().isNotEmpty()

    fun setApiKey(key: String) {
        prefs.edit().putString(KEY_API, key.trim()).apply()
    }

    fun clearApiKey() {
        prefs.edit().remove(KEY_API).apply()
    }

    fun modelId(): String = prefs.getString(KEY_MODEL, DEFAULT_MODEL).orEmpty().ifBlank { DEFAULT_MODEL }

    fun setModelId(id: String) {
        val clean = id.trim().removePrefix("models/")
        require(Regex("[A-Za-z0-9._-]{3,64}").matches(clean)) { "Invalid Gemini model id" }
        prefs.edit().putString(KEY_MODEL, clean).apply()
    }

    fun mode(): AiMode = _mode.value

    fun setMode(mode: AiMode) {
        prefs.edit().putString(KEY_MODE, mode.name).apply()
        _mode.value = mode
    }

    companion object {
        private const val TAG = "GeminiKeyStore"
        private const val FILE_NAME = "jurnalcore_ai_secure_prefs"
        private const val KEY_API = "gemini_api_key"
        private const val KEY_MODEL = "gemini_model"
        private const val KEY_MODE = "ai_mode"
        const val DEFAULT_MODEL = "gemini-2.5-flash"
        val SUPPORTED_MODELS = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.5-flash-lite")
    }
}

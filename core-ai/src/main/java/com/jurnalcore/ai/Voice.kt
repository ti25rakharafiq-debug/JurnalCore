package com.jurnalcore.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.jurnalcore.domain.model.AiMode
import com.jurnalcore.domain.model.ExportFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

enum class AppDestination { LIBRARY, SLR, EXPORT, SETTINGS }

sealed interface VoiceAction {
    data class Search(val query: String) : VoiceAction
    data class Navigate(val destination: AppDestination) : VoiceAction
    data object StartImport : VoiceAction
    data class Export(val format: ExportFormat) : VoiceAction
    data class SetAiMode(val mode: AiMode) : VoiceAction
    data class Unknown(val transcript: String) : VoiceAction
}

object VoiceActionParser {
    private val SEARCH = Regex("^(cari|search|find|temukan)\\s+(.+)$")

    fun parse(transcript: String): VoiceAction {
        val t = transcript.lowercase().trim()
        if (t.isEmpty()) return VoiceAction.Unknown(transcript)
        SEARCH.find(t)?.let { return VoiceAction.Search(it.groupValues[2].trim()) }
        return when {
            has(t, "mode offline", "mode luring", "tanpa internet", "offline only") -> VoiceAction.SetAiMode(AiMode.OFFLINE_ONLY)
            has(t, "mode hybrid", "mode otomatis", "hybrid") -> VoiceAction.SetAiMode(AiMode.HYBRID_AUTO)
            has(t, "mode online", "mode daring", "prioritas online", "online priority") -> VoiceAction.SetAiMode(AiMode.ONLINE_PRIORITY)
            has(t, "ekspor", "export", "unduh", "simpan dokumen") -> {
                val format = when {
                    has(t, "word", "docx") -> ExportFormat.DOCX
                    has(t, "markdown", " md") -> ExportFormat.MD
                    has(t, "teks", "txt", "text") -> ExportFormat.TXT
                    else -> null
                }
                if (format != null) VoiceAction.Export(format) else VoiceAction.Navigate(AppDestination.EXPORT)
            }
            has(t, "impor", "import", "tambah paper", "unggah", "upload") -> VoiceAction.StartImport
            has(t, "prisma", "slr", "tinjauan sistematis", "matriks literatur", "literature matrix") -> VoiceAction.Navigate(AppDestination.SLR)
            has(t, "pengaturan", "settings", "setelan") -> VoiceAction.Navigate(AppDestination.SETTINGS)
            has(t, "perpustakaan", "library", "daftar paper", "beranda", "home") -> VoiceAction.Navigate(AppDestination.LIBRARY)
            else -> VoiceAction.Unknown(transcript)
        }
    }

    private fun has(text: String, vararg keys: String): Boolean = keys.any { text.contains(it) }
}

sealed interface VoiceEvent {
    data object Listening : VoiceEvent
    data class Partial(val text: String) : VoiceEvent
    data class Result(val transcript: String, val action: VoiceAction) : VoiceEvent
    data class Error(val message: String) : VoiceEvent
}

class VoiceCommandController(private val context: Context) {

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun listen(languageTag: String = "id-ID"): Flow<VoiceEvent> = callbackFlow {
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                trySend(VoiceEvent.Listening)
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                trySend(VoiceEvent.Error("Speech recognition error ($error)"))
                close()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.let { trySend(VoiceEvent.Partial(it)) }
            }

            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                trySend(VoiceEvent.Result(text, VoiceActionParser.parse(text)))
                close()
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        recognizer.startListening(intent)
        awaitClose { recognizer.destroy() }
    }.flowOn(Dispatchers.Main)
}

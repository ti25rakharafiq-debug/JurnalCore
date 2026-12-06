package com.jurnalcore.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.jurnalcore.ai.gemini.GeminiKeyStore
import com.jurnalcore.ai.model.AiEngine
import com.jurnalcore.ai.model.AiMode as InternalAiMode
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.PaperDocument as AiPaperDocument
import com.jurnalcore.ai.model.PaperPage
import com.jurnalcore.ai.model.TranscriptRequest
import com.jurnalcore.ai.orchestrator.SemiAiOrchestrator
import com.jurnalcore.ai.util.AcademicTextCleaner
import com.jurnalcore.domain.ai.AiOrchestrator
import com.jurnalcore.domain.ai.AiResult
import com.jurnalcore.domain.ai.AiSource
import com.jurnalcore.domain.model.AiMode
import com.jurnalcore.domain.model.ExportFormat
import com.jurnalcore.domain.model.ImradSections
import com.jurnalcore.domain.model.PaperDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import java.util.Locale

enum class AppDestination { LIBRARY, SLR, EXPORT, SETTINGS }

sealed interface VoiceAction {
    data class Search(val query: String) : VoiceAction
    data class Navigate(val destination: AppDestination) : VoiceAction
    data object StartImport : VoiceAction
    data object AutoBibliography : VoiceAction
    data object AutoSummarize : VoiceAction
    data class Export(val format: ExportFormat) : VoiceAction
    data class SetAiMode(val mode: AiMode) : VoiceAction
    data class Unknown(val transcript: String) : VoiceAction
}

sealed interface VoiceEvent {
    data object Listening : VoiceEvent
    data class Partial(val text: String) : VoiceEvent
    data class Result(val transcript: String, val action: VoiceAction) : VoiceEvent
    data class Error(val message: String) : VoiceEvent
}

class AiSettingsStore(private val keyStore: GeminiKeyStore) {
    var apiKey: String
        get() = keyStore.apiKey()
        set(value) {
            if (value.isBlank()) keyStore.clearApiKey() else keyStore.setApiKey(value)
        }

    var model: String
        get() = keyStore.modelId()
        set(value) {
            runCatching { keyStore.setModelId(value) }
        }
}

private class DomainAiOrchestratorAdapter(
    private val semi: SemiAiOrchestrator
) : AiOrchestrator {

    private val _mode = MutableStateFlow(semi.mode.value.toDomain())
    override val mode: StateFlow<AiMode> = _mode.asStateFlow()

    override fun setMode(mode: AiMode) {
        semi.setMode(mode.toInternal())
        _mode.value = mode
    }

    override suspend fun summarize(text: String, maxSentences: Int): AiResult {
        val doc = AiPaperDocument(id = "tmp", title = "Paper", pages = listOf(PaperPage(1, text.take(16000))))
        val res = semi.summarizeSection(doc, null)
        return AiResult(res.value, if (res.engine == AiEngine.GEMINI) AiSource.GEMINI else AiSource.OFFLINE)
    }

    override suspend fun translate(text: String, from: String, to: String): AiResult {
        val res = semi.processTranscript(
            text.take(12000),
            TranscriptRequest(
                targetLanguage = LanguageCode.fromTag(to),
                sourceLanguage = LanguageCode.fromTag(from)
            )
        )
        val out = res.value.translatedText ?: res.value.cleanedText
        return AiResult(out, if (res.engine == AiEngine.GEMINI) AiSource.GEMINI else AiSource.OFFLINE)
    }

    override suspend fun extractResearchGap(paper: PaperDocument): AiResult {
        val aiDoc = AiPaperDocument(
            id = paper.id.toString(),
            title = paper.title,
            pages = listOf(PaperPage(1, paper.rawCleanTranscript.ifBlank { paper.imradSections.discussion }.take(16000))),
            authors = paper.authors,
            year = paper.year,
            doi = paper.doi.takeIf { it.isNotBlank() },
            abstractText = paper.imradSections.abstractText.takeIf { it.isNotBlank() }
        )
        val res = semi.analyzeImrad(aiDoc)
        val combined = (res.value.analysis.researchGaps + res.value.analysis.futureWork)
            .distinct()
            .joinToString(" ")
            .ifBlank { paper.imradSections.limitations }
        return AiResult(combined, if (res.engine == AiEngine.GEMINI) AiSource.GEMINI else AiSource.OFFLINE)
    }

    override suspend fun refineImrad(raw: ImradSections): ImradSections = raw.copy(
        abstractText = AcademicTextCleaner.clean(raw.abstractText),
        background = AcademicTextCleaner.clean(raw.background),
        objectives = AcademicTextCleaner.clean(raw.objectives),
        methodology = AcademicTextCleaner.clean(raw.methodology),
        results = AcademicTextCleaner.clean(raw.results),
        discussion = AcademicTextCleaner.clean(raw.discussion),
        conclusion = AcademicTextCleaner.clean(raw.conclusion),
        limitations = AcademicTextCleaner.clean(raw.limitations)
    )

    private fun InternalAiMode.toDomain(): AiMode = when (this) {
        InternalAiMode.OFFLINE_ONLY -> AiMode.OFFLINE_ONLY
        InternalAiMode.HYBRID_AUTO -> AiMode.HYBRID_AUTO
        InternalAiMode.ONLINE_PRIORITY -> AiMode.ONLINE_PRIORITY
    }

    private fun AiMode.toInternal(): InternalAiMode = when (this) {
        AiMode.OFFLINE_ONLY -> InternalAiMode.OFFLINE_ONLY
        AiMode.HYBRID_AUTO -> InternalAiMode.HYBRID_AUTO
        AiMode.ONLINE_PRIORITY -> InternalAiMode.ONLINE_PRIORITY
    }
}

class VoiceCommandController(private val context: Context) {

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun listen(): Flow<VoiceEvent> = callbackFlow {
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                trySend(VoiceEvent.Listening)
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                trySend(VoiceEvent.Error("Gagal mengenali suara (kode $error)"))
                close()
            }
            override fun onResults(results: Bundle?) {
                val transcript = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                    .trim()
                if (transcript.isNotEmpty()) {
                    trySend(VoiceEvent.Result(transcript, parseCommand(transcript)))
                } else {
                    trySend(VoiceEvent.Error("Suara tidak terdeteksi"))
                }
                close()
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (partial.isNotBlank()) trySend(VoiceEvent.Partial(partial))
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        recognizer.startListening(intent)
        awaitClose {
            runCatching {
                recognizer.stopListening()
                recognizer.destroy()
            }
        }
    }.flowOn(Dispatchers.Main)

    private fun parseCommand(raw: String): VoiceAction {
        val lower = raw.lowercase(Locale.ROOT).trim()
        return when {
            lower.contains("daftar pustaka") || lower.contains("sitasi") || lower.contains("referensi") || lower.contains("bibliography") ->
                VoiceAction.AutoBibliography
            lower.contains("rangkum") || lower.contains("ringkas") || lower.contains("ringkasan") || lower.contains("matriks") || lower.contains("summarize") ->
                VoiceAction.AutoSummarize
            lower.startsWith("carikan ") -> VoiceAction.Search(raw.substring(8).trim())
            lower.startsWith("cariin ") -> VoiceAction.Search(raw.substring(7).trim())
            lower.startsWith("cari ") -> VoiceAction.Search(raw.substring(5).trim())
            lower.startsWith("search ") -> VoiceAction.Search(raw.substring(7).trim())
            lower.contains("slr") || lower.contains("prisma") || lower.contains("screening") ->
                VoiceAction.Navigate(AppDestination.SLR)
            lower.contains("ekspor word") || lower.contains("export word") || lower.contains("docx") ->
                VoiceAction.Export(ExportFormat.DOCX)
            lower.contains("ekspor markdown") || lower.contains("export markdown") ->
                VoiceAction.Export(ExportFormat.MD)
            lower.contains("ekspor txt") || lower.contains("export text") ->
                VoiceAction.Export(ExportFormat.TXT)
            lower.contains("ekspor") || lower.contains("export") ->
                VoiceAction.Navigate(AppDestination.EXPORT)
            lower.contains("pengaturan") || lower.contains("setting") || lower.contains("api key") || lower.contains("gemini") ->
                VoiceAction.Navigate(AppDestination.SETTINGS)
            lower.contains("library") || lower.contains("perpustakaan") || lower.contains("beranda") ->
                VoiceAction.Navigate(AppDestination.LIBRARY)
            lower.contains("impor") || lower.contains("import") || lower.contains("upload") || lower.contains("tambah pdf") ->
                VoiceAction.StartImport
            lower.contains("offline") ->
                VoiceAction.SetAiMode(AiMode.OFFLINE_ONLY)
            lower.contains("online") ->
                VoiceAction.SetAiMode(AiMode.ONLINE_PRIORITY)
            lower.contains("hybrid") ->
                VoiceAction.SetAiMode(AiMode.HYBRID_AUTO)
            else -> VoiceAction.Unknown(raw)
        }
    }
}

val aiModule = module {
    single { GeminiKeyStore(androidContext()) }
    single { SemiAiOrchestrator(androidContext(), get()) }
    single { AiSettingsStore(get()) }
    single<AiOrchestrator> { DomainAiOrchestratorAdapter(get()) }
    single { VoiceCommandController(androidContext()) }
}

package com.jurnalcore.ai

import com.jurnalcore.domain.ai.AiOrchestrator
import com.jurnalcore.domain.ai.AiResult
import com.jurnalcore.domain.ai.AiSource
import com.jurnalcore.domain.model.AiMode
import com.jurnalcore.domain.model.ImradSections
import com.jurnalcore.domain.model.PaperDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * OFFLINE_ONLY    : never touches the network.
 * HYBRID_AUTO     : offline for summaries/refinement; Gemini for translation and research gaps when online.
 * ONLINE_PRIORITY : Gemini for everything when online; offline engine is the automatic fallback.
 */
class HybridAiOrchestrator(
    private val settings: AiSettingsStore,
    private val network: NetworkMonitor,
    private val gemini: GeminiClient,
    private val offline: OfflineEngine
) : AiOrchestrator {

    override val mode: StateFlow<AiMode> = settings.mode

    override fun setMode(mode: AiMode) = settings.setMode(mode)

    private fun onlineReady(): Boolean = settings.apiKey.isNotBlank() && network.isOnline()

    private suspend fun online(prompt: String): String? =
        try {
            gemini.generate(prompt, settings.apiKey, settings.model).trim().ifBlank { null }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    override suspend fun summarize(text: String, maxSentences: Int): AiResult {
        if (mode.value == AiMode.ONLINE_PRIORITY && onlineReady()) {
            val prompt = "Summarize the following academic text in at most $maxSentences sentences. " +
                "Stay factual, add nothing, reply in the same language as the text.\n\n${text.take(MAX_PROMPT)}"
            online(prompt)?.let { return AiResult(it, AiSource.GEMINI) }
        }
        return AiResult(offline.summarize(text, maxSentences), AiSource.OFFLINE)
    }

    override suspend fun translate(text: String, from: String, to: String): AiResult {
        if (mode.value != AiMode.OFFLINE_ONLY && onlineReady()) {
            val prompt = "Translate the following academic text from $from to $to. Preserve technical terms, " +
                "numbers and citations. Return only the translation.\n\n${text.take(MAX_PROMPT)}"
            online(prompt)?.let { return AiResult(it, AiSource.GEMINI) }
        }
        return AiResult(offline.translate(text, from, to), AiSource.OFFLINE)
    }

    override suspend fun extractResearchGap(paper: PaperDocument): AiResult {
        val local = offline.researchGap(paper)
        val wantOnline = mode.value == AiMode.ONLINE_PRIORITY || (mode.value == AiMode.HYBRID_AUTO && local.isBlank())
        if (wantOnline && onlineReady()) {
            val i = paper.imradSections
            val context = "Limitations: ${i.limitations}\nDiscussion: ${i.discussion.take(3000)}\nConclusion: ${i.conclusion}"
            val prompt = "Based on the text below, state in at most two sentences the research gap this paper leaves open. " +
                "If none is stated, reply exactly: Not stated.\n\n${context.take(MAX_PROMPT)}"
            online(prompt)?.let { return AiResult(it, AiSource.GEMINI) }
        }
        return AiResult(local.ifBlank { "Not stated" }, AiSource.OFFLINE)
    }

    override suspend fun refineImrad(raw: ImradSections): ImradSections {
        val local = offline.refine(raw)
        if (mode.value != AiMode.ONLINE_PRIORITY || !onlineReady()) return local
        val prompt = "Return ONLY a JSON object with the keys objectives, researchType, limitations describing this paper " +
            "(use an empty string when unknown).\nAbstract: ${raw.abstractText.take(3000)}\n" +
            "Methodology: ${raw.methodology.take(3000)}\nConclusion: ${raw.conclusion.take(2000)}"
        val reply = online(prompt) ?: return local
        return runCatching {
            val json = JSONObject("{" + reply.substringAfter("{").substringBeforeLast("}") + "}")
            local.copy(
                objectives = local.objectives.ifBlank { json.optString("objectives") },
                researchType = if (local.researchType == "Not specified" || local.researchType.isBlank()) {
                    json.optString("researchType").ifBlank { local.researchType }
                } else {
                    local.researchType
                },
                limitations = local.limitations.ifBlank { json.optString("limitations") }
            )
        }.getOrDefault(local)
    }

    private companion object {
        const val MAX_PROMPT = 12_000
    }
}

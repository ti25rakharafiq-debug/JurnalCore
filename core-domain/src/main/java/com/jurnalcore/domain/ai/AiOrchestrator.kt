package com.jurnalcore.domain.ai

import com.jurnalcore.domain.model.AiMode
import com.jurnalcore.domain.model.ImradSections
import com.jurnalcore.domain.model.PaperDocument
import kotlinx.coroutines.flow.StateFlow

enum class AiSource { OFFLINE, GEMINI }

data class AiResult(val text: String, val source: AiSource)

interface AiOrchestrator {
    val mode: StateFlow<AiMode>
    fun setMode(mode: AiMode)
    suspend fun summarize(text: String, maxSentences: Int = 3): AiResult
    suspend fun translate(text: String, from: String, to: String): AiResult
    suspend fun extractResearchGap(paper: PaperDocument): AiResult
    suspend fun refineImrad(raw: ImradSections): ImradSections
}

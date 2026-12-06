package com.jurnalcore.app.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jurnalcore.domain.ai.AiOrchestrator
import com.jurnalcore.domain.ai.AiSource
import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.parser.CitationFormatter
import com.jurnalcore.parser.ThesisTemplateEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class DetailAiUiState(
    val busy: Boolean = false,
    val statusMessage: String = "",
    val selectedStyle: CitationStyle = CitationStyle.APA_7
)

class PaperDetailViewModel(
    private val id: Long,
    private val repository: PaperRepository,
    private val ai: AiOrchestrator
) : ViewModel() {

    val paper: StateFlow<PaperDocument?> = repository.observe(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _uiState = MutableStateFlow(DetailAiUiState())
    val uiState: StateFlow<DetailAiUiState> = _uiState.asStateFlow()

    fun setCitationStyle(style: CitationStyle) {
        _uiState.value = _uiState.value.copy(selectedStyle = style)
    }

    fun formatCitation(doc: PaperDocument, style: CitationStyle): String {
        val preset = ThesisTemplateEngine.preset("skripsi_id")
        return CitationFormatter.bibliography(listOf(doc), style, preset).firstOrNull().orEmpty()
    }

    fun analyzeWithAi() {
        val current = paper.value ?: return
        val fullText = current.rawCleanTranscript.ifBlank {
            listOf(
                current.imradSections.abstractText,
                current.imradSections.background,
                current.imradSections.methodology,
                current.imradSections.results,
                current.imradSections.discussion,
                current.imradSections.conclusion
            ).filter { it.isNotBlank() }.joinToString("\n\n")
        }
        if (fullText.isBlank()) {
            _uiState.value = _uiState.value.copy(statusMessage = "Teks PDF kosong sehingga tidak dapat dirangkum.")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(busy = true, statusMessage = "Menganalisis & merangkum isi jurnal...")
            try {
                val summaryRes = ai.summarize(fullText, 5)
                val translateRes = ai.translate(summaryRes.text, "en", "id")
                val gapRes = ai.extractResearchGap(current)

                val engineLabel = if (summaryRes.source == AiSource.GEMINI || translateRes.source == AiSource.GEMINI) {
                    "Gemini AI (Online)"
                } else {
                    "Mesin Lokal (Offline)"
                }

                val updatedImrad = current.imradSections.copy(
                    results = summaryRes.text.ifBlank { current.imradSections.results },
                    limitations = gapRes.text.ifBlank { current.imradSections.limitations }
                )
                val updated = current.copy(
                    translatedTranscript = translateRes.text.ifBlank { summaryRes.text },
                    imradSections = updatedImrad
                )
                withContext(Dispatchers.IO) {
                    repository.update(updated)
                }
                _uiState.value = _uiState.value.copy(
                    busy = false,
                    statusMessage = "Selesai dirangkum menggunakan $engineLabel."
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    busy = false,
                    statusMessage = "Gagal menganalisis: ${e.message ?: "Kesalahan tidak diketahui"}"
                )
            }
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            val doc = repository.get(id)
            repository.delete(id)
            doc?.let { withContext(Dispatchers.IO) { File(it.filePath).delete() } }
            onDone()
        }
    }
}

package com.jurnalcore.app.ui.export

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.ExportFormat
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.export.ExportDocument
import com.jurnalcore.export.ExportService
import com.jurnalcore.export.ReviewDocumentBuilder
import com.jurnalcore.parser.CitationFormatter
import com.jurnalcore.parser.ThesisTemplateEngine
import com.jurnalcore.slr.LiteratureMatrixGenerator
import com.jurnalcore.slr.PrismaEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExportUiState(
    val title: String = "Tinjauan Literatur Sistematis",
    val presetId: String = "slr_prisma",
    val citationOverride: CitationStyle? = CitationStyle.APA_7,
    val format: ExportFormat = ExportFormat.DOCX,
    val busy: Boolean = false,
    val message: String = "",
    val bibliographyEntries: List<String> = emptyList()
)

class ExportViewModel(
    @Suppress("unused") private val app: Application,
    private val papers: PaperRepository,
    private val prisma: PrismaEngine,
    private val matrixGenerator: LiteratureMatrixGenerator,
    private val builder: ReviewDocumentBuilder,
    private val exportService: ExportService
) : ViewModel() {

    private val _state = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = _state.asStateFlow()

    init {
        refreshBibliography()
    }

    fun setTitle(value: String) = _state.update { it.copy(title = value) }
    fun setPreset(id: String) {
        _state.update { it.copy(presetId = id) }
        refreshBibliography()
    }
    fun setCitation(style: CitationStyle?) {
        _state.update { it.copy(citationOverride = style) }
        refreshBibliography()
    }
    fun setFormat(format: ExportFormat) = _state.update { it.copy(format = format) }

    fun refreshBibliography() {
        viewModelScope.launch {
            val included = papers.getCompletedByInclusion(setOf(InclusionStatus.INCLUDED))
            val source = included.ifEmpty { papers.getCompletedByInclusion(InclusionStatus.entries.toSet()) }
            val preset = ThesisTemplateEngine.preset(_state.value.presetId)
            val style = _state.value.citationOverride ?: preset.citationStyle
            val entries = CitationFormatter.bibliography(source, style, preset)
            _state.update { it.copy(bibliographyEntries = entries) }
        }
    }

    fun suggestedFileName(): String {
        val s = _state.value
        return exportService.suggestedName(ExportDocument(s.title, blocks = emptyList()), s.format)
    }

    fun export(uri: Uri) {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(busy = true, message = "Menyusun dokumen & daftar pustaka…") }
            try {
                val included = papers.getCompletedByInclusion(setOf(InclusionStatus.INCLUDED))
                val source = included.ifEmpty { papers.getCompletedByInclusion(InclusionStatus.entries.toSet()) }
                if (source.isEmpty()) {
                    _state.update { it.copy(busy = false, message = "Belum ada jurnal yang diproses untuk diekspor.") }
                    return@launch
                }
                val matrix = matrixGenerator.generate(source)
                val doc = builder.build(
                    title = s.title.ifBlank { "Tinjauan Literatur" },
                    preset = ThesisTemplateEngine.preset(s.presetId),
                    citationOverride = s.citationOverride,
                    papers = source,
                    matrix = matrix,
                    prisma = prisma.observeState().first()
                )
                exportService.exportToUri(doc, s.format, uri)
                _state.update { it.copy(busy = false, message = "Berhasil mengekspor ${source.size} jurnal ke format ${s.format.extension.uppercase()}.") }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = "Ekspor gagal: ${e.message ?: e::class.java.simpleName}") }
            }
        }
    }
}

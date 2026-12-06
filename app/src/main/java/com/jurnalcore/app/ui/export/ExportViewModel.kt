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
    val title: String = "Systematic Literature Review",
    val presetId: String = "slr_prisma",
    val citationOverride: CitationStyle? = null,
    val format: ExportFormat = ExportFormat.DOCX,
    val busy: Boolean = false,
    val message: String = ""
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

    fun setTitle(value: String) = _state.update { it.copy(title = value) }
    fun setPreset(id: String) = _state.update { it.copy(presetId = id) }
    fun setCitation(style: CitationStyle?) = _state.update { it.copy(citationOverride = style) }
    fun setFormat(format: ExportFormat) = _state.update { it.copy(format = format) }

    fun suggestedFileName(): String {
        val s = _state.value
        return exportService.suggestedName(ExportDocument(s.title, blocks = emptyList()), s.format)
    }

    fun export(uri: Uri) {
        val s = _state.value
        viewModelScope.launch {
            _state.update { it.copy(busy = true, message = "Building document…") }
            try {
                val included = papers.getCompletedByInclusion(setOf(InclusionStatus.INCLUDED))
                val source = included.ifEmpty { papers.getCompletedByInclusion(InclusionStatus.entries.toSet()) }
                if (source.isEmpty()) {
                    _state.update { it.copy(busy = false, message = "No processed papers to export yet.") }
                    return@launch
                }
                val matrix = matrixGenerator.generate(source)
                val doc = builder.build(
                    title = s.title.ifBlank { "Literature Review" },
                    preset = ThesisTemplateEngine.preset(s.presetId),
                    citationOverride = s.citationOverride,
                    papers = source,
                    matrix = matrix,
                    prisma = prisma.observeState().first()
                )
                exportService.exportToUri(doc, s.format, uri)
                _state.update { it.copy(busy = false, message = "Exported ${source.size} papers as ${s.format.extension.uppercase()}.") }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, message = "Export failed: ${e.message ?: e::class.java.simpleName}") }
            }
        }
    }
}

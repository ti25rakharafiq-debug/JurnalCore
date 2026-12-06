package com.jurnalcore.app.ui.slr

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.LiteratureMatrixRow
import com.jurnalcore.domain.model.PaperQuery
import com.jurnalcore.domain.model.PaperSort
import com.jurnalcore.domain.model.PaperSummary
import com.jurnalcore.domain.model.PrismaState
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.slr.LiteratureMatrixGenerator
import com.jurnalcore.slr.PrismaEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MatrixUiState(
    val loading: Boolean = false,
    val rows: List<LiteratureMatrixRow> = emptyList(),
    val sourceCount: Int = 0
)

val EXCLUSION_REASONS = listOf(
    "Tidak relevan dengan pertanyaan penelitian",
    "Populasi atau konteks tidak sesuai",
    "Desain penelitian tidak sesuai",
    "Bukan jurnal peer-reviewed",
    "Bahasa tidak memenuhi kriteria",
    "Teks lengkap tidak tersedia",
    "Lainnya"
)

class SlrViewModel(
    private val papers: PaperRepository,
    private val prisma: PrismaEngine,
    private val matrixGenerator: LiteratureMatrixGenerator
) : ViewModel() {

    val prismaState: StateFlow<PrismaState> = prisma.observeState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PrismaState())

    val screening: StateFlow<List<PaperSummary>> = papers.observeSummaries(PaperQuery(sort = PaperSort.TITLE_ASC))
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _reason = MutableStateFlow(EXCLUSION_REASONS.first())
    val reason: StateFlow<String> = _reason.asStateFlow()

    private val _matrix = MutableStateFlow(MatrixUiState())
    val matrix: StateFlow<MatrixUiState> = _matrix.asStateFlow()

    fun setReason(value: String) {
        _reason.value = value
    }

    fun issues(state: PrismaState): List<String> = prisma.validate(state)

    fun include(id: Long) = viewModelScope.launch { prisma.include(id) }
    fun excludeScreening(id: Long) = viewModelScope.launch { prisma.excludeAtScreening(id, _reason.value) }
    fun excludeFullText(id: Long) = viewModelScope.launch { prisma.excludeAtFullText(id, _reason.value) }
    fun reset(id: Long) = viewModelScope.launch { prisma.reset(id) }

    fun generateMatrix() {
        viewModelScope.launch {
            _matrix.value = MatrixUiState(loading = true)
            val included = papers.getCompletedByInclusion(setOf(InclusionStatus.INCLUDED))
            val source = included.ifEmpty { papers.getCompletedByInclusion(InclusionStatus.entries.toSet()) }
            _matrix.value = MatrixUiState(loading = false, rows = matrixGenerator.generate(source), sourceCount = source.size)
        }
    }
}

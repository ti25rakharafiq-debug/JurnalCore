package com.jurnalcore.slr

import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.PrismaState
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.domain.repository.PrismaRepository
import kotlinx.coroutines.flow.Flow

class PrismaEngine(
    private val papers: PaperRepository,
    private val prisma: PrismaRepository
) {
    fun observeState(): Flow<PrismaState> = prisma.observeState()

    suspend fun excludeAtScreening(id: Long, reason: String) =
        papers.setInclusion(id, InclusionStatus.EXCLUDED_SCREENING, reason.ifBlank { "Not relevant" })

    suspend fun excludeAtFullText(id: Long, reason: String) =
        papers.setInclusion(id, InclusionStatus.EXCLUDED_FULL_TEXT, reason.ifBlank { "Not relevant" })

    suspend fun include(id: Long) = papers.setInclusion(id, InclusionStatus.INCLUDED, "")

    suspend fun reset(id: Long) = papers.setInclusion(id, InclusionStatus.PENDING, "")

    fun validate(state: PrismaState): List<String> {
        val issues = mutableListOf<String>()
        if (state.identifiedCount - state.duplicatesRemoved != state.screenedTitleAbstract) {
            issues += "Identified minus duplicates does not equal records screened."
        }
        if (state.screenedTitleAbstract - state.excludedScreeningCount != state.fullTextAssessed) {
            issues += "Records screened minus screening exclusions does not equal full-text reports assessed."
        }
        if (state.fullTextAssessed - state.excludedFullTextCount < state.includedCount) {
            issues += "Included studies exceed the full-text reports remaining after exclusions."
        }
        return issues
    }

    fun toMarkdown(state: PrismaState): String = buildString {
        state.flowRows().forEach { (label, value) -> appendLine("- **$label:** $value") }
        if (state.exclusionReasonsMap.isNotEmpty()) {
            appendLine("- **Reasons for exclusion:**")
            state.exclusionReasonsMap.entries.sortedByDescending { it.value }
                .forEach { appendLine("  - ${it.key} (n = ${it.value})") }
        }
    }

    fun templateVariables(state: PrismaState, paperCount: Int): Map<String, String> = mapOf(
        "identified" to state.identifiedCount.toString(),
        "duplicates" to state.duplicatesRemoved.toString(),
        "screened" to state.screenedTitleAbstract.toString(),
        "excluded_screening" to state.excludedScreeningCount.toString(),
        "full_text" to state.fullTextAssessed.toString(),
        "excluded_full_text" to state.excludedFullTextCount.toString(),
        "included" to state.includedCount.toString(),
        "paper_count" to paperCount.toString()
    )
}

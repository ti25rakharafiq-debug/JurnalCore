package com.jurnalcore.slr

import com.jurnalcore.domain.ai.AiOrchestrator
import com.jurnalcore.domain.model.LiteratureMatrixRow
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.parser.CitationFormatter
import com.jurnalcore.parser.TextUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class LiteratureMatrixGenerator(private val ai: AiOrchestrator) {

    suspend fun generate(papers: List<PaperDocument>, enhanceGaps: Boolean = true): List<LiteratureMatrixRow> =
        coroutineScope {
            val gate = Semaphore(4)
            papers.map { paper -> async { gate.withPermit { toRow(paper, enhanceGaps) } } }.awaitAll()
        }

    private suspend fun toRow(paper: PaperDocument, enhanceGaps: Boolean): LiteratureMatrixRow {
        val imrad = paper.imradSections
        val method = listOf(
            imrad.researchType.takeIf { it.isNotBlank() && it != "Not specified" },
            TextUtils.sentences(imrad.methodology).take(2).joinToString(" ").takeIf { it.isNotBlank() }
        ).filterNotNull().joinToString(" — ").ifBlank { "Not specified" }
        val findingsSource = imrad.results.ifBlank { imrad.conclusion }.ifBlank { imrad.abstractText }
        val gap = if (enhanceGaps) ai.extractResearchGap(paper).text else "Not stated"
        return LiteratureMatrixRow(
            paperId = paper.id,
            authorYear = CitationFormatter.authorYearLabel(paper),
            title = paper.title,
            objective = TextUtils.truncate(
                imrad.objectives.ifBlank { TextUtils.sentences(imrad.abstractText).take(1).joinToString(" ") }
                    .ifBlank { "Not stated" },
                350
            ),
            methodAndDesign = TextUtils.truncate(method, 350),
            sampleOrDataset = TextUtils.truncate(findSample(imrad.methodology.ifBlank { imrad.abstractText }), 250),
            keyFindings = TextUtils.truncate(
                TextUtils.sentences(findingsSource).take(2).joinToString(" ").ifBlank { "Not stated" },
                450
            ),
            researchGap = TextUtils.truncate(gap.ifBlank { "Not stated" }, 350)
        )
    }

    private fun findSample(text: String): String =
        TextUtils.sentences(text).firstOrNull { SAMPLE_CUES.containsMatchIn(it) } ?: "Not reported"

    private companion object {
        val SAMPLE_CUES = Regex(
            "(?i)(\\bn\\s*=\\s*\\d+|\\b\\d[\\d,.]*\\s+(participants|respondents|samples?|patients|students|papers|articles|studies|responden|peserta|sampel|records)|" +
                "dataset|data set|population|populasi|sampel|participants|respondents|responden)"
        )
    }
}

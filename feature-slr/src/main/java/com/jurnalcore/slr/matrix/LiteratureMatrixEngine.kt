package com.jurnalcore.slr.matrix

import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.model.ResearchType
import com.jurnalcore.slr.model.SlrStatus
import com.jurnalcore.slr.spi.SlrServices
import com.jurnalcore.slr.util.TextNormalizer
import kotlinx.coroutines.CancellationException

class LiteratureMatrixEngine(
    private val offline: OfflineSynthesizer = OfflineSynthesizer()
) {

    private class Prepared(
        val papers: List<PaperRecord>,
        val rows: List<MatrixRow>,
        val warnings: MutableList<String>
    )

    /** 100% offline, deterministic matrix and synthesis. */
    fun buildOffline(
        papers: List<PaperRecord>,
        sort: MatrixSortOrder = MatrixSortOrder.YEAR_ASC
    ): LiteratureMatrix {
        val prepared = prepare(papers, sort)
        return LiteratureMatrix(
            rows = prepared.rows,
            synthesis = offline.synthesize(prepared.papers),
            warnings = prepared.warnings,
            generatedAt = System.currentTimeMillis()
        )
    }

    /** Matrix with optional online synthesis; falls back to the offline synthesizer on any failure. */
    suspend fun build(
        papers: List<PaperRecord>,
        provider: SynthesisProvider? = SlrServices.synthesisProvider,
        sort: MatrixSortOrder = MatrixSortOrder.YEAR_ASC
    ): LiteratureMatrix {
        val prepared = prepare(papers, sort)
        val synthesis = if (provider != null && prepared.rows.isNotEmpty()) {
            try {
                provider.synthesize(prepared.rows)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                prepared.warnings.add("Online synthesis failed (${e.message ?: e.javaClass.simpleName}); deterministic offline synthesis was used instead.")
                offline.synthesize(prepared.papers)
            }
        } else {
            offline.synthesize(prepared.papers)
        }
        return LiteratureMatrix(prepared.rows, synthesis, prepared.warnings, System.currentTimeMillis())
    }

    private fun prepare(papers: List<PaperRecord>, sort: MatrixSortOrder): Prepared {
        val warnings = ArrayList<String>()
        val usable = papers.filter { it.status != SlrStatus.DUPLICATE && it.status != SlrStatus.REMOVED_OTHER }
        val skipped = papers.size - usable.size
        if (skipped > 0) warnings.add("$skipped duplicate or removed record(s) were left out of the matrix.")
        if (usable.size < RECOMMENDED_MIN_PAPERS) {
            warnings.add("Only ${usable.size} paper(s) selected; a Chapter 2 matrix normally covers at least $RECOMMENDED_MIN_PAPERS.")
        }

        val ordered = when (sort) {
            MatrixSortOrder.AS_GIVEN -> usable
            MatrixSortOrder.YEAR_ASC -> usable.sortedWith(
                compareBy<PaperRecord> { it.year ?: Int.MAX_VALUE }.thenBy { TextNormalizer.firstAuthorKey(it.authors) }
            )
            MatrixSortOrder.YEAR_DESC -> usable.sortedWith(
                compareByDescending<PaperRecord> { it.year ?: Int.MIN_VALUE }.thenBy { TextNormalizer.firstAuthorKey(it.authors) }
            )
            MatrixSortOrder.FIRST_AUTHOR -> usable.sortedWith(
                compareBy<PaperRecord> { TextNormalizer.firstAuthorKey(it.authors) }.thenBy { it.year ?: Int.MAX_VALUE }
            )
        }

        val rows = ordered.mapIndexed { index, p ->
            MatrixRow(
                no = index + 1,
                paperId = p.id,
                authorsYear = authorsYear(p),
                titleSource = titleSource(p),
                objective = p.objective.ifBlank { NOT_REPORTED },
                methodology = methodology(p),
                population = p.population.ifBlank { NOT_REPORTED },
                keyFindings = p.keyFindings.ifBlank { NOT_REPORTED },
                gapLimitations = p.gaps.ifBlank { NOT_REPORTED }
            )
        }

        val sparse = rows.count { r ->
            listOf(r.objective, r.methodology, r.population, r.keyFindings, r.gapLimitations)
                .count { it == NOT_REPORTED } >= 3
        }
        if (sparse > 0) {
            warnings.add("$sparse row(s) have three or more fields without extractable content; review the source PDFs.")
        }

        return Prepared(ordered, rows, warnings)
    }

    companion object {
        const val RECOMMENDED_MIN_PAPERS = 35
        const val NOT_REPORTED = "Not explicitly reported"

        internal fun authorsYear(p: PaperRecord): String {
            val surnames = p.authors.map { TextNormalizer.surnameOf(it) }.filter { it.isNotBlank() }
            val year = p.year?.toString() ?: "n.d."
            return when {
                surnames.isEmpty() -> "Anonymous ($year)"
                surnames.size == 1 -> "${surnames[0]} ($year)"
                surnames.size == 2 -> "${surnames[0]} & ${surnames[1]} ($year)"
                else -> "${surnames[0]} et al. ($year)"
            }
        }

        internal fun titleSource(p: PaperRecord): String = buildString {
            append(p.title.ifBlank { p.fileName })
            val journal = p.journal
            if (!journal.isNullOrBlank()) append(" — ").append(journal)
            val doi = p.doi
            if (!doi.isNullOrBlank()) append(" [doi:").append(doi).append("]")
        }

        internal fun methodology(p: PaperRecord): String {
            val body = p.methodology.ifBlank { "" }
            val label = if (p.researchType == ResearchType.UNKNOWN) "" else p.researchType.label
            return when {
                label.isNotEmpty() && body.isNotEmpty() -> "$label: $body"
                label.isNotEmpty() -> label
                body.isNotEmpty() -> body
                else -> NOT_REPORTED
            }
        }
    }
}

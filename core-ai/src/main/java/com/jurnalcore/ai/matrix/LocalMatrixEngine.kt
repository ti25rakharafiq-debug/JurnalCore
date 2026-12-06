package com.jurnalcore.ai.matrix

import com.jurnalcore.ai.analysis.LocalAnalysisEngine
import com.jurnalcore.ai.model.AiEngine
import com.jurnalcore.ai.model.ImradAnalysis
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.MatrixColumn
import com.jurnalcore.ai.model.MatrixRow
import com.jurnalcore.ai.model.MethodClass
import com.jurnalcore.ai.model.PaperDocument
import com.jurnalcore.ai.retrieval.GroundedAnswerFormatter
import com.jurnalcore.ai.retrieval.RetrievalIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Offline comparison-matrix builder: IMRAD analysis for known columns, BM25 retrieval for custom columns. */
class LocalMatrixEngine(private val analysis: LocalAnalysisEngine) {

    suspend fun buildRow(paper: PaperDocument, columns: List<MatrixColumn>, language: LanguageCode): MatrixRow {
        val needsAnalysis = columns.any { it.key in ANALYSIS_KEYS }
        val a: ImradAnalysis? = if (needsAnalysis) analysis.analyze(paper, language) else null
        return withContext(Dispatchers.Default) {
            val index by lazy(LazyThreadSafetyMode.NONE) { RetrievalIndex.forPapers(listOf(paper)) }
            val cells = LinkedHashMap<String, String>()
            for (c in columns) {
                var value = if (c.key == "author_year") authorYear(paper)
                else if (a != null) fromAnalysis(c.key, a, language)
                else ""
                if (value.isBlank()) value = retrieve(c, index, language)
                cells[c.key] = value.trim().take(600).ifBlank { notReported(language) }
            }
            MatrixRow(paper.id, paper.title, cells, AiEngine.LOCAL)
        }
    }

    private fun fromAnalysis(key: String, a: ImradAnalysis, language: LanguageCode): String = when (key) {
        "objective" -> a.objective.ifBlank { a.researchProblem }
        "method" -> {
            val cls = if (a.methodClass == MethodClass.UNKNOWN) "" else a.methodClass.label(language)
            listOf(cls, a.methodDesign).filter { it.isNotBlank() }.joinToString(" — ")
        }
        "sample_data" -> a.participantsOrData
        "key_findings" -> a.keyFindings.take(2).joinToString(" ")
        "limitations" -> a.limitations.joinToString(" ")
        "research_gap" -> (a.researchGaps + a.futureWork).take(2).joinToString(" ")
        "statistics" -> a.statisticalFindings.take(3).joinToString("; ") { it.statistic + ": " + it.value }
        "instruments" -> a.instruments
        "techniques" -> a.analysisTechniques.joinToString(", ")
        "conclusion" -> a.conclusion
        "keywords" -> a.keywords.joinToString(", ")
        else -> ""
    }

    private fun retrieve(c: MatrixColumn, index: RetrievalIndex, language: LanguageCode): String {
        val query = c.label + " " + c.hint
        val passages = index.search(query, 2)
        if (passages.isEmpty()) return ""
        val excerpts = GroundedAnswerFormatter.extractSentences(query, passages, perPassage = 1, maxTotal = 2)
        val pageLabel = if (language == LanguageCode.INDONESIAN) "hlm." else "p."
        return excerpts.joinToString(" ") { it.text + " (" + pageLabel + " " + it.page + ")" }
    }

    companion object {
        private val ANALYSIS_KEYS = setOf(
            "objective", "method", "sample_data", "key_findings", "limitations", "research_gap",
            "statistics", "instruments", "techniques", "conclusion", "keywords"
        )

        fun authorYear(paper: PaperDocument): String {
            val lasts = paper.authors.map { lastName(it) }.filter { it.isNotBlank() }
            val who = when {
                lasts.isEmpty() -> paper.title.take(40)
                lasts.size == 1 -> lasts[0]
                lasts.size == 2 -> lasts[0] + " & " + lasts[1]
                else -> lasts[0] + " et al."
            }
            return who + " (" + (paper.year?.toString() ?: "n.d.") + ")"
        }

        private fun lastName(name: String): String {
            val s = name.trim()
            return if (s.contains(',')) s.substringBefore(',').trim() else s.split(Regex("\\s+")).last()
        }

        fun notReported(language: LanguageCode): String =
            if (language == LanguageCode.INDONESIAN) "Tidak dilaporkan" else "Not reported"
    }
}

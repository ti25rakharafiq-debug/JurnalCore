package com.jurnalcore.ai.model

enum class AiMode { OFFLINE_ONLY, HYBRID_AUTO, ONLINE_PRIORITY }

enum class AiEngine { LOCAL, GEMINI }

enum class FallbackReason {
    NO_API_KEY,
    NO_NETWORK,
    COOLDOWN,
    RATE_LIMITED,
    SAFETY_BLOCKED,
    TIMEOUT,
    NETWORK_ERROR,
    AUTH_ERROR,
    SERVER_ERROR,
    BAD_RESPONSE,
    UNKNOWN
}

data class AiResult<out T>(
    val value: T,
    val engine: AiEngine,
    val fallbackReason: FallbackReason? = null
) {
    val usedFallback: Boolean get() = fallbackReason != null
}

enum class LanguageCode(val tag: String, val displayName: String) {
    ENGLISH("en", "English"),
    INDONESIAN("id", "Bahasa Indonesia");

    companion object {
        fun fromTag(tag: String?): LanguageCode? {
            if (tag == null) return null
            val t = tag.lowercase()
            return values().firstOrNull { t.startsWith(it.tag) }
        }
    }
}

enum class MethodClass(val en: String, val id: String) {
    QUANTITATIVE("Quantitative", "Kuantitatif"),
    QUALITATIVE("Qualitative", "Kualitatif"),
    MIXED_METHODS("Mixed methods", "Metode campuran"),
    SYSTEMATIC_REVIEW("Systematic / literature review", "Tinjauan pustaka sistematis"),
    EXPERIMENTAL("Experimental", "Eksperimental"),
    SURVEY("Survey", "Survei"),
    CASE_STUDY("Case study", "Studi kasus"),
    THEORETICAL("Theoretical / conceptual", "Teoretis / konseptual"),
    UNKNOWN("Unclassified", "Belum terklasifikasi");

    fun label(language: LanguageCode): String =
        if (language == LanguageCode.INDONESIAN) id else en

    fun satisfies(wanted: MethodClass): Boolean {
        if (this == wanted) return true
        return when (wanted) {
            QUANTITATIVE -> this == EXPERIMENTAL || this == SURVEY
            QUALITATIVE -> this == CASE_STUDY
            else -> false
        }
    }
}

enum class ImradSection(val en: String, val id: String) {
    ABSTRACT("Abstract", "Abstrak"),
    INTRODUCTION("Introduction", "Pendahuluan"),
    METHODS("Methods", "Metodologi"),
    RESULTS("Results", "Hasil"),
    DISCUSSION("Discussion", "Pembahasan"),
    CONCLUSION("Conclusion", "Kesimpulan"),
    REFERENCES("References", "Daftar Pustaka"),
    OTHER("Other", "Lainnya");

    fun label(language: LanguageCode): String =
        if (language == LanguageCode.INDONESIAN) id else en
}

enum class CitationStyle { APA7, IEEE, HARVARD }

data class PaperPage(val number: Int, val text: String)

data class PaperDocument(
    val id: String,
    val title: String,
    val pages: List<PaperPage>,
    val authors: List<String> = emptyList(),
    val year: Int? = null,
    val journal: String? = null,
    val volume: String? = null,
    val issue: String? = null,
    val pageRange: String? = null,
    val doi: String? = null,
    val publisher: String? = null,
    val language: String? = null,
    val abstractText: String? = null,
    val keywords: List<String> = emptyList(),
    val methodHint: MethodClass? = null
) {
    val fullText: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        pages.joinToString("\n\n") { it.text }
    }
}

data class StatisticalFinding(
    val statistic: String,
    val value: String,
    val interpretation: String
)

data class ImradAnalysis(
    val title: String,
    val researchProblem: String,
    val objective: String,
    val introductionSummary: String,
    val methodClass: MethodClass,
    val methodDesign: String,
    val participantsOrData: String,
    val instruments: String,
    val analysisTechniques: List<String>,
    val keyFindings: List<String>,
    val statisticalFindings: List<StatisticalFinding>,
    val discussionSummary: String,
    val implications: List<String>,
    val limitations: List<String>,
    val researchGaps: List<String>,
    val futureWork: List<String>,
    val conclusion: String,
    val keywords: List<String>
)

data class ImradReport(val analysis: ImradAnalysis, val text: String)

data class PaperChunk(
    val paperId: String,
    val paperTitle: String,
    val index: Int,
    val text: String,
    val section: String?,
    val wordPages: List<Int>
) {
    val pageStart: Int get() = wordPages.first()
    val pageEnd: Int get() = wordPages.last()
    val wordCount: Int get() = wordPages.size
}

data class RetrievedPassage(
    val chunk: PaperChunk,
    val score: Double,
    val bm25: Double,
    val cosine: Double,
    val coverage: Double
)

data class Citation(
    val paperId: String,
    val paperTitle: String,
    val pageStart: Int,
    val pageEnd: Int,
    val section: String?
)

data class GroundedAnswer(
    val question: String,
    val answer: String,
    val citations: List<Citation>,
    val passages: List<RetrievedPassage>,
    val foundInPaper: Boolean
)

data class TranscriptRequest(
    val targetLanguage: LanguageCode? = null,
    val sourceLanguage: LanguageCode? = null
)

data class TranscriptResult(
    val cleanedText: String,
    val translatedText: String?,
    val sourceLanguage: LanguageCode?,
    val targetLanguage: LanguageCode?,
    val warnings: List<String>
)

data class MatrixColumn(val key: String, val label: String, val hint: String = label) {
    companion object {
        private val RULES: List<Pair<String, Regex>> = listOf(
            "author_year" to Regex("penulis|author|tahun|year", RegexOption.IGNORE_CASE),
            "objective" to Regex("tujuan|objective|aim|purpose", RegexOption.IGNORE_CASE),
            "techniques" to Regex("teknik|technique|statistical analysis", RegexOption.IGNORE_CASE),
            "instruments" to Regex("instrumen|instrument|kuesioner|questionnaire", RegexOption.IGNORE_CASE),
            "statistics" to Regex("statistik|statistic", RegexOption.IGNORE_CASE),
            "method" to Regex("metode|method|desain|design|pendekatan|approach", RegexOption.IGNORE_CASE),
            "sample_data" to Regex("sampel|sample|data|responden|respondent|participant|partisipan", RegexOption.IGNORE_CASE),
            "key_findings" to Regex("temuan|hasil|finding|result", RegexOption.IGNORE_CASE),
            "limitations" to Regex("keterbatasan|limitation", RegexOption.IGNORE_CASE),
            "research_gap" to Regex("gap|celah|saran|future|kesenjangan", RegexOption.IGNORE_CASE),
            "conclusion" to Regex("kesimpulan|conclusion", RegexOption.IGNORE_CASE),
            "keywords" to Regex("kata kunci|keyword", RegexOption.IGNORE_CASE)
        )

        fun fromLabel(label: String): MatrixColumn {
            val known = RULES.firstOrNull { it.second.containsMatchIn(label) }?.first
            val slug = label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "col" }
            return MatrixColumn(known ?: "x_$slug", label.trim(), label.trim())
        }

        fun fromLabels(labels: List<String>): List<MatrixColumn> {
            val used = HashSet<String>()
            val out = ArrayList<MatrixColumn>()
            for (label in labels) {
                if (label.isBlank()) continue
                var col = fromLabel(label)
                var key = col.key
                var n = 2
                while (!used.add(key)) {
                    key = col.key + "_" + n
                    n++
                }
                col = col.copy(key = key)
                out.add(col)
            }
            return out
        }
    }
}

object DefaultMatrixColumns {
    fun forLanguage(language: LanguageCode): List<MatrixColumn> {
        val id = language == LanguageCode.INDONESIAN
        return listOf(
            MatrixColumn("author_year", if (id) "Penulis (Tahun)" else "Author (Year)", "authors and publication year"),
            MatrixColumn("objective", if (id) "Tujuan Penelitian" else "Research Objective", "research objective aim purpose tujuan"),
            MatrixColumn("method", if (id) "Metode / Desain" else "Method / Design", "research design method approach metode desain pendekatan"),
            MatrixColumn("sample_data", if (id) "Sampel / Data" else "Sample / Data", "participants sample dataset respondents sampel data responden"),
            MatrixColumn("key_findings", if (id) "Temuan Utama" else "Key Findings", "main findings results hasil temuan"),
            MatrixColumn("limitations", if (id) "Keterbatasan" else "Limitations", "limitations limitation keterbatasan"),
            MatrixColumn("research_gap", if (id) "Celah Penelitian" else "Research Gap", "research gap future research celah penelitian saran")
        )
    }
}

data class MatrixRow(
    val paperId: String,
    val title: String,
    val cells: Map<String, String>,
    val engine: AiEngine
)

data class ComparisonMatrix(val columns: List<MatrixColumn>, val rows: List<MatrixRow>)

enum class ScreeningDecision { INCLUDE, EXCLUDE, MAYBE }

data class PrismaCriteria(
    val researchQuestion: String = "",
    val inclusion: List<String> = emptyList(),
    val exclusion: List<String> = emptyList(),
    val minYear: Int? = null,
    val maxYear: Int? = null,
    val methods: Set<MethodClass> = emptySet(),
    val languages: Set<String> = emptySet()
)

data class ScreeningResult(
    val paperId: String,
    val title: String,
    val decision: ScreeningDecision,
    val reasons: List<String>,
    val confidence: Double,
    val engine: AiEngine,
    val isDuplicate: Boolean = false
)

data class PrismaFlow(
    val identified: Int,
    val duplicatesRemoved: Int,
    val screened: Int,
    val excluded: Int,
    val uncertain: Int,
    val included: Int
)

data class PrismaReport(
    val criteria: PrismaCriteria,
    val results: List<ScreeningResult>,
    val flow: PrismaFlow
)

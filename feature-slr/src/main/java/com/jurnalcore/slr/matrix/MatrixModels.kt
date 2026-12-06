package com.jurnalcore.slr.matrix

data class MatrixRow(
    val no: Int,
    val paperId: String,
    val authorsYear: String,
    val titleSource: String,
    val objective: String,
    val methodology: String,
    val population: String,
    val keyFindings: String,
    val gapLimitations: String
)

enum class SynthesisOrigin {
    OFFLINE_DETERMINISTIC,
    ONLINE_GEMINI
}

data class SynthesisNarrative(
    val commonThemes: List<String>,
    val contradictions: List<String>,
    val researchGaps: List<String>,
    val narrative: String,
    val origin: SynthesisOrigin
)

data class LiteratureMatrix(
    val rows: List<MatrixRow>,
    val synthesis: SynthesisNarrative?,
    val warnings: List<String>,
    val generatedAt: Long
)

enum class MatrixSortOrder {
    AS_GIVEN,
    YEAR_ASC,
    YEAR_DESC,
    FIRST_AUTHOR
}

enum class SynthesisLanguage {
    EN,
    ID
}

/** Cross-paper synthesis backed by an online model (adapter over `core-ai`). */
interface SynthesisProvider {
    suspend fun synthesize(rows: List<MatrixRow>): SynthesisNarrative
}

/** Minimal text-generation contract the app implements on top of `core-ai` (Gemini). */
interface GeminiTextClient {
    suspend fun generate(prompt: String): String
}

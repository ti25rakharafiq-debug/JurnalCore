package com.jurnalcore.domain.model

data class LiteratureMatrixRow(
    val paperId: Long,
    val authorYear: String,
    val title: String,
    val objective: String,
    val methodAndDesign: String,
    val sampleOrDataset: String,
    val keyFindings: String,
    val researchGap: String
)

data class PrismaState(
    val identifiedCount: Int = 0,
    val duplicatesRemoved: Int = 0,
    val screenedTitleAbstract: Int = 0,
    val excludedScreeningCount: Int = 0,
    val exclusionReasonsMap: Map<String, Int> = emptyMap(),
    val fullTextAssessed: Int = 0,
    val excludedFullTextCount: Int = 0,
    val includedCount: Int = 0
) {
    fun flowRows(): List<Pair<String, String>> = listOf(
        "Identification: records identified" to identifiedCount.toString(),
        "Identification: duplicates removed" to duplicatesRemoved.toString(),
        "Screening: records screened (title/abstract)" to screenedTitleAbstract.toString(),
        "Screening: records excluded" to excludedScreeningCount.toString(),
        "Eligibility: full-text reports assessed" to fullTextAssessed.toString(),
        "Eligibility: full-text reports excluded" to excludedFullTextCount.toString(),
        "Included: studies included in review" to includedCount.toString()
    )
}

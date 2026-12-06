package com.jurnalcore.slr.model

import java.util.UUID

enum class ResearchType(val label: String) {
    QUANTITATIVE("Quantitative"),
    QUALITATIVE("Qualitative"),
    MIXED("Mixed"),
    SLR("SLR"),
    UNKNOWN("Unclassified")
}

enum class SlrStatus(val label: String) {
    UNSCREENED("Unscreened"),
    DUPLICATE("Duplicate"),
    REMOVED_OTHER("Removed (other reasons)"),
    SCREENING_PASSED("Passed screening"),
    EXCLUDED_SCREENING("Excluded at screening"),
    FULLTEXT_EXCLUDED("Excluded at full-text"),
    INCLUDED("Included")
}

object ExclusionReasons {
    const val WRONG_YEAR = "Wrong year"
    const val NON_EMPIRICAL = "Non-empirical"
    const val IRRELEVANT_POPULATION = "Irrelevant population"
    const val IRRELEVANT_TOPIC = "Irrelevant topic"
    const val WRONG_LANGUAGE = "Wrong language"
    const val NO_FULL_TEXT = "Full text not retrievable"
    const val OTHER = "Other"

    val ALL: List<String> = listOf(
        WRONG_YEAR,
        NON_EMPIRICAL,
        IRRELEVANT_POPULATION,
        IRRELEVANT_TOPIC,
        WRONG_LANGUAGE,
        NO_FULL_TEXT,
        OTHER
    )
}

data class PaperRecord(
    val id: String = UUID.randomUUID().toString(),
    val sha256: String,
    val filePath: String,
    val fileName: String,
    val sourceLabel: String = "Local library",
    val title: String = "",
    val authors: List<String> = emptyList(),
    val year: Int? = null,
    val doi: String? = null,
    val journal: String? = null,
    val abstractText: String = "",
    val keywords: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val researchType: ResearchType = ResearchType.UNKNOWN,
    val objective: String = "",
    val methodology: String = "",
    val population: String = "",
    val keyFindings: String = "",
    val gaps: String = "",
    val hasEmpiricalMethod: Boolean = false,
    val status: SlrStatus = SlrStatus.UNSCREENED,
    val exclusionReason: String? = null,
    val duplicateOf: String? = null,
    val pageCount: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
) {
    val firstAuthor: String
        get() = authors.firstOrNull().orEmpty()
}

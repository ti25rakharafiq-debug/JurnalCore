package com.jurnalcore.domain.model

data class ImradSections(
    val abstractText: String = "",
    val background: String = "",
    val objectives: String = "",
    val methodology: String = "",
    val researchType: String = "",
    val results: String = "",
    val discussion: String = "",
    val conclusion: String = "",
    val limitations: String = ""
)

data class PaperDocument(
    val id: Long = 0L,
    val sha256Hash: String,
    val filePath: String,
    val title: String = "",
    val authors: List<String> = emptyList(),
    val year: Int? = null,
    val journalOrBook: String = "",
    val volume: String = "",
    val issue: String = "",
    val pages: String = "",
    val doi: String = "",
    val rawCleanTranscript: String = "",
    val translatedTranscript: String = "",
    val imradSections: ImradSections = ImradSections(),
    val processingStatus: ProcessingStatus = ProcessingStatus.QUEUED,
    val createdAt: Long = System.currentTimeMillis(),
    val inclusionStatus: InclusionStatus = InclusionStatus.PENDING,
    val exclusionReason: String = ""
)

/** Lightweight projection used by list screens (no transcripts loaded). */
data class PaperSummary(
    val id: Long,
    val title: String,
    val authors: List<String>,
    val year: Int?,
    val journalOrBook: String,
    val doi: String,
    val researchType: String,
    val processingStatus: ProcessingStatus,
    val inclusionStatus: InclusionStatus,
    val exclusionReason: String,
    val createdAt: Long
)

enum class PaperSort { RECENT, YEAR_DESC, YEAR_ASC, AUTHOR_ASC, TITLE_ASC }

data class PaperQuery(
    val text: String = "",
    val sort: PaperSort = PaperSort.RECENT,
    val author: String? = null,
    val methodologyType: String? = null,
    val inclusionStatus: InclusionStatus? = null,
    val yearFrom: Int? = null,
    val yearTo: Int? = null
)

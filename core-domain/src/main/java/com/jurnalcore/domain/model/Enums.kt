package com.jurnalcore.domain.model

enum class ProcessingStatus { QUEUED, EXTRACTING, OCR, PARSING, ENRICHING, COMPLETED, FAILED }

enum class InclusionStatus { PENDING, INCLUDED, EXCLUDED_SCREENING, EXCLUDED_FULL_TEXT }

enum class CitationStyle { APA_7, IEEE, HARVARD, CHICAGO, CUSTOM_THESIS_PRESET }

enum class AiMode { OFFLINE_ONLY, HYBRID_AUTO, ONLINE_PRIORITY }

enum class DuplicateReason { SAME_FILE_HASH, SAME_DOI, SIMILAR_TITLE }

enum class ExportFormat(val extension: String, val mimeType: String) {
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    TXT("txt", "text/plain"),
    MD("md", "text/markdown")
}

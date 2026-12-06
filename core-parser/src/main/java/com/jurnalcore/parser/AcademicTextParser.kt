package com.jurnalcore.parser

import com.jurnalcore.domain.model.ImradSections

data class ParsedPaper(val metadata: PaperMetadata, val imrad: ImradSections)

object AcademicTextParser {
    /** Parse the RAW extracted text (line structure intact); headings are detected line by line. */
    fun parse(rawText: String): ParsedPaper =
        ParsedPaper(MetadataExtractor.extract(rawText), ImradExtractor.extract(rawText))
}

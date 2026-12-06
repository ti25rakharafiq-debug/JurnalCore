package com.jurnalcore.slr.spi

import com.jurnalcore.slr.matrix.SynthesisProvider
import com.jurnalcore.slr.model.PaperRecord
import java.io.File

data class ImradSections(
    val introduction: String = "",
    val methods: String = "",
    val results: String = "",
    val discussion: String = "",
    val conclusion: String = ""
)

data class ParsedPaper(
    val title: String,
    val authors: List<String>,
    val year: Int?,
    val doi: String?,
    val journal: String?,
    val abstractText: String,
    val keywords: List<String>,
    val imrad: ImradSections,
    val textRankSentences: List<String>,
    val pageCount: Int = 0
)

/**
 * Adapter contract implemented by the app on top of `core-parser`
 * (OCR, IMRAD segmentation and TextRank extraction).
 */
interface PaperParser {
    suspend fun needsOcr(file: File): Boolean
    suspend fun runOcr(file: File): String
    suspend fun parse(file: File, ocrText: String?): ParsedPaper
}

/** Optional hook for a full-text search index maintained elsewhere in the app. */
interface PaperIndexer {
    suspend fun index(record: PaperRecord)
}

object SlrServices {
    @Volatile
    var paperParser: PaperParser? = null

    @Volatile
    var synthesisProvider: SynthesisProvider? = null

    @Volatile
    var paperIndexer: PaperIndexer? = null
}

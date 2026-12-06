package com.jurnalcore.parser.model

/**
 * One block of text produced by the PDF / OCR engine, in reading order.
 * Geometry and font values are optional; use 0f / -1f when unknown.
 */
data class ReadingBlock(
    val text: String,
    val page: Int = 1,
    val top: Float = -1f,
    val left: Float = 0f,
    val fontSize: Float = 0f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val pageHeight: Float = 0f
)

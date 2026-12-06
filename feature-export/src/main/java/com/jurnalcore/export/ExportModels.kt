package com.jurnalcore.export

sealed interface Block {
    data class Heading(val level: Int, val text: String) : Block
    data class Paragraph(val text: String) : Block
    data class Bullets(val items: List<String>) : Block
    data class Table(val header: List<String>, val rows: List<List<String>>) : Block

    /** Starts a new page/section with the given orientation. */
    data class SectionBreak(val landscape: Boolean) : Block
}

data class DocStyle(
    val fontFamily: String = "Times New Roman",
    val fontSizePt: Int = 12,
    val lineSpacing: Double = 1.5
)

/** Inline markup: *italic* and **bold**. */
data class ExportDocument(
    val title: String,
    val subtitle: String = "",
    val blocks: List<Block>,
    val style: DocStyle = DocStyle(),
    val landscape: Boolean = false
)

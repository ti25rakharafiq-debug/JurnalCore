package com.jurnalcore.export

import java.io.OutputStream

object TextExporter {
    fun write(doc: ExportDocument, out: OutputStream) {
        val sb = StringBuilder()
        sb.appendLine(doc.title.plain().uppercase())
        sb.appendLine("=".repeat(doc.title.length.coerceIn(3, 80)))
        if (doc.subtitle.isNotBlank()) sb.appendLine(doc.subtitle.plain())
        sb.appendLine()
        for (block in doc.blocks) {
            when (block) {
                is Block.Heading -> {
                    sb.appendLine()
                    sb.appendLine(if (block.level <= 1) block.text.plain().uppercase() else block.text.plain())
                    sb.appendLine()
                }
                is Block.Paragraph -> {
                    sb.appendLine(block.text.plain())
                    sb.appendLine()
                }
                is Block.Bullets -> {
                    block.items.forEach { sb.appendLine("- ${it.plain()}") }
                    sb.appendLine()
                }
                is Block.Table -> {
                    if (block.header.isNotEmpty()) sb.appendLine(block.header.joinToString(" | ") { it.plain() })
                    block.rows.forEach { row -> sb.appendLine(row.joinToString(" | ") { it.plain().replace('\n', ' ') }) }
                    sb.appendLine()
                }
                is Block.SectionBreak -> Unit
            }
        }
        out.write(sb.toString().toByteArray(Charsets.UTF_8))
    }

    private fun String.plain(): String = replace("**", "").replace("*", "")
}

object MarkdownExporter {
    fun write(doc: ExportDocument, out: OutputStream) {
        val sb = StringBuilder()
        sb.appendLine("# ${doc.title}")
        if (doc.subtitle.isNotBlank()) sb.appendLine("_${doc.subtitle}_")
        sb.appendLine()
        for (block in doc.blocks) {
            when (block) {
                is Block.Heading -> {
                    sb.appendLine("${"#".repeat((block.level + 1).coerceIn(2, 6))} ${block.text}")
                    sb.appendLine()
                }
                is Block.Paragraph -> {
                    sb.appendLine(block.text)
                    sb.appendLine()
                }
                is Block.Bullets -> {
                    block.items.forEach { sb.appendLine("- $it") }
                    sb.appendLine()
                }
                is Block.Table -> {
                    val cols = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0, 1)
                    fun cell(value: String) = value.replace("|", "\\|").replace(Regex("\\s*\\n\\s*"), " ")
                    val header = if (block.header.isNotEmpty()) block.header else List(cols) { "" }
                    sb.appendLine("| " + (0 until cols).joinToString(" | ") { cell(header.getOrElse(it) { "" }) } + " |")
                    sb.appendLine("|" + " --- |".repeat(cols))
                    block.rows.forEach { row ->
                        sb.appendLine("| " + (0 until cols).joinToString(" | ") { cell(row.getOrElse(it) { "" }) } + " |")
                    }
                    sb.appendLine()
                }
                is Block.SectionBreak -> Unit
            }
        }
        out.write(sb.toString().toByteArray(Charsets.UTF_8))
    }
}

package com.jurnalcore.slr.matrix

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MatrixExporter {

    val HEADERS: List<String> = listOf(
        "No.",
        "Author(s) & Year",
        "Paper Title & Source",
        "Research Objective",
        "Methodology & Research Design",
        "Population / Sample / Dataset",
        "Key Findings",
        "Research Gap / Limitations"
    )

    fun cells(row: MatrixRow): List<String> = listOf(
        row.no.toString(),
        row.authorsYear,
        row.titleSource,
        row.objective,
        row.methodology,
        row.population,
        row.keyFindings,
        row.gapLimitations
    )

    fun toMarkdown(matrix: LiteratureMatrix): String = buildString {
        append("| ").append(HEADERS.joinToString(" | ")).append(" |\n")
        append("|").append(HEADERS.joinToString("|") { "---" }).append("|\n")
        for (row in matrix.rows) {
            append("| ").append(cells(row).joinToString(" | ") { mdCell(it) }).append(" |\n")
        }
        val s = matrix.synthesis
        if (s != null) {
            append("\n## Synthesis Narrative\n\n")
            if (s.narrative.isNotBlank()) append(s.narrative).append("\n\n")
            appendSection("Common Themes", s.commonThemes)
            appendSection("Contradictions", s.contradictions)
            appendSection("Research Gaps", s.researchGaps)
        }
        if (matrix.warnings.isNotEmpty()) {
            append("\n> Warnings\n")
            matrix.warnings.forEach { append("> - ").append(it).append('\n') }
        }
    }

    fun toCsv(matrix: LiteratureMatrix): String = buildString {
        append(HEADERS.joinToString(",") { csvCell(it) }).append("\r\n")
        for (row in matrix.rows) {
            append(cells(row).joinToString(",") { csvCell(it) }).append("\r\n")
        }
    }

    fun toTsv(matrix: LiteratureMatrix): String = buildString {
        append(HEADERS.joinToString("\t")).append('\n')
        for (row in matrix.rows) {
            append(cells(row).joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') }).append('\n')
        }
    }

    /** Standalone HTML document with the matrix table and synthesis, ready to embed or convert to .docx. */
    fun toHtml(matrix: LiteratureMatrix, title: String = "Literature Review Matrix"): String = buildString {
        append("<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\"><title>").append(html(title)).append("</title>\n")
        append("<style>")
        append("body{font-family:'Times New Roman',serif;font-size:11pt;}")
        append("table{border-collapse:collapse;width:100%;}")
        append("th,td{border:1px solid #000;padding:4px 6px;vertical-align:top;font-size:9pt;}")
        append("th{background:#D9E2F3;text-align:center;}")
        append("</style></head><body>\n")
        append("<h2>").append(html(title)).append("</h2>\n")
        append("<p>Generated ")
            .append(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(matrix.generatedAt)))
            .append(" &mdash; ").append(matrix.rows.size).append(" studies</p>\n")
        append("<table>\n<thead><tr>")
        HEADERS.forEach { append("<th>").append(html(it)).append("</th>") }
        append("</tr></thead>\n<tbody>\n")
        for (row in matrix.rows) {
            append("<tr>")
            cells(row).forEach { append("<td>").append(html(it)).append("</td>") }
            append("</tr>\n")
        }
        append("</tbody></table>\n")
        val s = matrix.synthesis
        if (s != null) {
            append("<h3>Synthesis Narrative</h3>\n")
            s.narrative.split("\n").filter { it.isNotBlank() }.forEach {
                append("<p>").append(html(it)).append("</p>\n")
            }
            htmlList("Common Themes", s.commonThemes)
            htmlList("Contradictions", s.contradictions)
            htmlList("Research Gaps", s.researchGaps)
        }
        append("</body></html>\n")
    }

    private fun StringBuilder.appendSection(title: String, items: List<String>) {
        if (items.isEmpty()) return
        append("### ").append(title).append("\n\n")
        items.forEach { append("- ").append(it).append('\n') }
        append('\n')
    }

    private fun StringBuilder.htmlList(title: String, items: List<String>) {
        if (items.isEmpty()) return
        append("<h4>").append(html(title)).append("</h4>\n<ul>\n")
        items.forEach { append("<li>").append(html(it)).append("</li>\n") }
        append("</ul>\n")
    }

    private fun mdCell(text: String): String =
        text.replace("|", "\\|").replace("\r", " ").replace("\n", " ")

    private fun csvCell(text: String): String = "\"" + text.replace("\"", "\"\"") + "\""

    private fun html(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

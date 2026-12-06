package com.jurnalcore.ai.matrix

import com.jurnalcore.ai.model.ComparisonMatrix

object MatrixRenderer {

    private fun mdCell(s: String): String =
        s.replace("|", "\\|").replace(Regex("\\s*\\n\\s*"), " ").trim()

    fun toMarkdown(matrix: ComparisonMatrix, paperHeader: String = "Paper"): String {
        val sb = StringBuilder()
        val headers = listOf(paperHeader) + matrix.columns.map { it.label }
        sb.append("| ").append(headers.joinToString(" | ") { mdCell(it) }).append(" |\n")
        sb.append("|").append(headers.joinToString("|") { " --- " }).append("|\n")
        for (row in matrix.rows) {
            val cells = listOf(row.title) + matrix.columns.map { row.cells[it.key].orEmpty() }
            sb.append("| ").append(cells.joinToString(" | ") { mdCell(it) }).append(" |\n")
        }
        return sb.toString().trimEnd()
    }

    private fun csvCell(s: String): String {
        val flat = s.replace(Regex("\\s*\\n\\s*"), " ").trim()
        return "\"" + flat.replace("\"", "\"\"") + "\""
    }

    fun toCsv(matrix: ComparisonMatrix, paperHeader: String = "Paper"): String {
        val sb = StringBuilder()
        val headers = listOf(paperHeader) + matrix.columns.map { it.label }
        sb.append(headers.joinToString(",") { csvCell(it) }).append("\r\n")
        for (row in matrix.rows) {
            val cells = listOf(row.title) + matrix.columns.map { row.cells[it.key].orEmpty() }
            sb.append(cells.joinToString(",") { csvCell(it) }).append("\r\n")
        }
        return sb.toString()
    }
}

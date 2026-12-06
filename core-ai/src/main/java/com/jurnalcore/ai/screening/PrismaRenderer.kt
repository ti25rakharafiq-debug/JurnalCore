package com.jurnalcore.ai.screening

import com.jurnalcore.ai.model.AiEngine
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.PrismaReport
import com.jurnalcore.ai.model.ScreeningDecision

object PrismaRenderer {

    fun toText(report: PrismaReport, language: LanguageCode): String {
        val id = language == LanguageCode.INDONESIAN
        val f = report.flow
        val c = report.criteria
        val sb = StringBuilder()

        sb.append(if (id) "LAPORAN SCREENING PRISMA" else "PRISMA SCREENING REPORT").append("\n\n")

        if (c.researchQuestion.isNotBlank()) {
            sb.append(if (id) "Pertanyaan penelitian: " else "Research question: ").append(c.researchQuestion).append('\n')
        }
        if (c.minYear != null || c.maxYear != null) {
            sb.append(if (id) "Rentang tahun: " else "Year range: ")
                .append(c.minYear ?: "…").append(" – ").append(c.maxYear ?: "…").append('\n')
        }
        if (c.methods.isNotEmpty()) {
            sb.append(if (id) "Metode: " else "Methods: ").append(c.methods.joinToString(", ") { it.label(language) }).append('\n')
        }
        if (c.inclusion.isNotEmpty()) {
            sb.append(if (id) "Kriteria inklusi: " else "Inclusion criteria: ").append(c.inclusion.joinToString("; ")).append('\n')
        }
        if (c.exclusion.isNotEmpty()) {
            sb.append(if (id) "Kriteria eksklusi: " else "Exclusion criteria: ").append(c.exclusion.joinToString("; ")).append('\n')
        }

        sb.append('\n').append(if (id) "ALUR PRISMA" else "PRISMA FLOW").append('\n')
        sb.append(if (id) "• Teridentifikasi: " else "• Identified: ").append(f.identified).append('\n')
        sb.append(if (id) "• Duplikat dihapus: " else "• Duplicates removed: ").append(f.duplicatesRemoved).append('\n')
        sb.append(if (id) "• Discreening: " else "• Screened: ").append(f.screened).append('\n')
        sb.append(if (id) "• Dieksklusi: " else "• Excluded: ").append(f.excluded).append('\n')
        sb.append(if (id) "• Perlu tinjauan manual: " else "• Needs manual review: ").append(f.uncertain).append('\n')
        sb.append(if (id) "• Diinklusi: " else "• Included: ").append(f.included).append("\n\n")

        sb.append(if (id) "KEPUTUSAN PER JURNAL" else "DECISIONS PER PAPER").append('\n')
        val order = listOf(ScreeningDecision.INCLUDE, ScreeningDecision.MAYBE, ScreeningDecision.EXCLUDE)
        for (decision in order) {
            for (r in report.results.filter { it.decision == decision }) {
                val tag = when (decision) {
                    ScreeningDecision.INCLUDE -> if (id) "[INKLUSI]" else "[INCLUDE]"
                    ScreeningDecision.MAYBE -> if (id) "[TINJAU MANUAL]" else "[MAYBE]"
                    ScreeningDecision.EXCLUDE -> if (id) "[EKSKLUSI]" else "[EXCLUDE]"
                }
                sb.append(tag).append(' ').append(r.title)
                sb.append(" (").append((r.confidence * 100).toInt()).append("%, ")
                    .append(if (r.engine == AiEngine.GEMINI) "Gemini" else if (id) "lokal" else "local").append(")\n")
                r.reasons.forEach { sb.append("    - ").append(it).append('\n') }
            }
        }
        return sb.toString().trim()
    }
}

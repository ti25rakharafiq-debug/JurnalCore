package com.jurnalcore.parser

import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.model.TemplatePreset
import com.jurnalcore.parser.model.Author
import com.jurnalcore.parser.model.CitationData
import com.jurnalcore.parser.model.InTextKind
import com.jurnalcore.parser.model.SourceType
import com.jurnalcore.parser.model.TemplatePreset as ParserTemplatePreset

object CitationFormatter {

    fun authorYearLabel(paper: PaperDocument): String {
        val authors = paper.authors.mapNotNull { parseAuthor(it) }
        val who = when {
            authors.isEmpty() -> paper.title.take(36).ifBlank { "Unknown" }
            authors.size == 1 -> authors[0].family
            authors.size == 2 -> "${authors[0].family} & ${authors[1].family}"
            else -> "${authors[0].family} et al."
        }
        return "$who (${paper.year ?: "n.d."})"
    }

    fun bibliography(
        papers: List<PaperDocument>,
        style: CitationStyle,
        preset: TemplatePreset
    ): List<String> {
        if (papers.isEmpty()) return emptyList()
        val engine = CitationTemplateEngine()
        val parserPreset = resolvePreset(style, preset)
        val items = papers.mapIndexed { idx, p -> p.toCitationData(idx + 1) }
        val ordered = if (parserPreset.inText.kind == InTextKind.NUMERIC) {
            items.mapIndexed { i, d -> d.copy(index = i + 1) }
        } else {
            items.map { it.copy(index = null) }.sortedWith(
                compareBy<CitationData>(
                    { it.authors.firstOrNull()?.family?.lowercase() ?: it.title.lowercase() },
                    { it.year ?: "" },
                    { it.title.lowercase() }
                )
            )
        }
        return ordered.map { engine.bibliographyEntry(it, parserPreset).markdown }
    }

    private fun resolvePreset(style: CitationStyle, preset: TemplatePreset): ParserTemplatePreset =
        when (style) {
            CitationStyle.APA_7 -> CitationTemplateEngine.APA7
            CitationStyle.IEEE -> CitationTemplateEngine.IEEE
            CitationStyle.HARVARD -> CitationTemplateEngine.HARVARD
            CitationStyle.CHICAGO -> CitationTemplateEngine.CHICAGO
            CitationStyle.CUSTOM_THESIS_PRESET -> {
                val raw = preset.customCitationPattern.trim()
                if (raw.isEmpty()) {
                    CitationTemplateEngine.SKRIPSI_ID
                } else {
                    val mapped = raw
                        .replace("{n}", "{INDEX}")
                        .replace("{authors}", "{AUTHORS}")
                        .replace("{year}", "{YEAR}")
                        .replace("{title}", "{TITLE}")
                        .replace("{journal}", "{JOURNAL}")
                        .replace("{volume}", "{VOL}")
                        .replace("{issue}", "{ISSUE}")
                        .replace("{pages}", "{PAGES}")
                        .replace("{doi}", "{DOI}")
                    ParserTemplatePreset(
                        id = preset.id,
                        name = preset.name,
                        defaultPattern = mapped
                    )
                }
            }
        }

    private fun PaperDocument.toCitationData(index: Int): CitationData = CitationData(
        authors = authors.mapNotNull { parseAuthor(it) },
        year = year?.toString(),
        title = title,
        venue = journalOrBook.takeIf { it.isNotBlank() },
        volume = volume.takeIf { it.isNotBlank() },
        issue = issue.takeIf { it.isNotBlank() },
        pages = pages.takeIf { it.isNotBlank() },
        doi = doi.takeIf { it.isNotBlank() },
        type = SourceType.JOURNAL_ARTICLE,
        index = index
    )

    private fun parseAuthor(raw: String): Author? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        if (s.contains(',')) {
            val family = s.substringBefore(',').trim()
            val given = s.substringAfter(',').trim()
            return if (family.isEmpty()) null else Author(given = given, family = family)
        }
        val parts = s.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when (parts.size) {
            0 -> null
            1 -> Author(given = "", family = parts[0])
            else -> Author(given = parts.dropLast(1).joinToString(" "), family = parts.last())
        }
    }
}

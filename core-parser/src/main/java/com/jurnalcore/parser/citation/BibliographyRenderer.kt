package com.jurnalcore.parser.citation

import com.jurnalcore.parser.model.Author
import com.jurnalcore.parser.model.AuthorFormat
import com.jurnalcore.parser.model.CitationData
import com.jurnalcore.parser.model.InTextKind
import com.jurnalcore.parser.model.InitialsStyle
import com.jurnalcore.parser.model.Markup
import com.jurnalcore.parser.model.NameOrder
import com.jurnalcore.parser.model.PaperLanguage
import com.jurnalcore.parser.model.TemplatePreset

object BibliographyRenderer {

    val BIB_TOKENS: Set<String> = setOf(
        "AUTHORS", "YEAR", "MONTH", "TITLE", "JOURNAL", "VENUE",
        "VOL", "VOLUME", "ISSUE", "PAGES", "DOI", "DOI_RAW",
        "URL", "PUBLISHER", "PLACE", "EDITION", "INDEX"
    )

    fun formatAuthors(authors: List<Author>, hasEtAl: Boolean, fmt: AuthorFormat): String {
        if (authors.isEmpty()) return ""
        val total = authors.size
        val truncate = total >= fmt.etAlThreshold && fmt.etAlShown < total
        val useEllipsis = fmt.ellipsisThreshold > 0 && total > fmt.ellipsisThreshold

        val rendered = when {
            useEllipsis -> {
                val head = authors.take(fmt.ellipsisThreshold - 1).mapIndexed { i, a -> formatOneAuthor(a, i, fmt) }
                val last = formatOneAuthor(authors.last(), total - 1, fmt)
                return head.joinToString(fmt.separator) + fmt.separator + "\u2026 " + last
            }
            truncate -> authors.take(fmt.etAlShown).mapIndexed { i, a -> formatOneAuthor(a, i, fmt) }
            else -> authors.mapIndexed { i, a -> formatOneAuthor(a, i, fmt) }
        }

        if (truncate || hasEtAl) {
            return rendered.joinToString(fmt.separator) + fmt.etAlSeparator + "${Markup.ITALIC_ON}${fmt.etAlText}${Markup.ITALIC_OFF}"
        }
        return when (rendered.size) {
            1 -> rendered[0]
            2 -> rendered[0] + fmt.twoAuthorSeparator + rendered[1]
            else -> rendered.dropLast(1).joinToString(fmt.separator) + fmt.lastSeparator + rendered.last()
        }
    }

    private fun formatOneAuthor(a: Author, index: Int, fmt: AuthorFormat): String {
        val fam = if (fmt.familyUpperCase) a.family.uppercase() else a.family
        if (a.given.isBlank()) return fam
        val givenPart = when (fmt.initials) {
            InitialsStyle.FULL -> a.given
            else -> a.initials(fmt.initials)
        }
        val inverted = when (fmt.order) {
            NameOrder.FAMILY_FIRST -> true
            NameOrder.GIVEN_FIRST -> false
            NameOrder.FIRST_INVERTED -> index == 0
        }
        return if (inverted) "$fam${fmt.familyGivenSeparator}$givenPart" else "$givenPart $fam"
    }

    fun resolve(data: CitationData, preset: TemplatePreset, name: String, mod: String?): String? {
        val raw: String? = when (name) {
            "AUTHORS" -> formatAuthors(data.authors, data.hasEtAl, preset.authorFormat).ifBlank { null }
            "YEAR" -> data.year?.takeIf { it.isNotBlank() }
                ?: if (data.language == PaperLanguage.INDONESIAN) "t.t." else "n.d."
            "MONTH" -> data.month?.takeIf { it.isNotBlank() }
            "TITLE" -> data.title.takeIf { it.isNotBlank() }
            "JOURNAL", "VENUE" -> data.venue?.takeIf { it.isNotBlank() }
            "VOL", "VOLUME" -> data.volume?.takeIf { it.isNotBlank() }
            "ISSUE" -> data.issue?.takeIf { it.isNotBlank() }
            "PAGES" -> data.pages?.takeIf { it.isNotBlank() }
            "DOI_RAW" -> data.doi?.takeIf { it.isNotBlank() }
            "DOI" -> data.doi?.takeIf { it.isNotBlank() }?.let {
                if (it.startsWith("http", ignoreCase = true)) it else "https://doi.org/$it"
            }
            "URL" -> data.url?.takeIf { it.isNotBlank() }
            "PUBLISHER" -> data.publisher?.takeIf { it.isNotBlank() }
            "PLACE" -> data.place?.takeIf { it.isNotBlank() }
            "EDITION" -> data.edition?.takeIf { it.isNotBlank() }
            "INDEX" -> data.index?.toString()
            else -> null
        } ?: return null

        return when (mod?.lowercase()) {
            "upper" -> raw.uppercase()
            "lower" -> raw.lowercase()
            else -> raw
        }
    }

    fun renderMarked(data: CitationData, preset: TemplatePreset): String {
        val pattern = preset.patternFor(data.type)
        return TemplateCompiler.render(pattern, preset.pageDash) { name, mod ->
            resolve(data, preset, name, mod)
        }
    }

    fun inTextMarked(data: CitationData, preset: TemplatePreset, narrative: Boolean = false): String {
        val fmt = preset.inText
        if (fmt.kind == InTextKind.NUMERIC) {
            val n = data.index ?: 1
            return "${fmt.open}$n${fmt.close}"
        }
        val year = data.year?.takeIf { it.isNotBlank() }
            ?: if (data.language == PaperLanguage.INDONESIAN) "t.t." else "n.d."
        val authors = data.authors
        val who = when {
            authors.isEmpty() -> data.title.split(' ').take(3).joinToString(" ").ifBlank { "Anonymous" }
            authors.size >= fmt.etAlFrom || data.hasEtAl -> "${authors[0].family} ${fmt.etAlText}"
            authors.size == 1 -> authors[0].family
            authors.size == 2 -> {
                val joiner = if (narrative) fmt.narrativeJoiner else fmt.twoAuthorJoiner
                "${authors[0].family}$joiner${authors[1].family}"
            }
            else -> "${authors[0].family} ${fmt.etAlText}"
        }
        return if (narrative) {
            "$who ${fmt.open}$year${fmt.close}"
        } else {
            "${fmt.open}$who${fmt.yearSeparator}$year${fmt.close}"
        }
    }
}

package com.jurnalcore.parser

import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.model.TemplatePreset

data class AuthorName(val family: String, val given: String) {
    val initials: String
        get() = given.split(Regex("[\\s.\\-]+")).filter { it.isNotBlank() }
            .joinToString(" ") { it.first().uppercase() + "." }

    val familyInitials: String get() = if (given.isBlank()) family else "$family, $initials"
    val initialsFamily: String get() = if (given.isBlank()) family else "$initials $family"
    val givenFamily: String get() = if (given.isBlank()) family else "$given $family"

    companion object {
        private val PARTICLES = setOf("van", "de", "der", "den", "von", "bin", "binti", "al", "el", "da", "di", "la", "le")

        fun parse(raw: String): AuthorName {
            val name = raw.trim().replace(Regex("\\s+"), " ")
            if (name.contains(",")) {
                return AuthorName(name.substringBefore(",").trim(), name.substringAfter(",").trim())
            }
            val tokens = name.split(" ")
            if (tokens.size == 1) return AuthorName(tokens[0], "")
            var familyStart = tokens.lastIndex
            while (familyStart > 1 && tokens[familyStart - 1].lowercase() in PARTICLES) familyStart--
            return AuthorName(
                tokens.subList(familyStart, tokens.size).joinToString(" "),
                tokens.subList(0, familyStart).joinToString(" ")
            )
        }
    }
}

object CitationFormatter {
    // '*' is reserved as the inline italic marker understood by the exporters.
    private fun String.safe(): String = replace('*', '∗').trim()
    private fun em(text: String): String = "*${text.safe()}*"
    private fun names(paper: PaperDocument): List<AuthorName> = paper.authors.map { AuthorName.parse(it.safe()) }
    private fun year(paper: PaperDocument): String = paper.year?.toString() ?: "n.d."
    private fun String.period(): String = if (endsWith(".") || endsWith("?") || endsWith("!")) this else "$this."
    private fun doiUrl(paper: PaperDocument): String = if (paper.doi.isBlank()) "" else "https://doi.org/${paper.doi}"

    fun authorYearLabel(paper: PaperDocument): String {
        val n = names(paper)
        val label = when (n.size) {
            0 -> "Anon."
            1 -> n[0].family
            2 -> "${n[0].family} & ${n[1].family}"
            else -> "${n[0].family} et al."
        }
        return "$label (${year(paper)})"
    }

    fun inText(paper: PaperDocument, style: CitationStyle, number: Int = 1): String {
        val n = names(paper)
        return when (style) {
            CitationStyle.IEEE -> "[$number]"
            CitationStyle.HARVARD, CitationStyle.CHICAGO -> {
                val sep = if (style == CitationStyle.HARVARD) ", " else " "
                val who = when {
                    n.isEmpty() -> "Anon."
                    n.size == 1 -> n[0].family
                    n.size == 2 -> "${n[0].family} and ${n[1].family}"
                    n.size == 3 -> "${n[0].family}, ${n[1].family} and ${n[2].family}"
                    else -> "${n[0].family} et al."
                }
                "($who$sep${year(paper)})"
            }
            else -> {
                val who = when {
                    n.isEmpty() -> "Anon."
                    n.size == 1 -> n[0].family
                    n.size == 2 -> "${n[0].family} & ${n[1].family}"
                    else -> "${n[0].family} et al."
                }
                "($who, ${year(paper)})"
            }
        }
    }

    fun format(paper: PaperDocument, style: CitationStyle, number: Int = 1, preset: TemplatePreset? = null): String =
        when (style) {
            CitationStyle.APA_7 -> apa(paper)
            CitationStyle.IEEE -> ieee(paper, number)
            CitationStyle.HARVARD -> harvard(paper)
            CitationStyle.CHICAGO -> chicago(paper)
            CitationStyle.CUSTOM_THESIS_PRESET ->
                if (preset != null && preset.customCitationPattern.isNotBlank()) custom(paper, number, preset.customCitationPattern)
                else apa(paper)
        }

    fun bibliography(papers: List<PaperDocument>, style: CitationStyle, preset: TemplatePreset? = null): List<String> =
        if (style == CitationStyle.IEEE) {
            papers.mapIndexed { i, p -> format(p, style, i + 1, preset) }
        } else {
            papers.sortedWith(compareBy({ names(it).firstOrNull()?.family?.lowercase() ?: "~" }, { it.year ?: 0 }))
                .map { format(it, style, 1, preset) }
        }

    private fun apa(p: PaperDocument): String {
        val n = names(p).map { it.familyInitials }
        val authors = when {
            n.isEmpty() -> ""
            n.size == 1 -> n[0]
            n.size <= 20 -> n.dropLast(1).joinToString(", ") + ", & " + n.last()
            else -> n.take(19).joinToString(", ") + ", . . . " + n.last()
        }
        val sb = StringBuilder()
        if (authors.isNotBlank()) sb.append(authors.period()).append(' ')
        sb.append('(').append(year(p)).append("). ")
        sb.append(p.title.safe().period()).append(' ')
        if (p.journalOrBook.isNotBlank()) {
            sb.append(em(p.journalOrBook))
            if (p.volume.isNotBlank()) {
                sb.append(", ").append(em(p.volume))
                if (p.issue.isNotBlank()) sb.append('(').append(p.issue).append(')')
            }
            if (p.pages.isNotBlank()) sb.append(", ").append(p.pages)
            sb.append(". ")
        }
        sb.append(doiUrl(p))
        return sb.toString().trim()
    }

    private fun ieee(p: PaperDocument, number: Int): String {
        val n = names(p).map { it.initialsFamily }
        val authors = when {
            n.isEmpty() -> ""
            n.size == 1 -> n[0]
            n.size == 2 -> "${n[0]} and ${n[1]}"
            n.size <= 6 -> n.dropLast(1).joinToString(", ") + ", and " + n.last()
            else -> n[0] + " et al."
        }
        val tail = listOfNotNull(
            p.journalOrBook.takeIf { it.isNotBlank() }?.let { em(it) },
            p.volume.takeIf { it.isNotBlank() }?.let { "vol. $it" },
            p.issue.takeIf { it.isNotBlank() }?.let { "no. $it" },
            p.pages.takeIf { it.isNotBlank() }?.let { "pp. $it" },
            year(p)
        ).joinToString(", ")
        val sb = StringBuilder("[$number] ")
        if (authors.isNotBlank()) sb.append(authors).append(", ")
        sb.append('"').append(p.title.safe()).append(",\" ").append(tail)
        if (p.doi.isNotBlank()) sb.append(", doi: ").append(p.doi)
        sb.append('.')
        return sb.toString()
    }

    private fun harvard(p: PaperDocument): String {
        val n = names(p).map { it.familyInitials }
        val authors = when {
            n.isEmpty() -> ""
            n.size == 1 -> n[0]
            n.size <= 3 -> n.dropLast(1).joinToString(", ") + " and " + n.last()
            else -> n[0] + " et al."
        }
        val sb = StringBuilder()
        if (authors.isNotBlank()) sb.append(authors).append(' ')
        sb.append('(').append(year(p)).append(") '").append(p.title.safe()).append("'")
        if (p.journalOrBook.isNotBlank()) {
            sb.append(", ").append(em(p.journalOrBook))
            if (p.volume.isNotBlank()) {
                sb.append(", ").append(p.volume)
                if (p.issue.isNotBlank()) sb.append('(').append(p.issue).append(')')
            }
            if (p.pages.isNotBlank()) sb.append(", pp. ").append(p.pages)
        }
        sb.append('.')
        if (p.doi.isNotBlank()) sb.append(" doi:").append(p.doi)
        return sb.toString()
    }

    private fun chicago(p: PaperDocument): String {
        val n = names(p)
        val authors = when {
            n.isEmpty() -> ""
            n.size == 1 -> n[0].let { if (it.given.isBlank()) it.family else "${it.family}, ${it.given}" }
            n.size <= 10 -> {
                val first = n[0].let { if (it.given.isBlank()) it.family else "${it.family}, ${it.given}" }
                val rest = n.drop(1).map { it.givenFamily }
                if (rest.size == 1) "$first, and ${rest[0]}"
                else first + ", " + rest.dropLast(1).joinToString(", ") + ", and " + rest.last()
            }
            else -> n.take(7).joinToString(", ") { it.givenFamily } + ", et al"
        }
        val sb = StringBuilder()
        if (authors.isNotBlank()) sb.append(authors.period()).append(' ')
        sb.append(year(p)).append(". \"").append(p.title.safe().period()).append("\" ")
        if (p.journalOrBook.isNotBlank()) {
            sb.append(em(p.journalOrBook))
            if (p.volume.isNotBlank()) sb.append(' ').append(p.volume)
            if (p.issue.isNotBlank()) sb.append(" (").append(p.issue).append(')')
            if (p.pages.isNotBlank()) sb.append(": ").append(p.pages)
            sb.append(". ")
        }
        sb.append(doiUrl(p))
        return sb.toString().trim()
    }

    private fun custom(p: PaperDocument, number: Int, pattern: String): String {
        val values = mapOf(
            "{n}" to number.toString(),
            "{authors}" to names(p).joinToString(", ") { it.familyInitials },
            "{year}" to year(p),
            "{title}" to p.title.safe(),
            "{journal}" to p.journalOrBook.safe(),
            "{volume}" to p.volume,
            "{issue}" to p.issue,
            "{pages}" to p.pages,
            "{doi}" to p.doi
        )
        var out = pattern
        for ((token, value) in values) out = out.replace(token, value)
        return out.replace(Regex("\\s+"), " ").trim()
    }
}

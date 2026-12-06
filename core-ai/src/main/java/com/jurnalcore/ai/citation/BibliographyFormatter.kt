package com.jurnalcore.ai.citation

import com.jurnalcore.ai.model.CitationStyle
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.PaperDocument
import java.util.Locale

/** Deterministic reference-list formatter (APA 7, IEEE, Harvard). Works fully offline. */
object BibliographyFormatter {

    private data class Name(val last: String, val given: String)

    private fun parse(raw: String): Name {
        val s = raw.trim()
        if (s.contains(',')) {
            return Name(s.substringBefore(',').trim(), s.substringAfter(',').trim())
        }
        val parts = s.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return when (parts.size) {
            0 -> Name("", "")
            1 -> Name(parts[0], "")
            else -> Name(parts.last(), parts.dropLast(1).joinToString(" "))
        }
    }

    private fun initials(given: String): String =
        given.split(Regex("[\\s.\\-]+")).filter { it.isNotEmpty() }
            .joinToString(" ") { it.first().uppercaseChar() + "." }

    private fun sentence(s: String): String {
        val t = s.trim()
        if (t.isEmpty()) return t
        return if (t.last() in ".?!") t else "$t."
    }

    private fun doiOf(paper: PaperDocument): String? =
        paper.doi?.trim()?.removePrefix("[https://doi.org/](https://doi.org/)")?.removePrefix("[http://dx.doi.org/](http://dx.doi.org/)")
            ?.removePrefix("doi:")?.trim()?.takeIf { it.isNotEmpty() }

    private fun apaAuthors(names: List<Name>): String {
        val fmt = names.map { if (it.given.isBlank()) it.last else it.last + ", " + initials(it.given) }
        return when {
            fmt.isEmpty() -> ""
            fmt.size == 1 -> fmt[0]
            fmt.size <= 20 -> fmt.dropLast(1).joinToString(", ") + ", & " + fmt.last()
            else -> fmt.take(19).joinToString(", ") + ", ... " + fmt.last()
        }
    }

    private fun apa(p: PaperDocument): String {
        val names = p.authors.map { parse(it) }.filter { it.last.isNotBlank() }
        val authors = apaAuthors(names)
        val year = p.year?.toString() ?: "n.d."
        val sb = StringBuilder()
        if (authors.isNotEmpty()) {
            sb.append(authors).append(" (").append(year).append("). ").append(sentence(p.title))
        } else {
            sb.append(sentence(p.title)).append(" (").append(year).append(").")
        }
        val source = StringBuilder()
        p.journal?.takeIf { it.isNotBlank() }?.let { source.append(it.trim()) }
        p.volume?.takeIf { it.isNotBlank() }?.let {
            if (source.isNotEmpty()) source.append(", ")
            source.append(it.trim())
            p.issue?.takeIf { i -> i.isNotBlank() }?.let { i -> source.append("(").append(i.trim()).append(")") }
        }
        p.pageRange?.takeIf { it.isNotBlank() }?.let {
            if (source.isNotEmpty()) source.append(", ")
            source.append(it.trim())
        }
        if (source.isNotEmpty()) sb.append(' ').append(sentence(source.toString()))
        else p.publisher?.takeIf { it.isNotBlank() }?.let { sb.append(' ').append(sentence(it)) }
        doiOf(p)?.let { sb.append(" [https://doi.org/](https://doi.org/)").append(it) }
        return sb.toString().trim()
    }

    private fun ieee(p: PaperDocument, n: Int): String {
        val names = p.authors.map { parse(it) }.filter { it.last.isNotBlank() }
        val fmt = names.map { if (it.given.isBlank()) it.last else initials(it.given) + " " + it.last }
        val authors = when {
            fmt.isEmpty() -> ""
            fmt.size == 1 -> fmt[0]
            fmt.size == 2 -> fmt[0] + " and " + fmt[1]
            fmt.size <= 6 -> fmt.dropLast(1).joinToString(", ") + ", and " + fmt.last()
            else -> fmt[0] + " et al."
        }
        val tail = ArrayList<String>()
        p.journal?.takeIf { it.isNotBlank() }?.let { tail.add(it.trim()) }
        p.volume?.takeIf { it.isNotBlank() }?.let { tail.add("vol. " + it.trim()) }
        p.issue?.takeIf { it.isNotBlank() }?.let { tail.add("no. " + it.trim()) }
        p.pageRange?.takeIf { it.isNotBlank() }?.let { tail.add("pp. " + it.trim()) }
        p.year?.let { tail.add(it.toString()) }
        doiOf(p)?.let { tail.add("doi: $it") }
        val sb = StringBuilder("[").append(n).append("] ")
        if (authors.isNotEmpty()) sb.append(authors).append(", ")
        sb.append("\"").append(p.title.trim().trimEnd('.', ',')).append(",\"")
        if (tail.isNotEmpty()) sb.append(' ').append(tail.joinToString(", "))
        sb.append('.')
        return sb.toString()
    }

    private fun harvard(p: PaperDocument): String {
        val names = p.authors.map { parse(it) }.filter { it.last.isNotBlank() }
        val fmt = names.map { if (it.given.isBlank()) it.last else it.last + ", " + initials(it.given) }
        val authors = when {
            fmt.isEmpty() -> ""
            fmt.size == 1 -> fmt[0]
            fmt.size == 2 -> fmt[0] + " and " + fmt[1]
            fmt.size == 3 -> fmt[0] + ", " + fmt[1] + " and " + fmt[2]
            else -> fmt[0] + " et al."
        }
        val year = p.year?.toString() ?: "n.d."
        val sb = StringBuilder()
        if (authors.isNotEmpty()) sb.append(authors).append(' ')
        sb.append("(").append(year).append(") '").append(p.title.trim().trimEnd('.', ',')).append("'")
        val tail = StringBuilder()
        p.journal?.takeIf { it.isNotBlank() }?.let { tail.append(it.trim()) }
        p.volume?.takeIf { it.isNotBlank() }?.let {
            if (tail.isNotEmpty()) tail.append(", ")
            tail.append(it.trim())
            p.issue?.takeIf { i -> i.isNotBlank() }?.let { i -> tail.append("(").append(i.trim()).append(")") }
        }
        p.pageRange?.takeIf { it.isNotBlank() }?.let {
            if (tail.isNotEmpty()) tail.append(", ")
            tail.append("pp. ").append(it.trim())
        }
        if (tail.isNotEmpty()) sb.append(", ").append(tail)
        sb.append('.')
        doiOf(p)?.let { sb.append(" doi:").append(it) }
        return sb.toString()
    }

    private fun sortKey(p: PaperDocument): String {
        val first = p.authors.firstOrNull()?.let { parse(it).last } ?: p.title
        return first.lowercase(Locale.ROOT) + "|" + (p.year ?: 0) + "|" + p.title.lowercase(Locale.ROOT)
    }

    fun format(papers: List<PaperDocument>, style: CitationStyle = CitationStyle.APA7): List<String> =
        when (style) {
            CitationStyle.APA7 -> papers.sortedBy { sortKey(it) }.map { apa(it) }
            CitationStyle.HARVARD -> papers.sortedBy { sortKey(it) }.map { harvard(it) }
            CitationStyle.IEEE -> papers.mapIndexed { i, p -> ieee(p, i + 1) }
        }

    fun render(
        papers: List<PaperDocument>,
        style: CitationStyle = CitationStyle.APA7,
        language: LanguageCode = LanguageCode.INDONESIAN
    ): String {
        val header = if (language == LanguageCode.INDONESIAN) "DAFTAR PUSTAKA" else "REFERENCES"
        if (papers.isEmpty()) return header
        return header + "\n\n" + format(papers, style).joinToString("\n\n")
    }
}

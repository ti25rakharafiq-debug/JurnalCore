package com.jurnalcore.parser

data class PaperMetadata(
    val title: String = "",
    val authors: List<String> = emptyList(),
    val year: Int? = null,
    val journalOrBook: String = "",
    val volume: String = "",
    val issue: String = "",
    val pages: String = "",
    val doi: String = ""
)

object DoiNormalizer {
    fun normalize(raw: String): String =
        raw.trim()
            .removePrefix("https://doi.org/")
            .removePrefix("http://doi.org/")
            .removePrefix("https://dx.doi.org/")
            .removePrefix("doi:")
            .trim()
            .trimEnd('.', ',', ';', ')', ']')
            .lowercase()
}

object MetadataExtractor {
    private val DOI = Regex("\\b(10\\.\\d{4,9}/[^\\s\"<>]+)", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("\\b(19[5-9]\\d|20[0-4]\\d)\\b")
    private val YEAR_HINT = Regex("(?i)(©|copyright|published|diterbitkan|vol\\.|volume|received|accepted|diterima)")
    private val NOISE = Regex(
        "(?i)^(https?://|www\\.|doi\\b|issn|e-issn|p-issn|vol\\.?\\b|volume\\b|journal homepage|contents lists|" +
            "available online|received|accepted|©|copyright|article info|research article|original article|" +
            "jurnal\\b|journal of\\b|proceedings|page \\d+|abstract|abstrak)"
    )
    private val JOURNAL = Regex("(?i)\\b(journal|jurnal|proceedings|conference|transactions|review|letters|annals|bulletin)\\b")
    private val VOLUME = Regex("(?i)\\bvol(?:ume|\\.)?\\s*(\\d+)")
    private val ISSUE = Regex("(?i)\\b(?:no|issue|nomor|number)\\.?\\s*(\\d+)")
    private val PAGES = Regex("(?i)\\b(?:pp?\\.?|pages?|hal(?:aman)?\\.?)\\s*(\\d+)\\s*[-–—]\\s*(\\d+)")
    private val NAME_SPLIT = Regex("\\s*(?:,|;|&|\\band\\b|\\bdan\\b)\\s*", RegexOption.IGNORE_CASE)
    private val NAME_JUNK = Regex("[\\d*†‡§¶⁰¹²³⁴⁵⁶⁷⁸⁹]+")
    private val NAME_WORD = Regex("^(\\p{Lu}[\\p{L}'’.-]*|\\p{Lu}\\.|van|de|der|den|von|bin|binti|al|el|da|di|la|le)$")

    fun extract(raw: String): PaperMetadata {
        val head = raw.take(10000)
        val lines = head.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val doi = DOI.find(head)?.groupValues?.get(1)?.let { DoiNormalizer.normalize(it) }.orEmpty()
        val year = findYear(lines, head)
        val titleIndex = findTitleIndex(lines)
        val title = if (titleIndex >= 0) buildTitle(lines, titleIndex) else ""
        val titleLineCount = if (title.isEmpty()) 0 else countTitleLines(lines, titleIndex)
        val authors = findAuthors(lines, if (titleIndex >= 0) titleIndex + titleLineCount else 0)
        val journalLine = lines.take(25).firstOrNull {
            JOURNAL.containsMatchIn(it) && it.length <= 120 && !it.equals(title, ignoreCase = true) &&
                !it.contains(title.take(20), ignoreCase = true)
        }.orEmpty()
        val journal = journalLine.substringBefore(",").replace(Regex("\\s+\\d.*$"), "").trim()
        val volume = VOLUME.find(head)?.groupValues?.get(1).orEmpty()
        val issue = ISSUE.find(head)?.groupValues?.get(1).orEmpty()
        val pages = PAGES.find(head)?.let { "${it.groupValues[1]}-${it.groupValues[2]}" }.orEmpty()
        return PaperMetadata(title, authors, year, journal, volume, issue, pages, doi)
    }

    private fun findYear(lines: List<String>, head: String): Int? {
        lines.take(40).firstOrNull { YEAR_HINT.containsMatchIn(it) && YEAR.containsMatchIn(it) }?.let {
            return YEAR.find(it)?.value?.toInt()
        }
        return YEAR.find(head.take(2000))?.value?.toInt()
    }

    private fun candidate(line: String): Boolean =
        !NOISE.containsMatchIn(line) && line.length >= 12 && line.split(" ").size >= 3 && !DOI.containsMatchIn(line)

    private fun findTitleIndex(lines: List<String>): Int =
        lines.take(15).indexOfFirst { candidate(it) && !isAuthorLine(it) }

    private fun buildTitle(lines: List<String>, index: Int): String {
        val sb = StringBuilder(lines[index])
        var used = 0
        while (used < 2 && index + used + 1 < lines.size) {
            val next = lines[index + used + 1]
            val prev = lines[index + used]
            if (prev.length >= 40 && !prev.endsWith(".") && next.length >= 8 && candidate(next) && !isAuthorLine(next)) {
                sb.append(' ').append(next)
                used++
            } else {
                break
            }
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    private fun countTitleLines(lines: List<String>, index: Int): Int {
        var count = 1
        while (count < 3 && index + count < lines.size) {
            val prev = lines[index + count - 1]
            val next = lines[index + count]
            if (prev.length >= 40 && !prev.endsWith(".") && next.length >= 8 && candidate(next) && !isAuthorLine(next)) count++
            else break
        }
        return count
    }

    private fun isAuthorLine(line: String): Boolean {
        if (line.length > 200) return false
        val cleaned = NAME_JUNK.replace(line, "")
        val parts = cleaned.split(NAME_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false
        if (parts.size == 1 && !line.contains(Regex("[*†‡\\d]"))) {
            val words = parts[0].split(" ")
            return words.size in 2..4 && words.all { NAME_WORD.matches(it) }
        }
        return parts.all { part ->
            val words = part.split(" ").filter { it.isNotEmpty() }
            words.size in 2..5 && words.all { NAME_WORD.matches(it) }
        }
    }

    private fun findAuthors(lines: List<String>, from: Int): List<String> {
        for (i in from until minOf(lines.size, from + 6)) {
            val line = lines[i]
            if (NOISE.containsMatchIn(line) || !isAuthorLine(line)) continue
            return NAME_JUNK.replace(line, "")
                .split(NAME_SPLIT)
                .map { it.trim() }
                .filter { it.length >= 3 && it.contains(" ") }
        }
        return emptyList()
    }
}

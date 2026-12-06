package com.jurnalcore.parser.academic

import com.jurnalcore.parser.model.CitationData
import com.jurnalcore.parser.model.PaperLanguage
import com.jurnalcore.parser.model.SourceType
import com.jurnalcore.parser.text.TextUtils
import com.jurnalcore.parser.text.TranscriptBuilder
import com.jurnalcore.parser.text.TranscriptParagraph

enum class RefField {
    INDEX, AUTHORS, MONTH, YEAR, TITLE, VENUE, VOLUME, ISSUE, PAGES, DOI_URL, DOI_RAW, URL, PUBLISHER, PLACE
}

data class FieldSpan(val field: RefField, val start: Int, val end: Int)
data class StyleSpan(val bold: Boolean, val start: Int, val end: Int)

data class ReferenceAnalysis(
    val plain: String,
    val spans: List<FieldSpan>,
    val styles: List<StyleSpan>,
    val data: CitationData,
    val type: SourceType,
    val authorsText: String,
    val pageDash: String,
    val warnings: List<String>
)

object ReferenceParser {

    val DOI_RE = Regex("""\b10\.\d{4,9}/[-._;()/:A-Z0-9]+""", RegexOption.IGNORE_CASE)

    private val INDEX_RE = Regex("""^\s*(?:\[(\d{1,3})\]|\((\d{1,3})\)|(\d{1,3})[.)])\s+(?=\S)""")
    private val DOI_PREFIX = Regex("""(?i)https?://(?:dx\.)?doi\.org/$""")
    private val URL_RE = Regex("""(?i)https?://[^\s]+""")
    private val YEAR_RE = Regex("""(?<![\d])((?:19|20)\d{2}[a-z]?)(?![\d])""")
    private val ND_RE = Regex("""(?i)\((n\.d\.|t\.t\.|tanpa tahun)\)""")
    private val MONTH_RE = Regex(
        """(?i)\b((?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec|januari|februari|maret|mei|juni|juli|agustus|oktober|desember|january|february|march|june|july|august|september|october|november|december)[a-z]*\.?)\s+$"""
    )
    private val VI_RE = Regex("""(?<![\d.])(\d{1,4})\s?\((\d{1,4}(?:[-\u2013]\d{1,4})?)\)""")
    private val VOL_KW = Regex("""(?i)\bvol(?:ume|\.)?\s*(\d{1,4})""")
    private val ISSUE_KW = Regex("""(?i)\b(?:no|nomor|issue|number)\.?\s*(\d{1,4}(?:\s*[-\u2013]\s*\d{1,4})?)""")
    private val PAGES_RE = Regex("""(?<![\d.\w])(\d{1,6})\s*([-\u2013\u2014])\s*(\d{1,6})(?![\d\w])""")
    private val TRAIL_KW = Regex("""(?i)[\s,.;:|(]*\b(?:vol(?:ume)?|no|nomor|issue|pp?|hlm|hal(?:aman)?|pages?)\b\.?[\s,.;:|(]*$""")
    private val TRAIL_PUNCT = Regex("""[\s,.;:|(]+$""")
    private val LEAD_IN = Regex("""(?i)^(?:in|dalam)\s*:?\s+""")
    private val VENUE_KW = Regex(
        """(?i)\b(?:jurnal|journal|proceedings?|prosiding|conference|konferensi|symposium|simposium|seminar|transactions|bulletin|buletin|annals|magazine|majalah|review|letters)\b"""
    )
    private val CONF_KW = Regex("""(?i)\b(?:proceedings?|prosiding|conference|konferensi|symposium|simposium|seminar)\b""")
    private val THESIS_KW = Regex("""(?i)\b(?:skripsi|thesis|tesis|disertasi|dissertation|unpublished)\b""")
    private val PLACE_PUB = Regex("""^(\p{Lu}[\p{L} .,'\u2019\-]{1,40}):\s*(.+)$""")
    private val EDITION_RE = Regex("""(?i)\(?(\d{1,2})(?:st|nd|rd|th)?\s+ed(?:ition|\.)?\)?""")
    private val SINGLE_CAP_END = Regex("""(?:^|[\s,])\p{Lu}$""")

    private const val FAM = """(?:(?:van|von|de|der|den|del|di|da|du|la|le|bin|binti|al|el|dos|das|ter|ten)\s+)*\p{Lu}[\p{L}'\u2019\-]+"""
    private const val INI = """(?:\p{Lu}(?:\.|(?!\p{Ll}))[\s\-]?){1,4}"""
    private const val AUTH_ONE = "(?:" + FAM + ",?\\s+" + INI + "|" + INI + "\\s?" + FAM + ")"
    private val AUTH_PREFIX = Regex(
        "^" + AUTH_ONE + "(?:(?:,\\s*(?:and|AND|&|dan)\\s+|,\\s*|\\s*;\\s*|\\s+(?:and|AND|&|dan)\\s+)" + AUTH_ONE + ")*" +
            "(?:,?\\s+et\\s+al\\.?)?"
    )

    fun cleanDoi(raw: String): String {
        var d = raw.trimEnd('.', ',', ';', ':', ']', '>', '"', '\'')
        while (d.endsWith(")") && d.count { it == ')' } > d.count { it == '(' }) {
            d = d.dropLast(1).trimEnd('.', ',', ';', ':')
        }
        return d
    }

    private fun pairToggle(s: String, marker: String, on: Char, off: Char): String {
        val idx = ArrayList<Int>()
        var i = s.indexOf(marker)
        while (i >= 0) {
            idx.add(i)
            i = s.indexOf(marker, i + marker.length)
        }
        if (idx.size < 2 || idx.size % 2 != 0) return s
        val sb = StringBuilder()
        var last = 0
        for ((k, pos) in idx.withIndex()) {
            sb.append(s, last, pos)
            sb.append(if (k % 2 == 0) on else off)
            last = pos + marker.length
        }
        sb.append(s, last, s.length)
        return sb.toString()
    }

    private fun stripMarkup(s: String): Pair<String, List<StyleSpan>> {
        var t = s
        t = Regex("(?i)<(?:i|em)>").replace(t, "\uE001")
        t = Regex("(?i)</(?:i|em)>").replace(t, "\uE002")
        t = Regex("(?i)<(?:b|strong)>").replace(t, "\uE003")
        t = Regex("(?i)</(?:b|strong)>").replace(t, "\uE004")
        t = pairToggle(t, "**", '\uE003', '\uE004')
        t = pairToggle(t, "*", '\uE001', '\uE002')
        t = Regex("(?<![\\p{L}\\p{N}])_([^_]+)_(?![\\p{L}\\p{N}])").replace(t, "\uE001$1\uE002")
        val plain = StringBuilder()
        val styles = ArrayList<StyleSpan>()
        val stack = ArrayList<Pair<Boolean, Int>>()
        for (c in t) {
            when (c) {
                '\uE001' -> stack.add(false to plain.length)
                '\uE003' -> stack.add(true to plain.length)
                '\uE002', '\uE004' -> if (stack.isNotEmpty()) {
                    val (b, st) = stack.removeAt(stack.size - 1)
                    if (plain.length > st) styles.add(StyleSpan(b, st, plain.length))
                }
                else -> plain.append(c)
            }
        }
        return plain.toString() to styles
    }

    private fun dropTerminalPeriod(seg: String): String {
        if (!seg.endsWith(".")) return seg
        val body = seg.dropLast(1)
        val lastWord = body.substringAfterLast(' ').substringAfterLast(',')
        return if (lastWord.length >= 2 && !NameParser.isInitials(lastWord)) body else seg
    }

    fun analyze(raw: String): ReferenceAnalysis? {
        val prepared = TextUtils.collapseWhitespace(TextUtils.normalize(raw))
        if (prepared.length < 15) return null
        val (t, styles) = stripMarkup(prepared)
        val warnings = ArrayList<String>()
        val spans = ArrayList<FieldSpan>()
        fun free(s: Int, e: Int): Boolean = spans.none { it.start < e && s < it.end }

        var contentStart = 0
        val idxM = INDEX_RE.find(t)
        if (idxM != null) {
            val g = idxM.groups.drop(1).firstOrNull { it != null }
            if (g != null) {
                spans.add(FieldSpan(RefField.INDEX, g.range.first, g.range.last + 1))
                contentStart = idxM.range.last + 1
            }
        }

        val doiM = DOI_RE.find(t, contentStart)
        if (doiM != null) {
            val raw0 = cleanDoi(doiM.value)
            var s = doiM.range.first
            val e = s + raw0.length
            val prefix = DOI_PREFIX.find(t.substring(0, s))
            if (prefix != null) {
                s = prefix.range.first
                spans.add(FieldSpan(RefField.DOI_URL, s, e))
            } else {
                spans.add(FieldSpan(RefField.DOI_RAW, s, e))
            }
        }
        for (m in URL_RE.findAll(t)) {
            val v = m.value.trimEnd('.', ',', ';', ')')
            val s = m.range.first
            if (s >= contentStart && free(s, s + v.length)) {
                spans.add(FieldSpan(RefField.URL, s, s + v.length))
                break
            }
        }

        val yearCands = YEAR_RE.findAll(t).filter {
            val g = it.groups[1]!!
            g.range.first >= contentStart && free(g.range.first, g.range.last + 1)
        }.toList()
        var yearSpan: FieldSpan? = null
        val paren = yearCands.firstOrNull {
            val g = it.groups[1]!!
            val s = g.range.first
            val e = g.range.last + 1
            s > 0 && t[s - 1] == '(' && e < t.length && t[e] == ')'
        }
        if (paren != null) {
            val g = paren.groups[1]!!
            yearSpan = FieldSpan(RefField.YEAR, g.range.first, g.range.last + 1)
        } else {
            val plainYear = yearCands.lastOrNull {
                val e = it.groups[1]!!.range.last + 1
                (e >= t.length || t[e] in ".,;:)") && !(e < t.length - 1 && (t[e] == '-' || t[e] == '\u2013'))
            }
            if (plainYear != null) {
                val g = plainYear.groups[1]!!
                yearSpan = FieldSpan(RefField.YEAR, g.range.first, g.range.last + 1)
                val mm = MONTH_RE.find(t.substring(0, g.range.first))
                if (mm != null) {
                    val ms = mm.groups[1]!!.range.first
                    spans.add(FieldSpan(RefField.MONTH, ms, ms + mm.groups[1]!!.value.length))
                }
            } else {
                val nd = ND_RE.find(t)
                if (nd != null) {
                    val g = nd.groups[1]!!
                    yearSpan = FieldSpan(RefField.YEAR, g.range.first, g.range.last + 1)
                }
            }
        }
        if (yearSpan != null) spans.add(yearSpan)

        val vi = VI_RE.findAll(t).firstOrNull {
            val a = it.groups[1]!!
            val b = it.groups[2]!!
            a.range.first >= contentStart && free(a.range.first, a.range.last + 1) && free(b.range.first, b.range.last + 1)
        }
        if (vi != null) {
            val a = vi.groups[1]!!
            val b = vi.groups[2]!!
            spans.add(FieldSpan(RefField.VOLUME, a.range.first, a.range.last + 1))
            spans.add(FieldSpan(RefField.ISSUE, b.range.first, b.range.last + 1))
        } else {
            val v = VOL_KW.findAll(t).firstOrNull { free(it.groups[1]!!.range.first, it.groups[1]!!.range.last + 1) }
            if (v != null) {
                val g = v.groups[1]!!
                spans.add(FieldSpan(RefField.VOLUME, g.range.first, g.range.last + 1))
            }
            val iss = ISSUE_KW.findAll(t).firstOrNull { free(it.groups[1]!!.range.first, it.groups[1]!!.range.last + 1) }
            if (iss != null) {
                val g = iss.groups[1]!!
                spans.add(FieldSpan(RefField.ISSUE, g.range.first, g.range.last + 1))
            }
        }

        var pageDash = "\u2013"
        var pagesValue: String? = null
        val pg = PAGES_RE.findAll(t).filter {
            val s = it.range.first
            val e = it.range.last + 1
            val a = it.groups[1]!!.value
            val b = it.groups[3]!!.value
            val yearRange = a.length == 4 && b.length == 4 && a.toInt() in 1900..2100 && b.toInt() in 1900..2100
            s >= contentStart && free(s, e) && !yearRange
        }.lastOrNull()
        if (pg != null) {
            spans.add(FieldSpan(RefField.PAGES, pg.range.first, pg.range.last + 1))
            pageDash = pg.groups[2]!!.value
            pagesValue = pg.groups[1]!!.value + "-" + pg.groups[3]!!.value
        }

        var authorsEnd = -1
        var authorsText = ""
        val ys = spans.firstOrNull { it.field == RefField.YEAR }
        if (ys != null) {
            val open = ys.start - 1
            if (open >= contentStart && t[open] == '(' && ys.end < t.length && t[ys.end] == ')') {
                val seg = t.substring(contentStart, open).trimEnd()
                if (seg.length >= 2) authorsEnd = contentStart + seg.length
            }
        }
        if (authorsEnd < 0 && ys != null && ys.start > contentStart + 3 && ys.start < 260 &&
            spans.none { it.field == RefField.MONTH }
        ) {
            val before = t.substring(contentStart, ys.start)
            if (before.endsWith(". ") || before.endsWith("; ")) {
                val seg = before.dropLast(2)
                if (NameParser.isAuthorSegment(seg)) {
                    authorsEnd = contentStart + seg.length
                    authorsText = if (SINGLE_CAP_END.containsMatchIn(seg)) "$seg." else seg
                }
            }
        }
        if (authorsEnd < 0) {
            var qi = -1
            for (k in contentStart until t.length) {
                val c = t[k]
                if (c == '"' || c == '\u201C' || c == '\u00AB' || (c == '\u2018' && (k == 0 || t[k - 1] == ' '))) {
                    qi = k
                    break
                }
            }
            if (qi > contentStart + 2) {
                var seg = t.substring(contentStart, qi).trimEnd().trimEnd(',', ';').trimEnd()
                seg = dropTerminalPeriod(seg)
                if (NameParser.isAuthorSegment(seg)) authorsEnd = contentStart + seg.length
            }
        }
        if (authorsEnd < 0) {
            val m = AUTH_PREFIX.find(t.substring(contentStart))
            if (m != null && m.value.trim().length >= 4) {
                var seg = m.value.trim()
                seg = dropTerminalPeriod(seg)
                if (NameParser.isAuthorSegment(seg)) authorsEnd = contentStart + seg.length
            }
        }
        if (authorsEnd > contentStart) {
            if (authorsText.isEmpty()) authorsText = t.substring(contentStart, authorsEnd)
            spans.add(FieldSpan(RefField.AUTHORS, contentStart, authorsEnd))
        } else {
            warnings.add("Author names could not be located in the sample.")
        }

        var p = if (authorsEnd >= 0) authorsEnd else contentStart
        if (ys != null && ys.start >= p && spans.none { it.field == RefField.MONTH }) {
            val between = t.substring(p, ys.start)
            if (between.none { it.isLetterOrDigit() }) p = ys.end
        }
        var openQuote: Char? = null
        while (p < t.length) {
            val c = t[p]
            if (c == ' ' || c == '.' || c == ',' || c == ';' || c == ':' || c == ')' || c == ']') p++
            else if (c == '"' || c == '\u201C' || c == '\u2018' || c == '\u00AB' || c == '\'') { openQuote = c; p++ }
            else break
        }
        val titleStart = p
        val limit = spans.filter { it.start >= titleStart }.minOfOrNull { it.start } ?: t.length
        var titleEnd = -1
        if (openQuote != null) {
            val closers = when (openQuote) {
                '"' -> "\"\u201D"
                '\u201C' -> "\u201D\""
                '\u2018' -> "\u2019'"
                '\u00AB' -> "\u00BB"
                else -> "'\u2019"
            }
            var k = titleStart
            while (k < t.length) {
                if (closers.indexOf(t[k]) >= 0 && (k + 1 >= t.length || " .,;:)".indexOf(t[k + 1]) >= 0)) {
                    titleEnd = k
                    break
                }
                k++
            }
        }
        if (titleEnd < 0) {
            var k = titleStart
            while (k < limit) {
                val c = t[k]
                if (c == '.' || c == '?' || c == '!') {
                    val atEnd = k + 1 >= t.length
                    val spaceAfter = !atEnd && t[k + 1] == ' '
                    if ((atEnd || spaceAfter) && k - titleStart >= 3 && (c != '.' || !TextUtils.isAbbrevDot(t, k))) {
                        titleEnd = if (c == '.') k else k + 1
                        break
                    }
                }
                k++
            }
            if (titleEnd < 0) titleEnd = limit
        }
        if (titleEnd > limit) titleEnd = limit
        while (titleEnd > titleStart && " ,;:.".indexOf(t[titleEnd - 1]) >= 0) titleEnd--
        if (titleEnd - titleStart < 3) {
            warnings.add("The title could not be located in the sample.")
            return null
        }
        spans.add(FieldSpan(RefField.TITLE, titleStart, titleEnd))
        val title = t.substring(titleStart, titleEnd).trim()

        var rs = titleEnd
        while (rs < t.length && " .,;:\"\u201D\u2019')]".indexOf(t[rs]) >= 0) rs++
        val re = spans.filter { it.start >= rs && it.field != RefField.TITLE }.minOfOrNull { it.start } ?: t.length
        var venue: String? = null
        var publisher: String? = null
        var place: String? = null
        if (re > rs) {
            val region = t.substring(rs, re)
            var end2 = region.length
            val kw = TRAIL_KW.find(region)
            if (kw != null) end2 = kw.range.first
            else {
                val pm = TRAIL_PUNCT.find(region)
                if (pm != null) end2 = pm.range.first
            }
            val sub = region.substring(0, end2)
            val lead = LEAD_IN.find(sub)
            val off = if (lead != null) lead.range.last + 1 else 0
            val body = sub.substring(minOf(off, sub.length))
            if (body.trim().length >= 2) {
                val bs = rs + off
                val hasVolPages = spans.any { it.field == RefField.VOLUME || it.field == RefField.PAGES || it.field == RefField.ISSUE }
                if (VENUE_KW.containsMatchIn(body) || hasVolPages) {
                    spans.add(FieldSpan(RefField.VENUE, bs, bs + body.length))
                    venue = body.trim()
                } else {
                    val pp = PLACE_PUB.find(body)
                    if (pp != null) {
                        val g1 = pp.groups[1]!!
                        val g2 = pp.groups[2]!!
                        spans.add(FieldSpan(RefField.PLACE, bs + g1.range.first, bs + g1.range.last + 1))
                        val pubText = g2.value.trimEnd('.', ',', ' ')
                        spans.add(FieldSpan(RefField.PUBLISHER, bs + g2.range.first, bs + g2.range.first + pubText.length))
                        place = g1.value.trim()
                        publisher = pubText
                    } else {
                        val pubText = body.trimEnd('.', ',', ' ')
                        spans.add(FieldSpan(RefField.PUBLISHER, bs, bs + pubText.length))
                        publisher = pubText
                    }
                }
            }
        }

        val sorted = spans.sortedBy { it.start }
        val clean = ArrayList<FieldSpan>()
        for (s in sorted) if (clean.isEmpty() || s.start >= clean.last().end) clean.add(s)

        fun text(f: RefField): String? =
            clean.firstOrNull { it.field == f }?.let { t.substring(it.start, it.end) }

        val parsedAuthors = if (authorsText.isNotBlank()) NameParser.parseAuthorList(authorsText) else ParsedAuthorList(emptyList(), false)
        val type = when {
            venue != null && CONF_KW.containsMatchIn(venue) -> SourceType.CONFERENCE_PAPER
            venue != null -> SourceType.JOURNAL_ARTICLE
            THESIS_KW.containsMatchIn(t) -> SourceType.THESIS
            publisher != null -> SourceType.BOOK
            text(RefField.URL) != null -> SourceType.WEBSITE
            else -> SourceType.JOURNAL_ARTICLE
        }
        val doiRaw = text(RefField.DOI_URL)?.let { cleanDoi(it.replace(Regex("""(?i)^https?://(?:dx\.)?doi\.org/"""), "")) }
            ?: text(RefField.DOI_RAW)
        val edition = EDITION_RE.find(t)?.groupValues?.get(1)?.let { "${it}" }
        val data = CitationData(
            authors = parsedAuthors.authors,
            hasEtAl = parsedAuthors.hasEtAl,
            year = text(RefField.YEAR),
            month = text(RefField.MONTH),
            title = title,
            venue = venue,
            volume = text(RefField.VOLUME),
            issue = text(RefField.ISSUE),
            pages = pagesValue,
            doi = doiRaw,
            url = text(RefField.URL),
            publisher = publisher,
            place = place,
            edition = if (type == SourceType.BOOK) edition else null,
            type = type,
            index = text(RefField.INDEX)?.toIntOrNull(),
            language = PaperLanguage.UNKNOWN
        )
        return ReferenceAnalysis(t, clean, styles, data, type, authorsText, pageDash, warnings)
    }

    fun parse(raw: String): CitationData? = analyze(raw)?.data

    private val REF_START = listOf(
        Regex("""^(?:\[\d{1,3}\]|\(\d{1,3}\)|\d{1,3}\.)\s*\p{Lu}"""),
        Regex("""^\p{Lu}[\p{L}'\u2019\-]+(?:\s\p{L}[\p{L}'\u2019\-]*){0,2},\s+\p{Lu}\."""),
        Regex("""^\p{Lu}[\p{L}'\u2019\-]+\s+\p{Lu}{1,3}[,.\s]"""),
        Regex("""^\p{Lu}[^.]{2,80}\.\s*\((?:19|20)\d{2}[a-z]?\)""")
    )
    private val YEAR_ANY = Regex("""(?:19|20)\d{2}|n\.d\.|t\.t\.""")

    private fun isComplete(s: String): Boolean {
        val t = s.trimEnd()
        if (t.isEmpty()) return false
        val last = t.last()
        val endsOk = last == '.' || last == ')' || last == ']' || last.isDigit() || t.substringAfterLast(' ').contains('/')
        return endsOk && YEAR_ANY.containsMatchIn(t)
    }

    fun splitEntries(paragraphs: List<TranscriptParagraph>): List<String> {
        val entries = ArrayList<String>()
        var cur = StringBuilder()
        fun flush() {
            val s = cur.toString().trim()
            if (s.length >= 20) entries.add(s)
            cur = StringBuilder()
        }
        for (p in paragraphs) {
            var firstLine = true
            for (raw in p.lines) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                val starts = REF_START.any { it.containsMatchIn(line) }
                if (cur.isEmpty()) {
                    cur.append(line)
                } else if (isComplete(cur.toString()) && (starts || firstLine)) {
                    flush()
                    cur.append(line)
                } else {
                    val joined = TranscriptBuilder.joinLines(listOf(cur.toString(), line))
                    cur = StringBuilder(joined)
                }
                firstLine = false
            }
        }
        flush()
        return entries
    }
}

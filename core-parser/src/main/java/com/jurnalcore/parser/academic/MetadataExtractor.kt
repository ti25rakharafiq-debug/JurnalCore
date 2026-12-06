package com.jurnalcore.parser.academic

import com.jurnalcore.parser.model.Author
import com.jurnalcore.parser.model.PaperLanguage
import com.jurnalcore.parser.model.PaperMetadata
import com.jurnalcore.parser.model.SourceType
import com.jurnalcore.parser.text.TextUtils
import com.jurnalcore.parser.text.Transcript
import com.jurnalcore.parser.text.TranscriptParagraph

object MetadataExtractor {

    data class Result(val metadata: PaperMetadata, val warnings: List<String>)

    private val NOISE = Regex(
        """(?i)^(?:(?:research|original|review|regular|short|case study)\s+)?(?:article|paper|artikel)\b|\bvol(?:ume)?\.?\s*\d|\bissn\b|\bdoi\b|@|https?://|www\.|\u00A9|\bcopyright\b|\breceived\b|\baccepted\b|\bpublished\b|\bditerima\b|\bditerbitkan\b|\bavailable online\b|\bopen access\b|\bcreative commons\b|^(?:journal|jurnal)\b|^(?:proceedings?|prosiding)\b|^article info|^info artikel"""
    )
    private val AFFIL_RE = Regex(
        """(?i)\b(?:universit(?:y|as)|institut(?:e)?|department|departemen|jurusan|fakultas|faculty|school|college|politeknik|sekolah|laborator(?:y|ium)|program\s+studi|prodi|study\s+program|centre|center|pusat|balai|badan|dinas|kementerian|ministry|hospital|rumah\s+sakit|indonesia|malaysia|corresponding|e-?mail|alamat|address)\b"""
    )
    private val NON_NAME = Regex(
        """(?i)\b(?:abstract|abstrak|keywords?|kata|kunci|article|artikel|info|history|received|accepted|published|author|penulis|journal|jurnal|proceedings?|conference|international|volume|issn|doi|research|penelitian|review|analysis|study|studi|introduction|pendahuluan)\b"""
    )
    private val CONNECTORS = setOf("and", "dan", "&", "serta")

    private val VENUE_KW = Regex(
        """(?i)\b(?:jurnal|journal|proceedings?|prosiding|conference|konferensi|seminar\s+nasional|symposium|simposium|transactions|bulletin|buletin|annals|magazine|majalah)\b"""
    )
    private val VENUE_START = Regex(
        """(?i)^(?:the\s+|international\s+|asian\s+|indonesian\s+|e-)?(?:jurnal|journal|proceedings?|prosiding|bulletin|buletin|annals|transactions)|^(?:published in|dipublikasikan di)"""
    )
    private val NOT_VENUE = Regex(
        """(?i)^(?:article|artikel|research article|published by|diterbitkan oleh|publisher|available online|home\s?page)|\bpublished by\b|\bditerbitkan oleh\b"""
    )
    private val UNI = Regex("""(?i)\b(?:universit(?:y|as)|department|faculty|fakultas|program studi|jurusan)\b""")
    private val CLEAN_PREFIX = Regex(
        """(?i)^(?:published in|dipublikasikan (?:di|pada)|available online at|contents lists available at|journal homepage:?|in)\s*:?\s*"""
    )
    private val CLEAN_CUT = Regex(
        """(?i)(?:\s*[|,;(\u2013\u2014]\s*|\s+)(?:vol(?:ume)?\.?|no\.|nomor|issue|issn|e-issn|p-issn|pp\.?|hal(?:aman)?\.?|doi|(?:19|20)\d{2})\b.*$"""
    )
    private val CONF_KW = Regex("""(?i)\b(?:proceedings?|prosiding|conference|konferensi|symposium|simposium|seminar)\b""")
    private val THESIS_KW = Regex("""(?i)\b(?:skripsi|thesis|tesis|disertasi|dissertation)\b""")
    private val ISBN = Regex("""(?i)\bisbn\b""")

    private val YEAR_RE = Regex("""(?<![\d.])((?:19|20)\d{2})(?!\d)""")
    private val VOLISS = Regex(
        """(?i)\bvol(?:ume)?\.?\s*(\d{1,4})\W{0,8}(?:no|nomor|number|issue)\.?\s*(\d{1,3}(?:\s*[-\u2013]\s*\d{1,3})?)"""
    )
    private val VOL_ONLY = Regex("""(?i)\b(?:vol(?:ume)?|jilid)\.?\s*(\d{1,4})\b""")
    private val ISS_ONLY = Regex("""(?i)\b(?:issue|nomor|no\.)\s*(\d{1,3}(?:\s*[-\u2013]\s*\d{1,3})?)\b""")
    private val VOL_PAREN = Regex("""\b(\d{1,3})\s*\((\d{1,3})\)\s*[:,]\s*(\d{1,6}\s*[-\u2013\u2014]\s*\d{1,6})""")
    private val PAGES_KW = Regex("""(?i)\b(?:pp|pages?|page|hal(?:aman)?|hlm)\.?\s*:?\s*(\d{1,6})\s*[-\u2013\u2014]\s*(\d{1,6})\b""")
    private val DOI_KW = Regex("""(?i)(?:doi|doi\.org/)\s*[:/]?\s*(10\.\d{4,9}/[-._;()/:A-Z0-9]+)""")

    private val AFF_SPLIT = Regex(
        """\s(?=\d{1,2}\s*(?:Universit|Institut|Fakultas|Faculty|Department|Departemen|Politeknik|Sekolah|School|College|Jurusan|Program|Laborator))"""
    )
    private val AFF_MARK = Regex("""^(\d{1,2}|[*\u2020\u2021\u00A7\u00B6]|[\u2070\u00B9\u00B2\u00B3\u2074\u2075\u2076\u2077\u2078\u2079]+)\s*[.):]?\s*(\p{Lu}.+)$""")
    private val TITLE_TAIL = Regex("""[*\u2020\u2021\u00A7\u00B6]+$""")

    fun extract(
        transcript: Transcript,
        seg: SegmentedPaper,
        language: PaperLanguage,
        maxYear: Int
    ): Result {
        val warnings = ArrayList<String>()
        val firstPage = transcript.paragraphs.minOf { it.page }
        val front = seg.front.filter { it.page == firstPage }.take(40)

        val lines = ArrayList<String>()
        for (a in transcript.removedArtifacts) lines.addAll(a.split('\n'))
        val artifactLines = lines.size
        for (p in front) lines.addAll(p.lines)
        val metaText = lines.joinToString("\n")

        val titleHit = findTitle(front, language)
        val title = titleHit?.first ?: ""
        if (titleHit == null) warnings.add("Title could not be detected.")

        val authors = if (titleHit != null) findAuthors(front, titleHit.second) else emptyList()
        if (authors.isEmpty()) warnings.add("Authors could not be detected.")

        val year = findYear(metaText, maxYear)
        val doi = findDoi(metaText) ?: findDoiNearKeyword(seg.bodyText)
        val venue = findVenue(lines, title, artifactLines)

        var volume: String? = null
        var issue: String? = null
        var pages: String? = null
        val vi = VOLISS.find(metaText)
        if (vi != null) {
            volume = vi.groupValues[1]
            issue = vi.groupValues[2].replace(Regex("\\s+"), "")
        } else {
            volume = VOL_ONLY.find(metaText)?.groupValues?.get(1)
            issue = ISS_ONLY.find(metaText)?.groupValues?.get(1)?.replace(Regex("\\s+"), "")
        }
        val pk = PAGES_KW.find(metaText)
        if (pk != null) {
            pages = normalizePages(pk.groupValues[1], pk.groupValues[2])
        } else {
            val vp = VOL_PAREN.find(metaText)
            if (vp != null) {
                if (volume == null) volume = vp.groupValues[1]
                if (issue == null) issue = vp.groupValues[2]
                val parts = vp.groupValues[3].split(Regex("[-\u2013\u2014]")).map { it.trim() }
                if (parts.size == 2) pages = normalizePages(parts[0], parts[1])
            }
        }

        val sourceType = when {
            venue != null && CONF_KW.containsMatchIn(venue) -> SourceType.CONFERENCE_PAPER
            venue != null -> SourceType.JOURNAL_ARTICLE
            ISBN.containsMatchIn(metaText) -> SourceType.BOOK
            THESIS_KW.containsMatchIn(metaText) -> SourceType.THESIS
            else -> SourceType.JOURNAL_ARTICLE
        }

        val meta = PaperMetadata(
            title = title,
            authors = authors,
            year = year,
            venue = venue,
            sourceType = sourceType,
            volume = volume,
            issue = issue,
            pages = pages,
            doi = doi,
            language = language,
            keywords = seg.keywords
        )
        return Result(meta, warnings)
    }

    private fun normalizePages(a: String, b: String): String {
        var end = b
        val sa = a.toLongOrNull()
        val eb = b.toLongOrNull()
        if (sa != null && eb != null && eb < sa && b.length < a.length) {
            end = a.substring(0, a.length - b.length) + b
        }
        return "$a-$end"
    }

    private fun isTitleCandidate(text: String): Boolean {
        val t = text.trim()
        if (t.length < 8 || t.length > 300) return false
        if (t.split(' ').size < 2) return false
        if (NOISE.containsMatchIn(t)) return false
        if (SectionPatterns.matchHeading(t) != null) return false
        if (TextUtils.letterRatio(t) < 0.6) return false
        return true
    }

    private fun cleanTitle(s: String, language: PaperLanguage): String {
        var t = TextUtils.collapseWhitespace(s)
        t = TITLE_TAIL.replace(t, "").trim()
        if (TextUtils.isAllUpper(t)) t = TextUtils.toTitleCase(t)
        return t
    }

    private fun findTitle(front: List<TranscriptParagraph>, language: PaperLanguage): Pair<String, Int>? {
        val cands = front.take(30)
        val usable = cands.withIndex().filter { isTitleCandidate(it.value.text) }
        if (usable.isEmpty()) return null
        val sized = usable.filter { it.value.fontSize > 0f }
        if (sized.isNotEmpty()) {
            val maxSize = sized.maxOf { it.value.fontSize }
            val startIdx = sized.first { it.value.fontSize >= maxSize * 0.95f }.index
            var endIdx = startIdx
            val parts = ArrayList<String>()
            parts.add(cands[startIdx].text)
            var j = startIdx + 1
            while (j < cands.size) {
                val p = cands[j]
                if (p.fontSize > 0f && p.fontSize >= maxSize * 0.9f && p.page == cands[startIdx].page && isTitleCandidate(p.text)) {
                    parts.add(p.text)
                    endIdx = j
                    j++
                } else break
            }
            return cleanTitle(parts.joinToString(" "), language) to endIdx
        }
        val first = usable.first()
        return cleanTitle(first.value.text, language) to first.index
    }

    private fun isAffiliation(text: String): Boolean = AFFIL_RE.containsMatchIn(text) || text.contains('@')

    private fun looksLikeAuthorLine(plain: String): Boolean {
        val cleaned = NameParser.stripDegrees(plain).trim()
        if (cleaned.length < 5 || cleaned.length > 400) return false
        if (cleaned.any { it.isDigit() } || cleaned.contains('@')) return false
        if (AFFIL_RE.containsMatchIn(cleaned) || NON_NAME.containsMatchIn(cleaned)) return false
        val tokens = cleaned.split(Regex("[\\s,;&]+")).filter { it.isNotBlank() }
        if (tokens.size < 2 || tokens.size > 60) return false
        var nameLike = 0
        for (tk in tokens) {
            val low = tk.lowercase().trim('.')
            when {
                low in CONNECTORS -> Unit
                low in NameParser.PARTICLES -> Unit
                tk[0].isUpperCase() -> nameLike++
                else -> return false
            }
        }
        return nameLike >= 2
    }

    private fun parseAuthorParagraph(text: String): List<Author>? {
        val encoded = NameParser.encodeMarkers(text)
        val plain = NameParser.stripMarkerTokens(encoded)
        if (!looksLikeAuthorLine(plain)) return null
        val parsed = NameParser.parseAuthorList(encoded)
        return if (parsed.authors.isEmpty()) null else parsed.authors
    }

    private fun parseAffiliations(text: String, map: MutableMap<String, String>, unmarked: MutableList<String>) {
        for (piece in AFF_SPLIT.split(text)) {
            val trimmed = piece.trim()
            if (trimmed.isEmpty()) continue
            val m = AFF_MARK.find(trimmed)
            if (m != null) map[NameParser.normalizeMarker(m.groupValues[1])] = m.groupValues[2].trim()
            else unmarked.add(trimmed)
        }
    }

    private fun findAuthors(front: List<TranscriptParagraph>, titleIdx: Int): List<Author> {
        val authors = ArrayList<Author>()
        val affMap = LinkedHashMap<String, String>()
        val unmarked = ArrayList<String>()
        var misses = 0
        var j = titleIdx + 1
        while (j < front.size && j <= titleIdx + 18) {
            val text = front[j].text.trim()
            j++
            if (text.isEmpty()) continue
            if (isAffiliation(text)) {
                parseAffiliations(text, affMap, unmarked)
                continue
            }
            val parsed = parseAuthorParagraph(text)
            if (parsed != null) {
                authors.addAll(parsed)
                misses = 0
            } else if (authors.isNotEmpty()) {
                misses++
                if (misses >= 3) break
            }
        }
        val seen = HashSet<String>()
        val result = ArrayList<Author>()
        for (a in authors) {
            if (!seen.add(a.fullName.lowercase())) continue
            val affs = a.affiliationMarkers.mapNotNull { affMap[it] }
            val resolved = when {
                affs.isNotEmpty() -> affs
                a.affiliationMarkers.isEmpty() && unmarked.isNotEmpty() -> listOf(unmarked.first())
                else -> emptyList()
            }
            result.add(a.copy(affiliations = resolved))
        }
        return result
    }

    private fun findYear(metaText: String, maxYear: Int): Int? {
        val scores = HashMap<Int, Int>()
        for (m in YEAR_RE.findAll(metaText)) {
            val y = m.groupValues[1].toInt()
            if (y < 1900 || y > maxYear) continue
            val s = m.range.first
            val ctx = metaText.substring(maxOf(0, s - 40), s).lowercase()
            var score = 1
            if (Regex("published|publication|diterbitkan|terbit|issued|online|\u00A9|copyright|\\(c\\)").containsMatchIn(ctx)) score += 5
            else if (Regex("accepted|diterima").containsMatchIn(ctx)) score += 3
            else if (Regex("received|dikirim|submitted|revised|direvisi").containsMatchIn(ctx)) score += 1
            if (Regex("vol|no\\.|issue|nomor|tahun").containsMatchIn(ctx)) score += 3
            if (Regex("retrieved|diakses|accessed").containsMatchIn(ctx)) score -= 3
            scores[y] = (scores[y] ?: 0) + score
        }
        return scores.entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })
            .firstOrNull { it.value > 0 }?.key
    }

    private fun findDoi(text: String): String? {
        var firstAny: String? = null
        for (m in ReferenceParser.DOI_RE.findAll(text)) {
            val d = ReferenceParser.cleanDoi(m.value)
            val ctx = text.substring(maxOf(0, m.range.first - 25), m.range.first).lowercase()
            if (ctx.contains("doi")) return d
            if (firstAny == null) firstAny = d
        }
        return firstAny
    }

    private fun findDoiNearKeyword(text: String): String? {
        val m = DOI_KW.find(text) ?: return null
        return ReferenceParser.cleanDoi(m.groupValues[1])
    }

    private fun cleanVenue(s: String): String {
        val a = CLEAN_PREFIX.replace(s.trim(), "")
        val b = CLEAN_CUT.replace(a, "")
        return b.trim().trimEnd(',', ';', '|', '-', '\u2013', ':', '.').trim()
    }

    private fun findVenue(lines: List<String>, title: String, artifactCount: Int): String? {
        var best: String? = null
        var bestScore = 0
        for ((idx, raw) in lines.withIndex()) {
            val line = raw.trim()
            if (line.length < 6 || line.length > 170) continue
            if (!VENUE_KW.containsMatchIn(line)) continue
            if (title.isNotBlank() && title.contains(line, ignoreCase = true)) continue
            var score = 0
            if (VENUE_START.containsMatchIn(line)) score += 3
            if (idx < artifactCount) score += 2
            if (line.contains("http") || line.contains("@")) score -= 5
            if (UNI.containsMatchIn(line) && !VENUE_START.containsMatchIn(line)) score -= 3
            if (NOT_VENUE.containsMatchIn(line)) score -= 4
            if (idx > artifactCount + 12) score -= 2
            if (score > bestScore) {
                bestScore = score
                best = line
            }
        }
        val b = best ?: return null
        val cleaned = cleanVenue(b)
        return if (cleaned.length >= 5) cleaned else null
    }
}

package com.jurnalcore.parser.academic

import com.jurnalcore.parser.model.Author
import com.jurnalcore.parser.text.TextUtils

data class ParsedAuthorList(val authors: List<Author>, val hasEtAl: Boolean)

object NameParser {

    val PARTICLES = setOf(
        "van", "von", "de", "der", "den", "del", "di", "da", "du", "la", "le",
        "bin", "binti", "al", "el", "dos", "das", "ter", "ten"
    )

    private val DEGREES = Regex(
        """(?i)(?:,\s*|\b)(?:prof|dr|ir|drs|dra|h|hj|kh|ust|ns|apt|drg|drh|s\.kom|m\.kom|s\.t|m\.t|s\.pd|m\.pd|s\.e|m\.m|m\.ak|s\.ak|s\.si|m\.si|s\.h|m\.h|s\.sos|m\.sos|s\.ip|m\.ip|s\.psi|m\.psi|s\.ked|m\.kes|s\.km|m\.km|s\.farm|m\.farm|s\.pt|m\.pt|s\.p|m\.p|s\.hut|m\.hut|s\.pi|m\.pi|s\.tr\.kom|m\.tr\.kom|ph\.d|m\.sc|b\.sc|m\.a|b\.a|m\.eng|b\.eng|m\.ed|ed\.d|md|sp\.[a-z]+)\.?(?=\s|,|$)"""
    )

    private const val MARKER_OPEN = '\uE010'
    private const val MARKER_CLOSE = '\uE011'
    private val MARKER_TOKEN_RE = Regex("""\uE010([^\uE011]+)\uE011""")
    private val ATTACHED_MARKER_RE = Regex("""(?<=[\p{L}.])(\d{1,2}(?:,\d{1,2})*|[*†‡§¶¹²³⁴⁵⁶⁷⁸⁹⁰]+)(?=\s|,|;|&|$)""")
    private val ET_AL_RE = Regex("""(?i)(?:,?\s+(?:et\s+al|dkk)\.?)$""")

    private val SUPERSCRIPT_MAP = mapOf(
        '⁰' to '0', '¹' to '1', '²' to '2', '³' to '3', '⁴' to '4',
        '⁵' to '5', '⁶' to '6', '⁷' to '7', '⁸' to '8', '⁹' to '9'
    )

    fun normalizeMarker(raw: String): String {
        val sb = StringBuilder()
        for (c in raw.trim()) {
            val mapped = SUPERSCRIPT_MAP[c] ?: c
            if (mapped.isLetterOrDigit() || mapped in "*†‡§¶") sb.append(mapped)
        }
        return sb.toString()
    }

    fun encodeMarkers(text: String): String =
        ATTACHED_MARKER_RE.replace(text) { m -> "$MARKER_OPEN${m.groupValues[1]}$MARKER_CLOSE" }

    fun stripMarkerTokens(encoded: String): String =
        MARKER_TOKEN_RE.replace(encoded, " ").replace(Regex("\\s+"), " ").trim()

    fun stripDegrees(s: String): String =
        DEGREES.replace(s, " ").replace(Regex("\\s+"), " ").trim().trimEnd(',')

    fun isInitials(word: String): Boolean {
        val clean = word.trim('.', ',', ';', ':')
        if (clean.isEmpty() || clean.length > 5) return false
        val parts = clean.split('.', '-')
        return parts.all { it.isEmpty() || (it.length == 1 && it[0].isUpperCase()) }
    }

    fun isAuthorSegment(seg: String): Boolean {
        val t = stripDegrees(stripMarkerTokens(seg)).trim()
        if (t.length < 3 || t.length > 260) return false
        if (t.any { it.isDigit() } || t.contains('@') || t.contains("http", ignoreCase = true)) return false
        val words = t.split(Regex("[\\s,;&]+")).filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 32) return false
        val upperCount = words.count { it[0].isUpperCase() }
        return upperCount >= 1
    }

    fun parseAuthorList(rawInput: String): ParsedAuthorList {
        var s = TextUtils.collapseWhitespace(TextUtils.normalize(rawInput))
        var hasEtAl = false
        if (ET_AL_RE.containsMatchIn(s)) {
            hasEtAl = true
            s = ET_AL_RE.replace(s, "").trim()
        }
        s = s.trimEnd('.', ';', ',')
        if (s.isEmpty()) return ParsedAuthorList(emptyList(), hasEtAl)

        // Split by semicolon first, or by conjunctions (" and ", " dan ", " & "), or smart comma splitting
        val chunks = splitAuthorChunks(s)
        val authors = ArrayList<Author>()
        for (chunk in chunks) {
            parseSingleAuthor(chunk)?.let { authors.add(it) }
        }
        return ParsedAuthorList(authors, hasEtAl)
    }

    private fun splitAuthorChunks(s: String): List<String> {
        if (s.contains(';')) {
            return s.split(';').flatMap { splitByConjunctionAndComma(it) }
        }
        return splitByConjunctionAndComma(s)
    }

    private fun splitByConjunctionAndComma(segment: String): List<String> {
        val byConj = segment.split(Regex("""\s+(?:and|AND|&|dan)\s+|,\s*(?:and|AND|&|dan)\s+|\s*&\s*"""))
        val out = ArrayList<String>()
        for (part in byConj) {
            val trimmed = part.trim().trim(',')
            if (trimmed.isEmpty()) continue
            val commaParts = trimmed.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (commaParts.size <= 1) {
                out.add(trimmed)
                continue
            }
            // Distinguish "Family, Given, Family2, Given2" vs "Given Family, Given2 Family2"
            val looksInverted = commaParts.size >= 2 &&
                !commaParts[0].contains(' ') &&
                (isInitials(commaParts[1]) || commaParts[1].split(' ').size <= 2)
            if (looksInverted && commaParts.size % 2 == 0) {
                var i = 0
                while (i + 1 < commaParts.size) {
                    out.add("${commaParts[i]}, ${commaParts[i + 1]}")
                    i += 2
                }
            } else {
                out.addAll(commaParts)
            }
        }
        return out
    }

    private fun parseSingleAuthor(rawChunk: String): Author? {
        val markers = ArrayList<String>()
        val withoutMarkers = MARKER_TOKEN_RE.replace(rawChunk) { m ->
            m.groupValues[1].split(',').forEach { tok ->
                val norm = normalizeMarker(tok)
                if (norm.isNotEmpty()) markers.add(norm)
            }
            ""
        }
        val cleaned = stripDegrees(withoutMarkers).trim().trim(',')
        if (cleaned.isEmpty()) return null

        if (cleaned.contains(',')) {
            val parts = cleaned.split(',', limit = 2)
            val family = parts[0].trim()
            val given = parts[1].trim()
            if (family.isEmpty()) return null
            return Author(given = given, family = family, affiliationMarkers = markers)
        }

        val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        if (tokens.size == 1) {
            return Author(given = "", family = tokens[0], affiliationMarkers = markers)
        }

        // Capture surname particles like "van der Waals" or "bin Ahmad"
        var famStart = tokens.lastIndex
        while (famStart > 1 && tokens[famStart - 1].lowercase() in PARTICLES) {
            famStart--
        }
        val given = tokens.subList(0, famStart).joinToString(" ")
        val family = tokens.subList(famStart, tokens.size).joinToString(" ")
        return Author(given = given, family = family, affiliationMarkers = markers)
    }
}

package com.jurnalcore.ai.util

import java.util.Locale

object AcademicTextCleaner {

    private val PAGE_NUM = Regex(
        "^\\s*(?:[-–—]\\s*)?(?:page|halaman|hal\\.?|hlm\\.?)?\\s*\\d{1,3}(?:\\s*(?:of|dari|/)\\s*\\d{1,3})?\\s*(?:[-–—])?\\s*$",
        RegexOption.IGNORE_CASE
    )
    private val BULLET = Regex("^\\s*(?:[•◦▪●■*\\-]|\\d{1,2}[.)])\\s+")
    private val HYPHEN_BREAK = Regex("(\\p{L})-\\n\\s*(\\p{Ll})")

    private fun normKey(line: String): String =
        line.lowercase(Locale.ROOT).replace(Regex("\\d+"), "#").replace(Regex("\\s+"), " ").trim()

    fun clean(raw: String): String {
        if (raw.isBlank()) return ""
        val src = raw.replace("\r\n", "\n").replace('\r', '\n')
        val sb = StringBuilder(src.length)
        for (ch in src) {
            when {
                ch == '\uFB00' -> sb.append("ff")
                ch == '\uFB01' -> sb.append("fi")
                ch == '\uFB02' -> sb.append("fl")
                ch == '\uFB03' -> sb.append("ffi")
                ch == '\uFB04' -> sb.append("ffl")
                ch == '\u00AD' || ch == '\u200B' || ch == '\uFEFF' -> Unit
                ch == '\u00A0' || ch == '\t' || ch == '\u2009' -> sb.append(' ')
                ch == '\u000C' -> sb.append('\n')
                ch.isISOControl() && ch != '\n' -> Unit
                else -> sb.append(ch)
            }
        }
        val dehyphenated = sb.toString().replace(HYPHEN_BREAK, "$1$2")
        var lines = dehyphenated.split('\n').map { it.trim() }
        lines = lines.filter { it.isEmpty() || !PAGE_NUM.matches(it) }

        if (lines.size >= 40) {
            val freq = HashMap<String, Int>()
            for (l in lines) {
                if (l.length in 8..100) freq.merge(normKey(l), 1) { a, b -> a + b }
            }
            val repeated = freq.filter { it.value >= 3 }.keys
            if (repeated.isNotEmpty()) {
                lines = lines.filter {
                    it.isEmpty() || HeadingDetector.sectionOf(it) != null || normKey(it) !in repeated
                }
            }
        }

        val lens = lines.filter { it.isNotEmpty() }.map { it.length }.sorted()
        val ref = if (lens.isEmpty()) 80 else lens[((lens.size * 0.9).toInt()).coerceAtMost(lens.lastIndex)]

        val paragraphs = ArrayList<String>()
        val cur = StringBuilder()
        var prev: String? = null

        fun flush() {
            if (cur.isNotEmpty()) {
                paragraphs.add(cur.toString())
                cur.setLength(0)
            }
        }

        for (line in lines) {
            if (line.isEmpty()) {
                flush()
                prev = null
                continue
            }
            if (HeadingDetector.isHeading(line)) {
                flush()
                paragraphs.add(line)
                prev = null
                continue
            }
            val p = prev
            val startsNew = BULLET.containsMatchIn(line) ||
                (p != null && p.length < ref * 0.6 && p.last() in ".!?:" && line.first().isUpperCase())
            if (startsNew) flush()
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(line)
            prev = line
        }
        flush()

        return paragraphs.map { polish(it) }.filter { it.isNotEmpty() }.joinToString("\n\n").trim()
    }

    private fun polish(paragraph: String): String {
        var s = paragraph.replace(Regex("\\s+"), " ").trim()
        s = s.replace(Regex("\\s+([,.;:!?%])"), "$1")
        s = s.replace(Regex("([,;:!?])(?=\\p{L})"), "$1 ")
        s = s.replace(Regex("(\\p{Ll}{2,})\\.(\\p{Lu}\\p{Ll})"), "$1. $2")
        s = s.replace(Regex("\\(\\s+"), "(").replace(Regex("\\s+\\)"), ")")
        s = s.replace(Regex("\\s{2,}"), " ")
        return s.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ROOT) else it.toString() }
    }
}

package com.jurnalcore.parser.text

import java.text.Normalizer

object TextUtils {

    private val SMALL_WORDS = setOf(
        "a", "an", "the", "and", "but", "or", "for", "nor", "on", "at", "to", "from", "by", "in", "of", "with", "via",
        "dan", "atau", "di", "ke", "dari", "pada", "dalam", "untuk", "dengan", "yang", "sebagai", "terhadap"
    )

    private val ABBREVIATIONS = setOf(
        "al", "fig", "figs", "tab", "eq", "no", "nos", "vol", "vols", "pp", "p", "ed", "eds", "rev", "dr", "prof",
        "mr", "mrs", "ms", "st", "vs", "etc", "eg", "ie", "cf", "approx", "dept", "univ", "inst", "proc", "conf",
        "int", "natl", "trans", "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec",
        "hlm", "hal", "dkk", "dll", "dsb", "dst", "kab", "kec", "kel", "prop", "prov", "jl", "no", "tgl"
    )

    fun normalize(raw: String): String {
        if (raw.isEmpty()) return ""
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val sb = StringBuilder(nfkc.length)
        for (ch in nfkc) {
            when (ch) {
                '\u00A0', '\u2007', '\u202F', '\u2009', '\u200A' -> sb.append(' ')
                '\u200B', '\u200C', '\u200D', '\uFEFF' -> Unit
                '\u2018', '\u2019', '\u201B' -> sb.append('\'')
                '\u201C', '\u201D', '\u201F' -> sb.append('"')
                '\u2010', '\u2011', '\u2012', '\u2212' -> sb.append('-')
                else -> if (ch == '\n' || ch == '\r' || ch == '\t' || ch.code >= 32) sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun collapseWhitespace(s: String): String =
        s.trim().replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")

    fun isAllUpper(s: String): Boolean {
        var letters = 0
        for (c in s) {
            if (c.isLetter()) {
                letters++
                if (!c.isUpperCase()) return false
            }
        }
        return letters >= 4
    }

    fun toTitleCase(s: String): String {
        val words = s.trim().split(Regex("\\s+"))
        return words.mapIndexed { idx, w ->
            if (w.isEmpty()) w
            else if (w.length in 2..5 && w.all { it.isUpperCase() } && idx > 0) w
            else {
                val lower = w.lowercase()
                if (idx > 0 && idx < words.lastIndex && lower in SMALL_WORDS) lower
                else lower.replaceFirstChar { it.titlecase() }
            }
        }.joinToString(" ")
    }

    fun letterRatio(s: String): Double {
        if (s.isEmpty()) return 0.0
        var letters = 0
        var nonSpace = 0
        for (c in s) {
            if (!c.isWhitespace()) {
                nonSpace++
                if (c.isLetter()) letters++
            }
        }
        return if (nonSpace == 0) 0.0 else letters.toDouble() / nonSpace.toDouble()
    }

    fun isAbbrevDot(s: String, dotIndex: Int): Boolean {
        if (dotIndex <= 0 || dotIndex >= s.length || s[dotIndex] != '.') return false
        var start = dotIndex - 1
        while (start >= 0 && s[start].isLetter()) start--
        val token = s.substring(start + 1, dotIndex)
        if (token.isEmpty()) return false
        if (token.length == 1 && token[0].isUpperCase()) return true
        return token.lowercase() in ABBREVIATIONS
    }
}

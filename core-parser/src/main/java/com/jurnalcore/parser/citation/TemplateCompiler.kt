package com.jurnalcore.parser.citation

import com.jurnalcore.parser.academic.RefField
import com.jurnalcore.parser.academic.ReferenceParser
import com.jurnalcore.parser.model.Markup
import com.jurnalcore.parser.model.PresetOrigin
import com.jurnalcore.parser.model.TemplateKind
import com.jurnalcore.parser.model.TemplatePreset

data class CompileResult(
    val pattern: String,
    val tokens: Set<String>,
    val unknownTokens: Set<String>,
    val valid: Boolean,
    val errors: List<String> = emptyList()
)

object TemplateCompiler {

    private val TOKEN_RE = Regex("""\{([A-Z0-9_]+)(?::([A-Za-z0-9_-]+))?\}""")
    private val COND_RE = Regex("""\{\?([^{}]*(?:\{[A-Z0-9_]+(?::[A-Za-z0-9_-]+)?\}[^{}]*)*)\?\}""")

    fun compile(pattern: String, allowedTokens: Set<String>): CompileResult {
        val tokens = LinkedHashSet<String>()
        val unknown = LinkedHashSet<String>()
        val errors = ArrayList<String>()

        var depth = 0
        var i = 0
        while (i < pattern.length) {
            if (i + 1 < pattern.length && pattern[i] == '{' && pattern[i + 1] == '?') {
                depth++
                i += 2
                continue
            }
            if (i + 1 < pattern.length && pattern[i] == '?' && pattern[i + 1] == '}') {
                depth--
                if (depth < 0) errors.add("Unmatched '?}' at index $i")
                i += 2
                continue
            }
            i++
        }
        if (depth != 0) errors.add("Unclosed conditional block '{? ... ?}'")

        for (m in TOKEN_RE.findAll(pattern)) {
            val name = m.groupValues[1]
            tokens.add(name)
            if (name !in allowedTokens) {
                unknown.add(name)
                errors.add("Unknown token: {$name}")
            }
        }
        return CompileResult(
            pattern = pattern,
            tokens = tokens,
            unknownTokens = unknown,
            valid = errors.isEmpty(),
            errors = errors
        )
    }

    fun render(
        pattern: String,
        pageDash: String = "\u2013",
        resolver: (name: String, mod: String?) -> String?
    ): String {
        var current = pattern
        var guard = 0
        while (COND_RE.containsMatchIn(current) && guard < 12) {
            current = COND_RE.replace(current) { match ->
                val inner = match.groupValues[1]
                val innerTokens = TOKEN_RE.findAll(inner).toList()
                if (innerTokens.isEmpty()) {
                    ""
                } else {
                    val values = innerTokens.map { tm ->
                        val name = tm.groupValues[1]
                        val mod = tm.groupValues[2].ifEmpty { null }
                        resolver(name, mod)?.takeIf { it.isNotBlank() }
                    }
                    if (values.all { it != null }) {
                        replaceTokens(inner, pageDash, resolver)
                    } else {
                        ""
                    }
                }
            }
            guard++
        }

        val expanded = replaceTokens(current, pageDash, resolver)
        val styled = applyStyleMarkers(expanded)
        return cleanupPunctuation(styled)
    }

    private fun replaceTokens(
        text: String,
        pageDash: String,
        resolver: (name: String, mod: String?) -> String?
    ): String = TOKEN_RE.replace(text) { m ->
        val name = m.groupValues[1]
        val mod = m.groupValues[2].ifEmpty { null }
        val v = resolver(name, mod).orEmpty()
        if (name == "PAGES" && v.isNotEmpty()) v.replace("-", pageDash) else v
    }

    private fun applyStyleMarkers(s: String): String {
        var t = togglePairs(s, "**", Markup.BOLD_ON, Markup.BOLD_OFF)
        t = togglePairs(t, "*", Markup.ITALIC_ON, Markup.ITALIC_OFF)
        return t
    }

    private fun togglePairs(s: String, delim: String, on: Char, off: Char): String {
        val positions = ArrayList<Int>()
        var idx = s.indexOf(delim)
        while (idx >= 0) {
            positions.add(idx)
            idx = s.indexOf(delim, idx + delim.length)
        }
        if (positions.size < 2 || positions.size % 2 != 0) return s
        val sb = StringBuilder(s.length)
        var last = 0
        for ((k, pos) in positions.withIndex()) {
            sb.append(s, last, pos)
            sb.append(if (k % 2 == 0) on else off)
            last = pos + delim.length
        }
        sb.append(s, last, s.length)
        return sb.toString()
    }

    private fun cleanupPunctuation(s: String): String =
        s.replace(Regex("\\.\\s*\\."), ".")
            .replace(Regex(",\\s*\\."), ".")
            .replace(Regex("\\s+([.,;:])"), "$1")
            .replace("()", "")
            .replace("[]", "")
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

    fun inferFromSample(
        id: String,
        name: String,
        sample: String,
        kind: TemplateKind = TemplateKind.BIBLIOGRAPHY
    ): TemplatePreset {
        val analysis = ReferenceParser.analyze(sample)
            ?: return TemplatePreset(
                id = id,
                name = name,
                kind = kind,
                origin = PresetOrigin.SAMPLE,
                defaultPattern = "{AUTHORS} ({YEAR}). {TITLE}. *{JOURNAL}*.",
                sample = sample,
                createdAt = System.currentTimeMillis()
            )

        val plain = analysis.plain
        val sb = StringBuilder()
        var cursor = 0
        for (span in analysis.spans) {
            if (span.start > cursor) sb.append(plain.substring(cursor, span.start))
            val isItalic = analysis.styles.any { !it.bold && it.start <= span.start && it.end >= span.end }
            val token = when (span.field) {
                RefField.INDEX -> "{?[{INDEX}] ?}"
                RefField.AUTHORS -> "{AUTHORS}"
                RefField.MONTH -> "{?{MONTH} ?}"
                RefField.YEAR -> "{YEAR}"
                RefField.TITLE -> "{TITLE}"
                RefField.VENUE -> "{JOURNAL}"
                RefField.VOLUME -> "{VOL}"
                RefField.ISSUE -> "{ISSUE}"
                RefField.PAGES -> "{PAGES}"
                RefField.DOI_URL -> "{?{DOI}?}"
                RefField.DOI_RAW -> "{?{DOI_RAW}?}"
                RefField.URL -> "{?{URL}?}"
                RefField.PUBLISHER -> "{?{PUBLISHER}?}"
                RefField.PLACE -> "{?{PLACE}?}"
            }
            if (isItalic && !token.startsWith("{?")) sb.append("*$token*") else sb.append(token)
            cursor = span.end
        }
        if (cursor < plain.length) sb.append(plain.substring(cursor))

        return TemplatePreset(
            id = id,
            name = name,
            kind = kind,
            origin = PresetOrigin.SAMPLE,
            defaultPattern = sb.toString().trim(),
            pageDash = analysis.pageDash,
            sample = sample,
            createdAt = System.currentTimeMillis()
        )
    }
}

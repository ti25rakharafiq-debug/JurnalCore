package com.jurnalcore.ai.util

import com.jurnalcore.ai.model.ImradSection

object HeadingDetector {

    private fun rule(body: String): Regex =
        Regex(
            "^\\s*(?:\\d+(?:\\.\\d+)*\\.?\\s*|[IVX]+\\.\\s*)?(?:" + body + ")\\s*[:.]?\\s*$",
            RegexOption.IGNORE_CASE
        )

    private val RULES: List<Pair<ImradSection, Regex>> = listOf(
        ImradSection.ABSTRACT to rule("abstract|abstrak|ringkasan"),
        ImradSection.INTRODUCTION to rule("introduction|pendahuluan|latar belakang(?: masalah)?|background"),
        ImradSection.METHODS to rule(
            "(?:materials?\\s*(?:and|&)\\s*)?methods?|methodology|research methods?|research methodology|" +
                "metode(?: penelitian)?|metodologi(?: penelitian)?|bahan dan metode|methods and materials"
        ),
        ImradSection.RESULTS to rule(
            "results?|findings|hasil(?: penelitian)?|temuan|results and discussion|hasil dan pembahasan|findings and discussion"
        ),
        ImradSection.DISCUSSION to rule("discussion|pembahasan|diskusi"),
        ImradSection.CONCLUSION to rule(
            "conclusions?|concluding remarks|conclusions? and (?:future work|recommendations)|kesimpulan(?: dan saran)?|simpulan|penutup"
        ),
        ImradSection.REFERENCES to rule(
            "references?|bibliography|daftar pustaka|daftar referensi|referensi|daftar rujukan|works cited"
        )
    )

    private val NUMBERED = Regex("^\\d+(?:\\.\\d+){0,2}\\.?\\s+\\p{Lu}[^.!?]{2,70}$")
    private val CAPS = Regex("^[\\p{Lu}\\d][\\p{Lu}\\d\\s:,&/\\-]{3,60}$")

    fun sectionOf(line: String): ImradSection? {
        val t = line.trim()
        if (t.length < 3 || t.length > 80) return null
        return RULES.firstOrNull { it.second.matches(t) }?.first
    }

    fun isHeading(line: String): Boolean {
        val t = line.trim()
        if (t.length < 3 || t.length > 90) return false
        if (sectionOf(t) != null) return true
        val words = t.split(Regex("\\s+")).size
        if (words <= 10 && NUMBERED.matches(t)) return true
        if (words <= 8 && CAPS.matches(t) && t.count { it.isLetter() } >= 4) return true
        return false
    }
}

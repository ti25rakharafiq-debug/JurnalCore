package com.jurnalcore.slr.util

import java.text.Normalizer
import java.util.Locale

object TextNormalizer {

    private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val nonAlphaNum = Regex("[^a-z0-9]+")
    private val whitespace = Regex("\\s+")

    fun stripDiacritics(input: String): String =
        combiningMarks.replace(Normalizer.normalize(input, Normalizer.Form.NFD), "")

    fun collapse(input: String): String = whitespace.replace(input, " ").trim()

    fun normalizeTitle(title: String): String =
        nonAlphaNum.replace(stripDiacritics(title).lowercase(Locale.ROOT), " ").trim()

    fun normalizeDoi(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var d = raw.trim().lowercase(Locale.ROOT)
        for (prefix in listOf("https://", "http://", "www.", "dx.doi.org/", "doi.org/", "doi:", "doi ")) {
            if (d.startsWith(prefix)) d = d.removePrefix(prefix).trim()
        }
        d = d.trim().trimEnd('.', ',', ';', ')', ']', '>', '/')
        val start = d.indexOf("10.")
        if (start < 0) return null
        d = d.substring(start)
        return if (d.contains('/') && !d.contains(' ')) d else null
    }

    fun surnameOf(author: String): String {
        val a = author.trim()
        if (a.isEmpty()) return ""
        if (a.contains(',')) return a.substringBefore(',').trim()
        val tokens = a.split(whitespace).filter { it.isNotEmpty() }
        if (tokens.size == 1) return tokens[0]
        val last = tokens.last().trimEnd('.')
        val looksLikeInitials = last.length <= 2 && last.all { it.isUpperCase() }
        return if (looksLikeInitials) tokens.first() else tokens.last()
    }

    fun normalizeSurname(author: String): String =
        nonAlphaNum.replace(stripDiacritics(surnameOf(author)).lowercase(Locale.ROOT), "")

    fun firstAuthorKey(authors: List<String>): String =
        authors.firstOrNull()?.let { normalizeSurname(it) }.orEmpty()
}

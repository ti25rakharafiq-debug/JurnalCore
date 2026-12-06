package com.jurnalcore.parser

object TextUtils {
    private val SENTENCE_SPLIT = Regex("(?<=[.!?])\\s+(?=[\"'(\\[]?[\\p{Lu}0-9])")
    private val WORD = Regex("[\\p{L}\\p{N}']+")
    private val ABBREVIATIONS = listOf("et al.", "e.g.", "i.e.", "Fig.", "vs.", "No.", "Eq.", "dkk.", "mis.")
    private val ID_MARKERS = setOf(
        "yang", "dan", "dengan", "untuk", "pada", "dari", "ini", "dalam", "adalah",
        "tidak", "oleh", "sebagai", "juga", "dapat", "atau", "karena"
    )

    val STOPWORDS: Set<String> = setOf(
        "the", "a", "an", "and", "or", "of", "to", "in", "on", "for", "with", "by", "is", "are", "was", "were",
        "be", "been", "that", "this", "these", "those", "as", "at", "from", "it", "its", "we", "our", "their",
        "which", "can", "has", "have", "had", "not", "but", "also", "than", "such", "into", "between",
        "yang", "dan", "dengan", "untuk", "pada", "dari", "ini", "itu", "dalam", "adalah", "tidak", "oleh",
        "sebagai", "juga", "dapat", "atau", "karena", "para", "ada", "akan", "serta", "bagi", "antara"
    )

    fun flatten(text: String): String =
        text.replace(Regex("-\\n(?=\\p{Ll})"), "")
            .replace(Regex("\\s*\\n\\s*"), " ")
            .replace(Regex("[ \\t]{2,}"), " ")
            .trim()

    fun sentences(text: String): List<String> {
        val flat = text.replace(Regex("\\s+"), " ").trim()
        if (flat.isEmpty()) return emptyList()
        val parts = flat.split(SENTENCE_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
        val merged = ArrayList<String>()
        for (part in parts) {
            val previous = merged.lastOrNull()
            if (previous != null && ABBREVIATIONS.any { previous.endsWith(it) }) {
                merged[merged.lastIndex] = "$previous $part"
            } else {
                merged += part
            }
        }
        return merged.filter { it.length > 2 }
    }

    fun words(text: String): List<String> = WORD.findAll(text.lowercase()).map { it.value }.toList()

    fun truncate(text: String, max: Int): String {
        val t = text.trim()
        if (t.length <= max) return t
        val cut = t.substring(0, max)
        val boundary = cut.lastIndexOf(' ')
        return (if (boundary > max / 2) cut.substring(0, boundary) else cut).trimEnd(',', ';', ':') + "…"
    }

    fun looksIndonesian(text: String): Boolean {
        val w = words(text.take(2000))
        if (w.size < 20) return false
        return w.count { it in ID_MARKERS }.toDouble() / w.size > 0.08
    }
}

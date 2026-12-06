package com.jurnalcore.ai.util

import com.jurnalcore.ai.model.LanguageCode
import java.util.Locale

object TextTools {

    private const val EN_STOP =
        "a an the of and or but if then else for to in on at by with from as is are was were be been being it its " +
            "this that these those there here which who whom whose what when where why how not no nor can could may " +
            "might will would shall should do does did done have has had having than so such into over under between " +
            "about above below out up down also very more most other some any each both few many much own same only " +
            "just via per et al etc using used use based however thus therefore hence while whereas although though " +
            "we our us they their he she his her you your i me my"

    private const val ID_STOP =
        "yang dan di ke dari pada untuk dengan adalah ini itu atau juga akan oleh sebagai dalam tidak dapat telah " +
            "sudah belum lebih karena sehingga serta bahwa agar jika apabila namun tetapi tapi hanya saja para antara " +
            "terhadap tentang secara bisa mereka kami kita saya anda dia ia nya apa apakah siapa mengapa kenapa " +
            "bagaimana berapa kapan dimana mana ada"

    val STOPWORDS: Set<String> = (EN_STOP.split(" ") + ID_STOP.split(" ")).toHashSet()

    private val ID_MARKERS = setOf(
        "yang", "dan", "di", "dengan", "untuk", "pada", "adalah", "dalam", "ini", "itu", "dari", "tidak",
        "akan", "oleh", "atau", "sebagai", "juga", "bahwa", "dapat", "terhadap", "penelitian"
    )
    private val EN_MARKERS = setOf(
        "the", "of", "and", "to", "in", "is", "that", "for", "with", "was", "are", "this", "by", "as",
        "be", "on", "from", "which", "were", "study", "results"
    )

    private val TOKEN_SPLIT = Regex("[^\\p{L}\\p{N}]+")
    private val SENTENCE_SPLIT = Regex("(?<=[.!?])\\s+(?=[\\p{Lu}\\p{N}\"'(\\[])")
    private val ABBREV = Regex(
        """(?i)(?:\b(?:et al|e\.g|i\.e|fig|figs|tab|eq|no|vs|dr|prof|approx|cf|ca|inc|ltd|etc|dll|dsb|hlm|vol|pp|ed|eds|st|mr|mrs|ms)|\b\p{L})\.$"""
    )

    fun rawTokens(text: String): List<String> =
        text.lowercase(Locale.ROOT).split(TOKEN_SPLIT).filter { it.length >= 2 }

    fun tokenize(text: String): List<String> =
        rawTokens(text).filter { it !in STOPWORDS }.map { stem(it) }

    fun stem(word: String): String {
        val s = word
        if (s.length <= 3 || s.all { it.isDigit() }) return s
        for (suf in listOf("nya", "kan", "lah", "kah")) {
            if (s.length > 6 && s.endsWith(suf)) return s.dropLast(suf.length)
        }
        return when {
            s.endsWith("ies") && s.length > 4 -> s.dropLast(3) + "y"
            s.endsWith("sses") -> s.dropLast(2)
            s.endsWith("ing") && s.length > 5 -> s.dropLast(3)
            s.endsWith("ed") && s.length > 4 -> s.dropLast(2)
            s.endsWith("es") && s.length > 4 -> s.dropLast(2)
            s.endsWith("s") && !s.endsWith("ss") && s.length > 3 -> s.dropLast(1)
            else -> s
        }
    }

    fun splitSentences(text: String): List<String> {
        val flat = text.replace(Regex("\\s+"), " ").trim()
        if (flat.isEmpty()) return emptyList()
        val parts = flat.split(SENTENCE_SPLIT)
        val out = ArrayList<String>()
        for (p in parts) {
            if (out.isNotEmpty() && ABBREV.containsMatchIn(out.last())) {
                out[out.lastIndex] = out.last() + " " + p
            } else {
                out.add(p)
            }
        }
        return out.map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun wordCount(text: String): Int = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }

    fun detectLanguage(text: String): LanguageCode {
        val tokens = rawTokens(text.take(20000))
        if (tokens.isEmpty()) return LanguageCode.ENGLISH
        var id = 0
        var en = 0
        for (t in tokens) {
            if (t in ID_MARKERS) id++
            if (t in EN_MARKERS) en++
        }
        return if (id > en) LanguageCode.INDONESIAN else LanguageCode.ENGLISH
    }
}

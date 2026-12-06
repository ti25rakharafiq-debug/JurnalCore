package com.jurnalcore.ai.retrieval

import com.jurnalcore.ai.model.Citation
import com.jurnalcore.ai.model.GroundedAnswer
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.PaperChunk
import com.jurnalcore.ai.model.RetrievedPassage
import com.jurnalcore.ai.util.TextTools

data class ExcerptSentence(
    val text: String,
    val page: Int,
    val section: String?,
    val chunk: PaperChunk
)

object GroundedAnswerFormatter {

    private val TERMINATOR = Regex("""[.!?]["')\]]*$""")
    private val ABBREVIATIONS = setOf(
        "al.", "e.g.", "i.e.", "fig.", "figs.", "tab.", "eq.", "no.", "vs.", "dr.", "prof.", "approx.",
        "cf.", "dll.", "dsb.", "hlm.", "vol.", "pp."
    )

    fun sentencesWithPages(chunk: PaperChunk): List<Pair<String, Int>> {
        val words = chunk.text.split(' ')
        val out = ArrayList<Pair<String, Int>>()
        val sb = StringBuilder()
        var startPage = chunk.pageStart
        for (i in words.indices) {
            val w = words[i]
            if (sb.isEmpty()) startPage = chunk.wordPages.getOrElse(i) { chunk.pageEnd }
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(w)
            val next = words.getOrNull(i + 1)
            val nextStarts = next == null || next.firstOrNull()?.let {
                it.isUpperCase() || it.isDigit() || it == '"' || it == '('
            } == true
            val abbreviation = w.lowercase() in ABBREVIATIONS || (w.length == 2 && w[0].isLetter() && w[1] == '.')
            if (TERMINATOR.containsMatchIn(w) && !abbreviation && nextStarts) {
                out.add(sb.toString() to startPage)
                sb.setLength(0)
            }
        }
        if (sb.isNotEmpty()) out.add(sb.toString() to startPage)
        return out
    }

    private data class Scored(val idx: Int, val text: String, val page: Int, val score: Double)

    fun extractSentences(
        query: String,
        passages: List<RetrievedPassage>,
        perPassage: Int = 2,
        maxTotal: Int = 6
    ): List<ExcerptSentence> {
        val q = TextTools.tokenize(query).toHashSet()
        if (q.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<ExcerptSentence>()
        for (ps in passages) {
            val scored = sentencesWithPages(ps.chunk).mapIndexedNotNull { idx, (s, page) ->
                val terms = TextTools.tokenize(s).toHashSet()
                val m = terms.count { it in q }
                if (m == 0 || s.length < 25) null
                else Scored(idx, s, page, m / Math.sqrt(terms.size + 1.0))
            }
            val picked = scored.sortedByDescending { it.score }.take(perPassage).sortedBy { it.idx }
            for (sc in picked) {
                val key = sc.text.lowercase().replace(Regex("\\W+"), " ").trim()
                if (out.size < maxTotal && seen.add(key)) {
                    out.add(ExcerptSentence(cap(sc.text, 450), sc.page, ps.chunk.section, ps.chunk))
                }
            }
        }
        return out
    }

    private fun cap(s: String, max: Int): String = if (s.length <= max) s else s.take(max).trimEnd() + "…"

    fun citationsOf(passages: List<RetrievedPassage>): List<Citation> =
        passages.map {
            Citation(it.chunk.paperId, it.chunk.paperTitle, it.chunk.pageStart, it.chunk.pageEnd, it.chunk.section)
        }.distinct()

    fun notFoundText(language: LanguageCode): String =
        if (language == LanguageCode.INDONESIAN) "Informasi tersebut tidak disebutkan dalam jurnal ini."
        else "This is not mentioned in the paper."

    fun notFound(question: String, language: LanguageCode): GroundedAnswer =
        GroundedAnswer(question, notFoundText(language), emptyList(), emptyList(), false)

    fun sourcesBlock(passages: List<RetrievedPassage>, language: LanguageCode): String {
        val id = language == LanguageCode.INDONESIAN
        val cites = citationsOf(passages)
        if (cites.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append(if (id) "Sumber:" else "Sources:").append('\n')
        cites.forEachIndexed { i, c ->
            val pages = if (c.pageStart == c.pageEnd) "${c.pageStart}" else "${c.pageStart}–${c.pageEnd}"
            sb.append("[").append(i + 1).append("] ").append(c.paperTitle)
                .append(" — ").append(if (id) "hlm. " else "p. ").append(pages)
            if (!c.section.isNullOrBlank()) sb.append(" (").append(c.section).append(")")
            sb.append('\n')
        }
        return sb.toString().trim()
    }

    fun localAnswer(question: String, passages: List<RetrievedPassage>, language: LanguageCode): GroundedAnswer {
        if (passages.isEmpty()) return notFound(question, language)
        val id = language == LanguageCode.INDONESIAN
        var excerpts = extractSentences(question, passages)
        if (excerpts.isEmpty()) {
            val top = passages.first()
            excerpts = sentencesWithPages(top.chunk).take(2).map {
                ExcerptSentence(cap(it.first, 450), it.second, top.chunk.section, top.chunk)
            }
        }
        if (excerpts.isEmpty()) return notFound(question, language)

        val sb = StringBuilder()
        sb.append(
            if (id) "Berdasarkan isi jurnal, bagian yang paling relevan dengan pertanyaan Anda:"
            else "Based on the journal text, the passages most relevant to your question are:"
        ).append("\n\n")
        excerpts.forEachIndexed { i, e ->
            sb.append(i + 1).append(". ").append(e.text).append(" (")
                .append(if (id) "hlm. " else "p. ").append(e.page)
            if (!e.section.isNullOrBlank()) sb.append(", ").append(e.section)
            sb.append(")\n")
        }
        val src = sourcesBlock(passages, language)
        if (src.isNotEmpty()) sb.append('\n').append(src)
        return GroundedAnswer(question, sb.toString().trim(), citationsOf(passages), passages, true)
    }

    fun buildPrompt(question: String, passages: List<RetrievedPassage>): String {
        val sb = StringBuilder()
        sb.append("JOURNAL EXCERPTS:\n")
        passages.forEachIndexed { i, p ->
            val c = p.chunk
            sb.append("[Excerpt ").append(i + 1).append("] Paper: \"").append(c.paperTitle).append("\" | ")
            sb.append(if (c.pageStart == c.pageEnd) "Page ${c.pageStart}" else "Pages ${c.pageStart}-${c.pageEnd}")
            if (!c.section.isNullOrBlank()) sb.append(" | Section: ").append(c.section)
            sb.append('\n')
            val bySentence = sentencesWithPages(c)
            for ((s, page) in bySentence) sb.append("(p. ").append(page).append(") ").append(s).append(' ')
            sb.append("\n\n")
        }
        sb.append("QUESTION: ").append(question.trim())
        return sb.toString()
    }
}

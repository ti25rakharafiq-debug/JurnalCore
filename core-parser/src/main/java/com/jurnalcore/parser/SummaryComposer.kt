package com.jurnalcore.parser

import com.jurnalcore.parser.citation.BibliographyRenderer
import com.jurnalcore.parser.citation.CompileResult
import com.jurnalcore.parser.citation.TemplateCompiler
import com.jurnalcore.parser.model.FormattedText
import com.jurnalcore.parser.model.ParsedPaper
import com.jurnalcore.parser.model.SectionType
import com.jurnalcore.parser.model.TemplatePreset
import com.jurnalcore.parser.model.toCitationData
import com.jurnalcore.parser.text.TextUtils

/** Fills a summary template (built-in or user-defined) with a paper's summarised sections. */
class SummaryComposer(private val citations: CitationTemplateEngine) {

    companion object {
        val SUMMARY_TOKENS: Set<String> = BibliographyRenderer.BIB_TOKENS + setOf(
            "RESEARCH_TYPE", "KEYWORDS", "OVERVIEW", "ABSTRACT", "BACKGROUND", "OBJECTIVES",
            "METHODOLOGY", "METHOD", "RESULTS", "DISCUSSION", "CONCLUSION", "LIMITATIONS",
            "CITATION", "INTEXT", "FULL_TEXT"
        )
    }

    private fun sectionValue(
        type: SectionType,
        paper: ParsedPaper,
        maxSentences: Int = 5
    ): String? {
        val raw = paper.sectionText(type).trim()
        if (raw.isEmpty()) return null
        if (maxSentences <= 0) return raw
        return summarizeExtractive(raw, maxSentences)
    }

    private fun summarizeExtractive(text: String, maxSentences: Int): String {
        val sentences = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '.' || c == '!' || c == '?') {
                val atEnd = i + 1 >= text.length
                val spaceAfter = !atEnd && text[i + 1].isWhitespace()
                if ((atEnd || spaceAfter) && (c != '.' || !TextUtils.isAbbrevDot(text, i))) {
                    val seg = text.substring(start, i + 1).trim()
                    if (seg.length >= 20) sentences.add(seg)
                    start = i + 1
                }
            }
            i++
        }
        if (start < text.length) {
            val tail = text.substring(start).trim()
            if (tail.length >= 20) sentences.add(tail)
        }
        return if (sentences.size <= maxSentences) text else sentences.take(maxSentences).joinToString(" ")
    }

    private fun buildOverview(paper: ParsedPaper): String? {
        val abs = sectionValue(SectionType.ABSTRACT, paper, 4)
        if (!abs.isNullOrBlank()) return abs
        val parts = listOfNotNull(
            sectionValue(SectionType.OBJECTIVES, paper, 2),
            sectionValue(SectionType.METHODOLOGY, paper, 2),
            sectionValue(SectionType.CONCLUSION, paper, 2)
        )
        return parts.joinToString(" ").takeIf { it.isNotBlank() }
    }

    fun compile(pattern: String): CompileResult =
        TemplateCompiler.compile(pattern, SUMMARY_TOKENS)

    fun compose(
        paper: ParsedPaper,
        summaryPreset: TemplatePreset = CitationTemplateEngine.SUMMARY_EN,
        citationPreset: TemplatePreset = CitationTemplateEngine.APA7,
        maxSentencesPerSection: Int = 5
    ): FormattedText {
        val citData = paper.metadata.toCitationData(index = 1)
        val lang = paper.metadata.language

        val marked = TemplateCompiler.render(summaryPreset.defaultPattern, summaryPreset.pageDash) { name, mod ->
            val v: String? = when (name) {
                "RESEARCH_TYPE" -> paper.researchType.type.label(lang)
                "KEYWORDS" -> paper.metadata.keywords.takeIf { it.isNotEmpty() }?.joinToString(", ")
                "OVERVIEW" -> buildOverview(paper)
                "ABSTRACT" -> sectionValue(SectionType.ABSTRACT, paper, maxSentencesPerSection)
                "BACKGROUND" -> sectionValue(SectionType.BACKGROUND, paper, maxSentencesPerSection)
                "OBJECTIVES" -> sectionValue(SectionType.OBJECTIVES, paper, maxSentencesPerSection)
                "METHODOLOGY", "METHOD" -> sectionValue(SectionType.METHODOLOGY, paper, maxSentencesPerSection)
                "RESULTS" -> sectionValue(SectionType.RESULTS, paper, maxSentencesPerSection)
                "DISCUSSION" -> sectionValue(SectionType.DISCUSSION, paper, maxSentencesPerSection)
                "CONCLUSION" -> sectionValue(SectionType.CONCLUSION, paper, maxSentencesPerSection)
                "LIMITATIONS" -> sectionValue(SectionType.LIMITATIONS, paper, maxSentencesPerSection)
                "CITATION" -> citations.renderMarked(citData, citationPreset).takeIf { it.isNotBlank() }
                "INTEXT" -> citations.inTextMarked(citData, citationPreset, narrative = false).takeIf { it.isNotBlank() }
                "FULL_TEXT" -> paper.transcript.takeIf { it.isNotBlank() }
                else -> citations.resolveField(citData, citationPreset, name, mod)
            }
            when (mod?.lowercase()) {
                "upper" -> v?.uppercase()
                "lower" -> v?.lowercase()
                else -> v
            }
        }
        return FormattedText.fromMarked(marked)
    }
}

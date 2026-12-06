package com.jurnalcore.parser.academic

import com.jurnalcore.parser.model.PaperLanguage
import com.jurnalcore.parser.model.SectionContent
import com.jurnalcore.parser.model.SectionType
import com.jurnalcore.parser.text.Transcript
import com.jurnalcore.parser.text.TranscriptParagraph

data class SegmentedPaper(
    val front: List<TranscriptParagraph>,
    val sections: Map<SectionType, SectionContent>,
    val extras: Map<String, String>,
    val referenceParagraphs: List<TranscriptParagraph>,
    val bodyText: String,
    val language: PaperLanguage,
    val keywords: List<String>
)

object SectionSegmenter {

    private val INLINE_ABSTRACT_RE = Regex("""^(abstract|abstrak|intisari)\s*[:.\-\u2013\u2014]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val KEYWORDS_RE = Regex("""^(?:keywords?|index\s+terms|kata\s+kunci)\s*[:.\-\u2013\u2014]\s*(.+)$""", RegexOption.IGNORE_CASE)

    private val ID_MARKERS = Regex("""\b(?:yang|dan|dengan|untuk|pada|dalam|dari|penelitian|metode|hasil|pembahasan|kesimpulan|berdasarkan|terhadap)\b""", RegexOption.IGNORE_CASE)
    private val EN_MARKERS = Regex("""\b(?:the|and|with|for|that|this|from|research|method|results|discussion|conclusion|based|using|between)\b""", RegexOption.IGNORE_CASE)

    fun detectLanguage(text: String): PaperLanguage {
        val sample = text.take(12000)
        val idCount = ID_MARKERS.findAll(sample).count()
        val enCount = EN_MARKERS.findAll(sample).count()
        return when {
            idCount == 0 && enCount == 0 -> PaperLanguage.UNKNOWN
            idCount > enCount * 1.15 -> PaperLanguage.INDONESIAN
            enCount > idCount * 1.15 -> PaperLanguage.ENGLISH
            idCount > enCount -> PaperLanguage.INDONESIAN
            else -> PaperLanguage.ENGLISH
        }
    }

    fun segment(transcript: Transcript): SegmentedPaper {
        val front = ArrayList<TranscriptParagraph>()
        val sectionBuckets = LinkedHashMap<SectionType, Pair<String, MutableList<String>>>()
        val extraBuckets = LinkedHashMap<String, MutableList<String>>()
        val refParagraphs = ArrayList<TranscriptParagraph>()
        val keywords = ArrayList<String>()

        var seenAnySection = false
        var currentSection: SectionType? = null
        var currentExtra: String? = null

        for (p in transcript.paragraphs) {
            val text = p.text.trim()
            if (text.isEmpty()) continue

            // Check inline "Keywords: a, b, c"
            val kwMatch = KEYWORDS_RE.find(text)
            if (kwMatch != null) {
                kwMatch.groupValues[1]
                    .split(Regex("[,;•·]"))
                    .map { it.trim().trimEnd('.') }
                    .filter { it.length in 2..60 }
                    .forEach { keywords.add(it) }
                if (!seenAnySection) front.add(p)
                continue
            }

            // Check inline "Abstract: ..."
            val absMatch = INLINE_ABSTRACT_RE.find(text)
            if (absMatch != null) {
                seenAnySection = true
                currentSection = SectionType.ABSTRACT
                currentExtra = null
                val bucket = sectionBuckets.getOrPut(SectionType.ABSTRACT) {
                    absMatch.groupValues[1] to ArrayList()
                }
                val body = absMatch.groupValues[2].trim()
                if (body.isNotEmpty()) bucket.second.add(body)
                continue
            }

            // Check standalone section heading
            val matched = SectionPatterns.matchHeading(text)
            if (matched != null) {
                seenAnySection = true
                currentSection = matched
                currentExtra = null
                if (matched != SectionType.REFERENCES) {
                    sectionBuckets.putIfAbsent(matched, text to ArrayList())
                }
                continue
            }

            // Check extra section heading (e.g., Acknowledgments, Appendix)
            val extraHeading = SectionPatterns.matchExtraHeading(text)
            if (extraHeading != null) {
                seenAnySection = true
                currentSection = null
                currentExtra = extraHeading
                extraBuckets.putIfAbsent(extraHeading, ArrayList())
                continue
            }

            if (!seenAnySection) {
                front.add(p)
            } else if (currentSection == SectionType.REFERENCES) {
                refParagraphs.add(p)
            } else if (currentSection != null) {
                sectionBuckets[currentSection]?.second?.add(text)
            } else if (currentExtra != null) {
                extraBuckets[currentExtra]?.add(text)
            }
        }

        val sections = LinkedHashMap<SectionType, SectionContent>()
        for ((type, pair) in sectionBuckets) {
            val body = pair.second.joinToString("\n\n").trim()
            if (body.isNotEmpty()) {
                sections[type] = SectionContent(type = type, heading = pair.first, body = body)
            }
        }
        if (refParagraphs.isNotEmpty()) {
            sections[SectionType.REFERENCES] = SectionContent(
                type = SectionType.REFERENCES,
                heading = "References",
                body = refParagraphs.joinToString("\n") { it.text }
            )
        }

        val extras = LinkedHashMap<String, String>()
        for ((k, list) in extraBuckets) {
            val body = list.joinToString("\n\n").trim()
            if (body.isNotEmpty()) extras[k] = body
        }

        val bodyText = sections.filterKeys { it != SectionType.REFERENCES }
            .values.joinToString("\n\n") { it.body }
            .ifEmpty { transcript.toPlainText() }

        val language = detectLanguage(bodyText.ifEmpty { transcript.toPlainText() })

        return SegmentedPaper(
            front = front,
            sections = sections,
            extras = extras,
            referenceParagraphs = refParagraphs,
            bodyText = bodyText,
            language = language,
            keywords = keywords.distinct()
        )
    }
}

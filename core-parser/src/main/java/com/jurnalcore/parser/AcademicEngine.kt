package com.jurnalcore.parser

import com.jurnalcore.parser.academic.MetadataExtractor
import com.jurnalcore.parser.academic.ReferenceParser
import com.jurnalcore.parser.academic.ResearchTypeClassifier
import com.jurnalcore.parser.academic.SectionSegmenter
import com.jurnalcore.parser.model.PaperLanguage
import com.jurnalcore.parser.model.PaperMetadata
import com.jurnalcore.parser.model.ParsedPaper
import com.jurnalcore.parser.model.ReadingBlock
import com.jurnalcore.parser.model.ResearchType
import com.jurnalcore.parser.model.ResearchTypeResult
import com.jurnalcore.parser.model.SectionType
import com.jurnalcore.parser.text.TranscriptBuilder
import java.util.Calendar

/**
 * Deterministic, fully offline academic parser. Accepts reading blocks from the PDF/OCR engine and
 * produces a clean transcript, bibliographic metadata, IMRAD(+) sections, research-type
 * classification and a split raw reference list. Supports English and Indonesian papers.
 */
class AcademicEngine(
    private val maxYear: Int = Calendar.getInstance().get(Calendar.YEAR) + 1
) {

    fun cleanTranscript(blocks: List<ReadingBlock>): String =
        TranscriptBuilder.build(blocks).toPlainText()

    fun parseText(text: String): ParsedPaper {
        val blocks = text.split(Regex("\\n\\s*\\n")).filter { it.isNotBlank() }.map { ReadingBlock(text = it, page = 1) }
        return parse(blocks)
    }

    fun parse(blocks: List<ReadingBlock>): ParsedPaper {
        val transcript = TranscriptBuilder.build(blocks)
        if (transcript.paragraphs.isEmpty()) {
            return ParsedPaper(
                metadata = PaperMetadata(),
                sections = emptyMap(),
                extraSections = emptyMap(),
                researchType = ResearchTypeResult(ResearchType.UNKNOWN, 0.0, emptyList()),
                transcript = "",
                references = emptyList(),
                warnings = listOf("No readable text was supplied.")
            )
        }
        val seg = SectionSegmenter.segment(transcript)
        val language: PaperLanguage = seg.language
        val extraction = MetadataExtractor.extract(transcript, seg, language, maxYear)
        val warnings = ArrayList<String>(extraction.warnings)

        if (seg.sections.keys.none { it != SectionType.REFERENCES && it != SectionType.ABSTRACT }) {
            warnings.add("No section headings were recognised; only the clean transcript and metadata are available.")
        }

        val methodText = seg.sections[SectionType.METHODOLOGY]?.body ?: ""
        val secondary = listOf(
            SectionType.ABSTRACT, SectionType.OBJECTIVES, SectionType.BACKGROUND, SectionType.RESULTS
        ).joinToString("\n") { seg.sections[it]?.body ?: "" }
        val researchType = ResearchTypeClassifier.classify(
            if (methodText.length >= 200) methodText else secondary + "\n" + methodText,
            if (methodText.length >= 200) secondary else seg.bodyText.take(30000)
        )

        val references = ReferenceParser.splitEntries(seg.referenceParagraphs)

        return ParsedPaper(
            metadata = extraction.metadata,
            sections = seg.sections,
            extraSections = seg.extras,
            researchType = researchType,
            transcript = transcript.toPlainText(),
            references = references,
            warnings = warnings
        )
    }
}

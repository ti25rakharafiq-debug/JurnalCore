package com.jurnalcore.parser

import com.jurnalcore.parser.citation.BibliographyRenderer
import com.jurnalcore.parser.citation.TemplateStore
import com.jurnalcore.parser.model.AuthorFormat
import com.jurnalcore.parser.model.CitationData
import com.jurnalcore.parser.model.FormattedText
import com.jurnalcore.parser.model.InTextFormat
import com.jurnalcore.parser.model.InTextKind
import com.jurnalcore.parser.model.InitialsStyle
import com.jurnalcore.parser.model.NameOrder
import com.jurnalcore.parser.model.SourceType
import com.jurnalcore.parser.model.TemplateKind
import com.jurnalcore.parser.model.TemplatePreset

/**
 * Deterministic citation formatter. APA 7, IEEE, Harvard, Chicago (author-date) and a general
 * Indonesian skripsi standard are built in; user presets (placeholder or sample-inferred) are
 * loaded from the optional [TemplateStore].
 */
class CitationTemplateEngine(private val store: TemplateStore? = null) {

    companion object {

        val APA7 = TemplatePreset(
            id = "apa7",
            name = "APA 7th Edition",
            defaultPattern = """{AUTHORS} ({YEAR}). {TITLE}. *{JOURNAL}*{?, *{VOL}*?}{?({ISSUE})?}{?, {PAGES}?}.{? {DOI}?}{? {URL}?}""",
            patterns = mapOf(
                SourceType.CONFERENCE_PAPER to """{AUTHORS} ({YEAR}). {TITLE}. In *{JOURNAL}*{? (pp. {PAGES})?}. {?{PUBLISHER}. ?}{?{DOI}?}{? {URL}?}""",
                SourceType.BOOK_CHAPTER to """{AUTHORS} ({YEAR}). {TITLE}. In *{JOURNAL}*{? (pp. {PAGES})?}. {?{PUBLISHER}.?}{? {DOI}?}""",
                SourceType.BOOK to """{AUTHORS} ({YEAR}). *{TITLE}*{? ({EDITION} ed.)?}. {?{PUBLISHER}.?}{? {DOI}?}{? {URL}?}""",
                SourceType.THESIS to """{AUTHORS} ({YEAR}). *{TITLE}* [Unpublished thesis]. {?{PUBLISHER}.?}{? {URL}?}""",
                SourceType.WEBSITE to """{AUTHORS} ({YEAR}). *{TITLE}*.{? {URL}?}"""
            ),
            authorFormat = AuthorFormat(
                order = NameOrder.FAMILY_FIRST, initials = InitialsStyle.DOTTED_SPACED,
                lastSeparator = ", & ", twoAuthorSeparator = ", & ", ellipsisThreshold = 20
            ),
            inText = InTextFormat(InTextKind.AUTHOR_YEAR, "(", ")", ", ", " & ", " and ", "et al.", 3)
        )

        val IEEE = TemplatePreset(
            id = "ieee",
            name = "IEEE",
            defaultPattern = """{?[{INDEX}] ?}{AUTHORS}, "{TITLE}," *{JOURNAL}*{?, vol. {VOL}?}{?, no. {ISSUE}?}{?, pp. {PAGES}?}, {?{MONTH} ?}{YEAR}{?, doi: {DOI_RAW}?}.""",
            patterns = mapOf(
                SourceType.CONFERENCE_PAPER to """{?[{INDEX}] ?}{AUTHORS}, "{TITLE}," in *{JOURNAL}*{?, {PLACE}?}{?, pp. {PAGES}?}, {?{MONTH} ?}{YEAR}{?, doi: {DOI_RAW}?}.""",
                SourceType.BOOK_CHAPTER to """{?[{INDEX}] ?}{AUTHORS}, "{TITLE}," in *{JOURNAL}*{?, {PLACE}?}{?, pp. {PAGES}?}, {YEAR}.""",
                SourceType.BOOK to """{?[{INDEX}] ?}{AUTHORS}, *{TITLE}*{?, {EDITION} ed?}. {?{PLACE}: ?}{?{PUBLISHER}, ?}{YEAR}.""",
                SourceType.THESIS to """{?[{INDEX}] ?}{AUTHORS}, "{TITLE}," Thesis, {?{PUBLISHER}, ?}{YEAR}.""",
                SourceType.WEBSITE to """{?[{INDEX}] ?}{AUTHORS}, "{TITLE}," {YEAR}.{? [Online]. Available: {URL}?}"""
            ),
            authorFormat = AuthorFormat(
                order = NameOrder.GIVEN_FIRST, initials = InitialsStyle.DOTTED_SPACED,
                lastSeparator = ", and ", twoAuthorSeparator = " and ", etAlThreshold = 6, etAlShown = 1
            ),
            inText = InTextFormat(InTextKind.NUMERIC, "[", "]")
        )

        val HARVARD = TemplatePreset(
            id = "harvard",
            name = "Harvard",
            defaultPattern = """{AUTHORS} ({YEAR}) ‘{TITLE}’, *{JOURNAL}*{?, {VOL}?}{?({ISSUE})?}{?, pp. {PAGES}?}.{? doi: {DOI_RAW}.?}{? Available at: {URL}?}""",
            patterns = mapOf(
                SourceType.CONFERENCE_PAPER to """{AUTHORS} ({YEAR}) ‘{TITLE}’, in *{JOURNAL}*{?, pp. {PAGES}?}.{? {PLACE}:?}{? {PUBLISHER}.?}{? doi: {DOI_RAW}.?}""",
                SourceType.BOOK_CHAPTER to """{AUTHORS} ({YEAR}) ‘{TITLE}’, in *{JOURNAL}*{?, pp. {PAGES}?}.{? {PLACE}:?}{? {PUBLISHER}.?}""",
                SourceType.BOOK to """{AUTHORS} ({YEAR}) *{TITLE}*.{? {EDITION} edn.?}{? {PLACE}:?}{? {PUBLISHER}.?}{? Available at: {URL}?}""",
                SourceType.THESIS to """{AUTHORS} ({YEAR}) *{TITLE}*. Thesis.{? {PUBLISHER}.?}{? Available at: {URL}?}""",
                SourceType.WEBSITE to """{AUTHORS} ({YEAR}) *{TITLE}*.{? Available at: {URL}?}"""
            ),
            authorFormat = AuthorFormat(
                order = NameOrder.FAMILY_FIRST, initials = InitialsStyle.DOTTED_SPACED,
                lastSeparator = " and ", twoAuthorSeparator = " and ", etAlThreshold = 3, etAlShown = 1
            ),
            inText = InTextFormat(InTextKind.AUTHOR_YEAR, "(", ")", ", ", " and ", " and ", "et al.", 4)
        )

        val CHICAGO = TemplatePreset(
            id = "chicago_ad",
            name = "Chicago (Author-Date)",
            defaultPattern = """{AUTHORS}. {YEAR}. “{TITLE}.” *{JOURNAL}* {VOL}{? ({ISSUE})?}{?: {PAGES}?}.{? {DOI}.?}{? {URL}.?}""",
            patterns = mapOf(
                SourceType.CONFERENCE_PAPER to """{AUTHORS}. {YEAR}. “{TITLE}.” In *{JOURNAL}*{?, {PAGES}?}.{? {PLACE}:?}{? {PUBLISHER}.?}{? {DOI}.?}""",
                SourceType.BOOK_CHAPTER to """{AUTHORS}. {YEAR}. “{TITLE}.” In *{JOURNAL}*{?, {PAGES}?}.{? {PLACE}:?}{? {PUBLISHER}.?}""",
                SourceType.BOOK to """{AUTHORS}. {YEAR}. *{TITLE}*.{? {EDITION} ed.?}{? {PLACE}:?}{? {PUBLISHER}.?}{? {DOI}.?}""",
                SourceType.THESIS to """{AUTHORS}. {YEAR}. “{TITLE}.” Thesis.{? {PUBLISHER}.?}""",
                SourceType.WEBSITE to """{AUTHORS}. {YEAR}. “{TITLE}.”{? {URL}.?}"""
            ),
            authorFormat = AuthorFormat(
                order = NameOrder.FIRST_INVERTED, initials = InitialsStyle.FULL,
                lastSeparator = ", and ", twoAuthorSeparator = ", and ", etAlThreshold = 10, etAlShown = 7, etAlSeparator = ", "
            ),
            inText = InTextFormat(InTextKind.AUTHOR_YEAR, "(", ")", " ", " and ", " and ", "et al.", 4)
        )

        val SKRIPSI_ID = TemplatePreset(
            id = "skripsi_id",
            name = "Standar Skripsi Indonesia (Umum)",
            defaultPattern = """{AUTHORS} ({YEAR}). {TITLE}. *{JOURNAL}*{?, *{VOL}*?}{?({ISSUE})?}{?, {PAGES}?}.{? {DOI}?}{? {URL}?}""",
            patterns = mapOf(
                SourceType.CONFERENCE_PAPER to """{AUTHORS} ({YEAR}). {TITLE}. Dalam *{JOURNAL}*{? (hlm. {PAGES})?}. {?{PLACE}: ?}{?{PUBLISHER}.?}{? {DOI}?}""",
                SourceType.BOOK_CHAPTER to """{AUTHORS} ({YEAR}). {TITLE}. Dalam *{JOURNAL}*{? (hlm. {PAGES})?}. {?{PLACE}: ?}{?{PUBLISHER}.?}""",
                SourceType.BOOK to """{AUTHORS} ({YEAR}). *{TITLE}*{? (Edisi ke-{EDITION})?}. {?{PLACE}: ?}{?{PUBLISHER}.?}{? {URL}?}""",
                SourceType.THESIS to """{AUTHORS} ({YEAR}). *{TITLE}* [Skripsi tidak dipublikasikan]. {?{PUBLISHER}.?}{? {URL}?}""",
                SourceType.WEBSITE to """{AUTHORS} ({YEAR}). *{TITLE}*.{? Diakses dari {URL}?}"""
            ),
            authorFormat = AuthorFormat(
                order = NameOrder.FAMILY_FIRST, initials = InitialsStyle.DOTTED_SPACED,
                lastSeparator = ", dan ", twoAuthorSeparator = " dan ", etAlThreshold = 10, etAlShown = 1,
                etAlText = "dkk.", etAlSeparator = ", "
            ),
            inText = InTextFormat(InTextKind.AUTHOR_YEAR, "(", ")", ", ", " dan ", " dan ", "dkk.", 3)
        )

        private fun summaryPattern(
            background: String, objectives: String, method: String, results: String,
            discussion: String, conclusion: String, limits: String, overview: String,
            typeLabel: String, keywordLabel: String, refLabel: String
        ): String = listOf(
            "{TITLE}",
            "{?{AUTHORS} ?}({YEAR})",
            "{?{JOURNAL}{?, {VOL}?}{?({ISSUE})?}{?, {PAGES}?}\n?}{?https://doi.org/{DOI_RAW}\n?}{?$typeLabel: {RESEARCH_TYPE}\n?}{?$keywordLabel: {KEYWORDS}\n?}",
            "{?\n$overview\n{OVERVIEW}\n?}{?\n$background\n{BACKGROUND}\n?}{?\n$objectives\n{OBJECTIVES}\n?}{?\n$method\n{METHODOLOGY}\n?}{?\n$results\n{RESULTS}\n?}{?\n$discussion\n{DISCUSSION}\n?}{?\n$conclusion\n{CONCLUSION}\n?}{?\n$limits\n{LIMITATIONS}\n?}",
            "{?\n$refLabel\n{CITATION}\n?}"
        ).joinToString("\n")

        val SUMMARY_EN = TemplatePreset(
            id = "summary_en",
            name = "Standard IMRAD Summary (English)",
            kind = TemplateKind.SUMMARY,
            defaultPattern = summaryPattern(
                "Background", "Research objectives", "Methodology", "Results", "Discussion", "Conclusion",
                "Limitations and future work", "Overview", "Research type", "Keywords", "Reference"
            )
        )

        val SUMMARY_ID = TemplatePreset(
            id = "summary_id",
            name = "Ringkasan IMRAD Standar (Indonesia)",
            kind = TemplateKind.SUMMARY,
            defaultPattern = summaryPattern(
                "Latar belakang", "Tujuan penelitian", "Metodologi", "Hasil", "Pembahasan", "Kesimpulan",
                "Keterbatasan dan saran", "Gambaran umum", "Jenis penelitian", "Kata kunci", "Referensi"
            )
        )

        val BUILT_IN_BIBLIOGRAPHY: List<TemplatePreset> = listOf(APA7, IEEE, HARVARD, CHICAGO, SKRIPSI_ID)
        val BUILT_IN_SUMMARY: List<TemplatePreset> = listOf(SUMMARY_EN, SUMMARY_ID)
    }

    fun builtIns(): List<TemplatePreset> = BUILT_IN_BIBLIOGRAPHY + BUILT_IN_SUMMARY

    fun userPresets(): List<TemplatePreset> = store?.list() ?: emptyList()

    fun allPresets(kind: TemplateKind? = null): List<TemplatePreset> {
        val all = builtIns() + userPresets()
        return if (kind == null) all else all.filter { it.kind == kind }
    }

    fun findPreset(id: String): TemplatePreset? =
        builtIns().firstOrNull { it.id == id } ?: store?.get(id)

    fun savePreset(preset: TemplatePreset) {
        store?.save(preset)
    }

    fun deletePreset(id: String): Boolean = store?.delete(id) ?: false

    fun bibliographyEntry(data: CitationData, preset: TemplatePreset): FormattedText =
        FormattedText.fromMarked(BibliographyRenderer.renderMarked(data, preset))

    fun inText(data: CitationData, preset: TemplatePreset, narrative: Boolean = false): FormattedText =
        FormattedText.fromMarked(BibliographyRenderer.inTextMarked(data, preset, narrative))

    fun bibliography(items: List<CitationData>, preset: TemplatePreset, sort: Boolean = true): FormattedText {
        val prepared: List<CitationData> = if (preset.inText.kind == InTextKind.NUMERIC) {
            items.mapIndexed { i, d -> d.copy(index = i + 1) }
        } else {
            val base = items.map { it.copy(index = null) }
            if (sort) {
                base.sortedWith(
                    compareBy<CitationData>(
                        { it.authors.firstOrNull()?.family?.lowercase() ?: it.title.lowercase() },
                        { it.year ?: "" },
                        { it.title.lowercase() }
                    )
                )
            } else base
        }
        return FormattedText.fromMarked(prepared.joinToString("\n") { BibliographyRenderer.renderMarked(it, preset) })
    }

    fun resolveField(data: CitationData, preset: TemplatePreset, name: String, mod: String?): String? =
        BibliographyRenderer.resolve(data, preset, name, mod)

    fun renderMarked(data: CitationData, preset: TemplatePreset): String =
        BibliographyRenderer.renderMarked(data, preset)

    fun inTextMarked(data: CitationData, preset: TemplatePreset, narrative: Boolean): String =
        BibliographyRenderer.inTextMarked(data, preset, narrative)
}

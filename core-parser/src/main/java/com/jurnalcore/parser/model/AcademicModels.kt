package com.jurnalcore.parser.model

enum class PaperLanguage { ENGLISH, INDONESIAN, UNKNOWN }

enum class SectionType(val labelEn: String, val labelId: String) {
    ABSTRACT("Abstract", "Abstrak"),
    BACKGROUND("Background", "Latar Belakang"),
    OBJECTIVES("Research Objectives", "Tujuan Penelitian"),
    METHODOLOGY("Methodology", "Metodologi"),
    RESULTS("Results", "Hasil"),
    DISCUSSION("Discussion", "Pembahasan"),
    CONCLUSION("Conclusion", "Kesimpulan"),
    LIMITATIONS("Limitations & Future Work", "Keterbatasan & Saran"),
    REFERENCES("References", "Daftar Pustaka");

    fun label(language: PaperLanguage): String =
        if (language == PaperLanguage.INDONESIAN) labelId else labelEn
}

enum class ResearchType(val labelEn: String, val labelId: String) {
    QUALITATIVE("Qualitative", "Kualitatif"),
    QUANTITATIVE("Quantitative", "Kuantitatif"),
    MIXED_METHODS("Mixed-Methods", "Metode Campuran"),
    RESEARCH_AND_DEVELOPMENT("Research & Development (R&D)", "Penelitian Pengembangan (R&D)"),
    SYSTEMATIC_REVIEW("Systematic Review", "Tinjauan Pustaka Sistematis"),
    UNKNOWN("Not determined", "Belum teridentifikasi");

    fun label(language: PaperLanguage): String =
        if (language == PaperLanguage.INDONESIAN) labelId else labelEn
}

data class ResearchTypeResult(
    val type: ResearchType,
    val confidence: Double,
    val evidence: List<String>
)

data class Author(
    val given: String,
    val family: String,
    val affiliationMarkers: List<String> = emptyList(),
    val affiliations: List<String> = emptyList()
) {
    val fullName: String
        get() = if (given.isBlank()) family else "$given $family"

    fun initialLetters(): List<String> {
        val out = ArrayList<String>()
        for (tok in given.trim().split(Regex("\\s+"))) {
            val clean = tok.trim('.', ',')
            if (clean.isEmpty()) continue
            if (clean.length in 2..3 && clean.all { it.isUpperCase() }) {
                clean.forEach { out.add(it.toString()) }
                continue
            }
            for (piece in clean.split('-', '.')) {
                if (piece.isNotEmpty()) out.add(piece.substring(0, 1).uppercase())
            }
        }
        return out
    }

    fun initials(style: InitialsStyle): String {
        if (given.isBlank()) return ""
        val l = initialLetters()
        return when (style) {
            InitialsStyle.DOTTED_SPACED -> l.joinToString(" ") { "$it." }
            InitialsStyle.DOTTED_COMPACT -> l.joinToString("") { "$it." }
            InitialsStyle.PLAIN -> l.joinToString("")
            InitialsStyle.PLAIN_SPACED -> l.joinToString(" ")
            InitialsStyle.FULL -> given
        }
    }
}

data class PaperMetadata(
    val title: String = "",
    val authors: List<Author> = emptyList(),
    val year: Int? = null,
    val venue: String? = null,
    val sourceType: SourceType = SourceType.JOURNAL_ARTICLE,
    val volume: String? = null,
    val issue: String? = null,
    val pages: String? = null,
    val doi: String? = null,
    val language: PaperLanguage = PaperLanguage.UNKNOWN,
    val keywords: List<String> = emptyList(),
    val publisher: String? = null
)

data class SectionContent(
    val type: SectionType,
    val heading: String,
    val body: String
)

data class ParsedPaper(
    val metadata: PaperMetadata,
    val sections: Map<SectionType, SectionContent>,
    val extraSections: Map<String, String>,
    val researchType: ResearchTypeResult,
    val transcript: String,
    val references: List<String>,
    val warnings: List<String>
) {
    fun sectionText(type: SectionType): String = sections[type]?.body ?: ""
}

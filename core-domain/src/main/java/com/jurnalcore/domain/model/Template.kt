package com.jurnalcore.domain.model

data class TemplateSection(
    val key: String,
    val title: String,
    val level: Int = 1,
    val bodyTemplate: String = ""
)

data class TemplatePreset(
    val id: String,
    val name: String,
    val citationStyle: CitationStyle = CitationStyle.APA_7,
    /** Used when citationStyle == CUSTOM_THESIS_PRESET. Tokens: {n} {authors} {year} {title} {journal} {volume} {issue} {pages} {doi} */
    val customCitationPattern: String = "",
    val fontFamily: String = "Times New Roman",
    val fontSizePt: Int = 12,
    val lineSpacing: Double = 1.5,
    val numberHeadings: Boolean = false,
    val sections: List<TemplateSection> = emptyList(),
    val variables: Map<String, String> = emptyMap()
)

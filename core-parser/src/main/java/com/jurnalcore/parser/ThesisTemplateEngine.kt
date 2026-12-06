package com.jurnalcore.parser

import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.TemplatePreset
import com.jurnalcore.domain.model.TemplateSection

data class RenderedSection(
    val key: String,
    val title: String,
    val level: Int,
    val body: String
)

object ThesisTemplateEngine {

    val SLR_PRISMA = TemplatePreset(
        id = "slr_prisma",
        name = "Systematic Literature Review (PRISMA 2020)",
        citationStyle = CitationStyle.APA_7,
        fontFamily = "Times New Roman",
        fontSizePt = 12,
        lineSpacing = 1.5,
        numberHeadings = true,
        sections = listOf(
            TemplateSection(
                key = "abstract",
                title = "Abstract",
                level = 1,
                bodyTemplate = "This systematic literature review synthesizes findings from {included} included studies out of {identified} records identified across databases following the PRISMA 2020 guidelines."
            ),
            TemplateSection(
                key = "introduction",
                title = "1. Introduction",
                level = 1,
                bodyTemplate = "This review examines the current state of research on **{title}**. A structured synthesis of {paper_count} eligible primary studies was conducted to map empirical methodologies, core findings, and open research gaps."
            ),
            TemplateSection(
                key = "methods_prisma",
                title = "2. Methodology & Study Selection",
                level = 1,
                bodyTemplate = "A total of {identified} records were identified. After removing {duplicates} duplicate records, {screened} records underwent title and abstract screening ({excluded_screening} excluded). Subsequently, {full_text} full-text articles were assessed for eligibility ({excluded_full_text} excluded), resulting in {included} studies included in the final synthesis."
            ),
            TemplateSection(
                key = "results_studies",
                title = "3. Included Studies",
                level = 1,
                bodyTemplate = "The primary studies included in this review ({paper_count} papers) are listed below:"
            ),
            TemplateSection(
                key = "results_matrix",
                title = "4. Literature Matrix & Synthesis",
                level = 1,
                bodyTemplate = "Table 1 summarizes the objectives, research designs, datasets, key findings, and limitations across all synthesized studies."
            ),
            TemplateSection(
                key = "discussion_gaps",
                title = "5. Discussion & Research Gaps",
                level = 1,
                bodyTemplate = "Synthesis of the reviewed literature highlights recurring methodological patterns as well as unresolved research gaps for future investigation."
            ),
            TemplateSection(
                key = "conclusion",
                title = "6. Conclusion",
                level = 1,
                bodyTemplate = "Based on {paper_count} synthesized papers, this review consolidates key empirical insights and outlines actionable directions for subsequent studies."
            ),
            TemplateSection(
                key = "references",
                title = "References",
                level = 1,
                bodyTemplate = ""
            )
        )
    )

    val SKRIPSI_BAB2 = TemplatePreset(
        id = "skripsi_bab2",
        name = "Tinjauan Pustaka Skripsi (Indonesia)",
        citationStyle = CitationStyle.APA_7,
        fontFamily = "Times New Roman",
        fontSizePt = 12,
        lineSpacing = 1.5,
        numberHeadings = true,
        sections = listOf(
            TemplateSection(
                key = "pendahuluan",
                title = "2.1 Landasan Teori dan Konteks Kajian",
                level = 1,
                bodyTemplate = "Subbab ini menguraikan landasan konseptual dan perkembangan penelitian terdahulu yang relevan dengan topik **{title}** berdasarkan {paper_count} artikel ilmiah terpilih."
            ),
            TemplateSection(
                key = "methods_prisma",
                title = "2.2 Prosedur Seleksi Literatur (PRISMA)",
                level = 1,
                bodyTemplate = "Dari {identified} artikel yang teridentifikasi dan {duplicates} duplikat yang dihapus, dilakukan penyaringan terhadap {screened} artikel hingga diperoleh {included} studi utama yang dianalisis."
            ),
            TemplateSection(
                key = "results_matrix",
                title = "2.3 Matriks Penelitian Terdahulu",
                level = 1,
                bodyTemplate = "Ringkasan tujuan, metode, sampel, temuan utama, dan celah penelitian dari masing-masing studi disajikan pada matriks berikut."
            ),
            TemplateSection(
                key = "discussion_gaps",
                title = "2.4 Sintesis dan Celah Penelitian (Research Gap)",
                level = 1,
                bodyTemplate = "Berdasarkan pemetaan literatur di atas, terdapat beberapa celah penelitian yang menjadi dasar kebaruan penelitian ini."
            ),
            TemplateSection(
                key = "references",
                title = "Daftar Pustaka",
                level = 1,
                bodyTemplate = ""
            )
        )
    )

    val NARRATIVE_REVIEW = TemplatePreset(
        id = "narrative_review",
        name = "Narrative Literature Review (IEEE)",
        citationStyle = CitationStyle.IEEE,
        fontFamily = "Times New Roman",
        fontSizePt = 12,
        lineSpacing = 1.5,
        numberHeadings = true,
        sections = listOf(
            TemplateSection(
                key = "overview",
                title = "I. Overview",
                level = 1,
                bodyTemplate = "This report presents a structured synthesis of {paper_count} scholarly works related to **{title}**."
            ),
            TemplateSection(
                key = "results_studies",
                title = "II. Surveyed Literature",
                level = 1,
                bodyTemplate = "The following {paper_count} publications form the basis of this review:"
            ),
            TemplateSection(
                key = "results_matrix",
                title = "III. Comparative Matrix",
                level = 1,
                bodyTemplate = "A structured comparison of methodologies, datasets, and empirical findings is detailed below."
            ),
            TemplateSection(
                key = "discussion_gaps",
                title = "IV. Open Challenges & Future Directions",
                level = 1,
                bodyTemplate = "Key limitations and future research opportunities identified across the surveyed papers are summarized below."
            ),
            TemplateSection(
                key = "references",
                title = "References",
                level = 1,
                bodyTemplate = ""
            )
        )
    )

    val builtInPresets: List<TemplatePreset> = listOf(SLR_PRISMA, SKRIPSI_BAB2, NARRATIVE_REVIEW)

    fun preset(id: String): TemplatePreset =
        builtInPresets.firstOrNull { it.id == id } ?: SLR_PRISMA

    fun render(preset: TemplatePreset, variables: Map<String, String>): List<RenderedSection> {
        val allVars = preset.variables + variables
        return preset.sections.map { section ->
            RenderedSection(
                key = section.key,
                title = substitute(section.title, allVars),
                level = section.level,
                body = substitute(section.bodyTemplate, allVars)
            )
        }
    }

    private fun substitute(template: String, variables: Map<String, String>): String {
        if (template.isEmpty()) return ""
        var result = template
        for ((key, value) in variables) {
            result = result.replace("{$key}", value)
        }
        return result
    }
}

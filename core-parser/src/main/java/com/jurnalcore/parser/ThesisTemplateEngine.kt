package com.jurnalcore.parser

import com.jurnalcore.domain.model.CitationStyle
import com.jurnalcore.domain.model.TemplatePreset
import com.jurnalcore.domain.model.TemplateSection
import org.json.JSONArray
import org.json.JSONObject

data class RenderedSection(val key: String, val title: String, val level: Int, val body: String)

object ThesisTemplateEngine {
    private val PLACEHOLDER = Regex("\\{\\{\\s*([A-Za-z0-9_.-]+)\\s*\\}\\}")

    val builtInPresets: List<TemplatePreset> = listOf(
        TemplatePreset(
            id = "slr_prisma",
            name = "Systematic Literature Review (PRISMA 2020)",
            citationStyle = CitationStyle.APA_7,
            fontFamily = "Times New Roman",
            fontSizePt = 12,
            lineSpacing = 1.15,
            sections = listOf(
                TemplateSection("abstract", "Abstract", 1, "This systematic literature review ({{title}}) synthesises {{included}} studies selected following the PRISMA 2020 statement."),
                TemplateSection("introduction", "Introduction", 1, "[State the background, rationale and research questions of the review.]"),
                TemplateSection("methods", "Methods", 1, "The review followed the PRISMA 2020 guideline. {{identified}} records were identified and {{duplicates}} duplicates were removed before screening."),
                TemplateSection("methods_prisma", "Study Selection (PRISMA 2020)", 2, "{{screened}} records were screened by title and abstract and {{excluded_screening}} were excluded. {{full_text}} full-text reports were assessed and {{excluded_full_text}} were excluded, leaving {{included}} studies in the review."),
                TemplateSection("results", "Results", 1),
                TemplateSection("results_studies", "Included Studies", 2, "{{paper_count}} studies are summarised below."),
                TemplateSection("results_matrix", "Literature Matrix", 2),
                TemplateSection("discussion", "Discussion", 1),
                TemplateSection("discussion_gaps", "Research Gaps", 2),
                TemplateSection("conclusion", "Conclusion", 1, "[Summarise the main findings and recommendations for future research.]"),
                TemplateSection("references", "References", 1)
            )
        ),
        TemplatePreset(
            id = "ubp_skripsi_id",
            name = "Skripsi / Tugas Akhir (Bab I-V)",
            citationStyle = CitationStyle.APA_7,
            fontFamily = "Times New Roman",
            fontSizePt = 12,
            lineSpacing = 1.5,
            variables = mapOf("judul" to "[Judul Penelitian]"),
            sections = listOf(
                TemplateSection("bab1", "BAB I PENDAHULUAN", 1),
                TemplateSection("bab1_latar", "1.1 Latar Belakang", 2, "Latar belakang penelitian \"{{judul}}\" diuraikan di sini."),
                TemplateSection("bab1_rumusan", "1.2 Rumusan Masalah", 2),
                TemplateSection("bab1_tujuan", "1.3 Tujuan Penelitian", 2),
                TemplateSection("bab1_manfaat", "1.4 Manfaat Penelitian", 2),
                TemplateSection("bab2", "BAB II TINJAUAN PUSTAKA", 1),
                TemplateSection("bab3", "BAB III METODOLOGI PENELITIAN", 1),
                TemplateSection("bab4", "BAB IV HASIL DAN PEMBAHASAN", 1),
                TemplateSection("bab5", "BAB V PENUTUP", 1),
                TemplateSection("references", "DAFTAR PUSTAKA", 1)
            )
        ),
        TemplatePreset(
            id = "imrad_journal",
            name = "IMRAD Journal Article",
            citationStyle = CitationStyle.APA_7,
            fontFamily = "Times New Roman",
            fontSizePt = 12,
            lineSpacing = 1.5,
            numberHeadings = true,
            sections = listOf(
                TemplateSection("abstract", "Abstract", 1),
                TemplateSection("introduction", "Introduction", 1),
                TemplateSection("methods", "Methods", 1),
                TemplateSection("results", "Results", 1),
                TemplateSection("discussion", "Discussion", 1),
                TemplateSection("conclusion", "Conclusion", 1),
                TemplateSection("references", "References", 1)
            )
        ),
        TemplatePreset(
            id = "ieee_conference",
            name = "IEEE Conference Paper",
            citationStyle = CitationStyle.IEEE,
            fontFamily = "Times New Roman",
            fontSizePt = 10,
            lineSpacing = 1.0,
            numberHeadings = true,
            sections = listOf(
                TemplateSection("abstract", "Abstract", 1),
                TemplateSection("introduction", "Introduction", 1),
                TemplateSection("methods", "Methodology", 1),
                TemplateSection("results", "Results and Discussion", 1),
                TemplateSection("conclusion", "Conclusion", 1),
                TemplateSection("references", "References", 1)
            )
        )
    )

    fun preset(id: String): TemplatePreset = builtInPresets.firstOrNull { it.id == id } ?: builtInPresets.first()

    fun resolve(template: String, variables: Map<String, String>): String =
        PLACEHOLDER.replace(template) { match -> variables[match.groupValues[1]] ?: "[${match.groupValues[1]}]" }

    fun render(
        preset: TemplatePreset,
        variables: Map<String, String> = emptyMap(),
        content: Map<String, String> = emptyMap()
    ): List<RenderedSection> {
        val vars = preset.variables + variables
        var major = 0
        var minor = 0
        return preset.sections.map { section ->
            val numbering = if (preset.numberHeadings) {
                if (section.level <= 1) {
                    major++
                    minor = 0
                    "$major. "
                } else {
                    minor++
                    "$major.$minor "
                }
            } else {
                ""
            }
            RenderedSection(
                key = section.key,
                title = numbering + resolve(section.title, vars),
                level = section.level,
                body = content[section.key] ?: resolve(section.bodyTemplate, vars)
            )
        }
    }
}

object TemplatePresetCodec {
    fun toJson(preset: TemplatePreset): String {
        val obj = JSONObject()
            .put("id", preset.id)
            .put("name", preset.name)
            .put("citationStyle", preset.citationStyle.name)
            .put("customCitationPattern", preset.customCitationPattern)
            .put("fontFamily", preset.fontFamily)
            .put("fontSizePt", preset.fontSizePt)
            .put("lineSpacing", preset.lineSpacing)
            .put("numberHeadings", preset.numberHeadings)
        val sections = JSONArray()
        preset.sections.forEach {
            sections.put(
                JSONObject().put("key", it.key).put("title", it.title).put("level", it.level).put("body", it.bodyTemplate)
            )
        }
        obj.put("sections", sections)
        val vars = JSONObject()
        preset.variables.forEach { (k, v) -> vars.put(k, v) }
        obj.put("variables", vars)
        return obj.toString(2)
    }

    fun fromJson(json: String): TemplatePreset {
        val obj = JSONObject(json)
        val sectionsJson = obj.optJSONArray("sections") ?: JSONArray()
        val sections = (0 until sectionsJson.length()).map { i ->
            val s = sectionsJson.getJSONObject(i)
            TemplateSection(s.getString("key"), s.getString("title"), s.optInt("level", 1), s.optString("body", ""))
        }
        val varsJson = obj.optJSONObject("variables") ?: JSONObject()
        val vars = varsJson.keys().asSequence().associateWith { varsJson.getString(it) }
        return TemplatePreset(
            id = obj.getString("id"),
            name = obj.optString("name", obj.getString("id")),
            citationStyle = runCatching { CitationStyle.valueOf(obj.optString("citationStyle", "APA_7")) }
                .getOrDefault(CitationStyle.APA_7),
            customCitationPattern = obj.optString("customCitationPattern", ""),
            fontFamily = obj.optString("fontFamily", "Times New Roman"),
            fontSizePt = obj.optInt("fontSizePt", 12),
            lineSpacing = obj.optDouble("lineSpacing", 1.5),
            numberHeadings = obj.optBoolean("numberHeadings", false),
            sections = sections,
            variables = vars
        )
    }
}

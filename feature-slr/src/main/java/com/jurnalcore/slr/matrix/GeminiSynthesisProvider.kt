package com.jurnalcore.slr.matrix

import org.json.JSONArray
import org.json.JSONObject

/** Online cross-paper synthesis through a `core-ai` Gemini text client. */
class GeminiSynthesisProvider(
    private val client: GeminiTextClient,
    private val language: SynthesisLanguage = SynthesisLanguage.ID
) : SynthesisProvider {

    override suspend fun synthesize(rows: List<MatrixRow>): SynthesisNarrative {
        val raw = client.generate(buildPrompt(rows))
        return parse(raw)
    }

    internal fun buildPrompt(rows: List<MatrixRow>): String {
        val languageName = if (language == SynthesisLanguage.ID) "Indonesian (Bahasa Indonesia, formal academic register)" else "English (formal academic register)"
        val body = rows.joinToString("\n") { r ->
            "[${r.no}] ${r.authorsYear} | ${cut(r.titleSource)} | OBJECTIVE: ${cut(r.objective)} | METHOD: ${cut(r.methodology)} | " +
                "SAMPLE: ${cut(r.population)} | FINDINGS: ${cut(r.keyFindings)} | GAPS: ${cut(r.gapLimitations)}"
        }
        return """
            You are assisting with Chapter 2 (literature review) of a thesis. Below is a literature review matrix of ${rows.size} studies.
            Write a cross-paper synthesis in $languageName. Cite studies only as (Author, Year) using the "Author(s) & Year" column.
            Do not invent studies, numbers, or claims that are not supported by the matrix.

            Respond with ONE JSON object only, with no markdown fences and no commentary, using exactly this shape:
            {"commonThemes": ["..."], "contradictions": ["..."], "researchGaps": ["..."], "narrative": "..."}

            Rules:
            - commonThemes: 3 to 7 items, each naming a theme and the studies supporting it.
            - contradictions: 0 to 5 items describing conflicting findings between named studies.
            - researchGaps: 3 to 7 items grounded in the GAPS column and in what no study covers.
            - narrative: 2 to 4 coherent paragraphs suitable for a literature review.

            MATRIX:
            $body
        """.trimIndent()
    }

    internal fun parse(raw: String): SynthesisNarrative {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        require(start >= 0 && end > start) { "Gemini response did not contain a JSON object" }
        val obj = JSONObject(raw.substring(start, end + 1))
        return SynthesisNarrative(
            commonThemes = strings(obj.optJSONArray("commonThemes")),
            contradictions = strings(obj.optJSONArray("contradictions")),
            researchGaps = strings(obj.optJSONArray("researchGaps")),
            narrative = obj.optString("narrative", "").trim(),
            origin = SynthesisOrigin.ONLINE_GEMINI
        )
    }

    private fun strings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optString(it).trim() }.filter { it.isNotEmpty() }
    }

    private fun cut(text: String, max: Int = 260): String {
        val clean = text.replace('\n', ' ').trim()
        return if (clean.length <= max) clean else clean.take(max) + "…"
    }
}

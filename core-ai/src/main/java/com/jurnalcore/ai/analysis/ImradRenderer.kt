package com.jurnalcore.ai.analysis

import com.jurnalcore.ai.model.ImradAnalysis
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.MethodClass
import com.jurnalcore.ai.model.StatisticalFinding
import com.jurnalcore.ai.util.JsonUtil
import org.json.JSONObject
import java.util.Locale

object ImradRenderer {

    fun render(a: ImradAnalysis, language: LanguageCode): String {
        val id = language == LanguageCode.INDONESIAN
        val none = if (id) "Tidak dilaporkan secara eksplisit dalam teks." else "Not explicitly reported in the text."
        val sb = StringBuilder()

        fun heading(t: String) {
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(t.uppercase(Locale.ROOT)).append('\n')
        }

        fun field(label: String, value: String) {
            sb.append(label).append(": ").append(value.trim().ifEmpty { none }).append('\n')
        }

        fun bullets(items: List<String>) {
            if (items.isEmpty()) sb.append(none).append('\n')
            else items.forEach { sb.append("• ").append(it.trim()).append('\n') }
        }

        heading(if (id) "Analisis IMRAD Terstruktur" else "Structured IMRAD Analysis")
        sb.append(a.title.trim()).append('\n')

        heading(if (id) "1. Pendahuluan" else "1. Introduction")
        field(if (id) "Masalah penelitian" else "Research problem", a.researchProblem)
        field(if (id) "Tujuan" else "Objective", a.objective)
        field(if (id) "Ringkasan" else "Summary", a.introductionSummary)

        heading(if (id) "2. Metodologi" else "2. Methods")
        field(if (id) "Klasifikasi pendekatan" else "Methodology class", a.methodClass.label(language))
        field(if (id) "Desain" else "Design", a.methodDesign)
        field(if (id) "Partisipan / data" else "Participants / data", a.participantsOrData)
        field(if (id) "Instrumen" else "Instruments", a.instruments)
        field(if (id) "Teknik analisis" else "Analysis techniques", a.analysisTechniques.joinToString(", "))

        heading(if (id) "3. Hasil" else "3. Results")
        sb.append(if (id) "Temuan utama:" else "Key findings:").append('\n')
        bullets(a.keyFindings)
        sb.append(if (id) "Temuan statistik:" else "Statistical findings:").append('\n')
        if (a.statisticalFindings.isEmpty()) sb.append(none).append('\n')
        else a.statisticalFindings.forEach {
            sb.append("• ").append(it.statistic).append(" — ").append(it.value)
            if (it.interpretation.isNotBlank()) sb.append(" — ").append(it.interpretation.trim())
            sb.append('\n')
        }

        heading(if (id) "4. Pembahasan" else "4. Discussion")
        field(if (id) "Ringkasan" else "Summary", a.discussionSummary)
        sb.append(if (id) "Implikasi:" else "Implications:").append('\n')
        bullets(a.implications)
        sb.append(if (id) "Keterbatasan:" else "Limitations:").append('\n')
        bullets(a.limitations)

        heading(if (id) "5. Celah Penelitian & Penelitian Lanjutan" else "5. Research Gaps & Future Work")
        sb.append(if (id) "Celah penelitian:" else "Research gaps:").append('\n')
        bullets(a.researchGaps)
        sb.append(if (id) "Saran penelitian lanjutan:" else "Future work:").append('\n')
        bullets(a.futureWork)

        heading(if (id) "6. Kesimpulan" else "6. Conclusion")
        sb.append(a.conclusion.trim().ifEmpty { none }).append('\n')

        heading(if (id) "Kata Kunci" else "Keywords")
        sb.append(a.keywords.joinToString(", ").ifEmpty { none }).append('\n')

        return sb.toString().trim()
    }
}

object ImradJson {

    fun parse(json: JSONObject, fallbackTitle: String): ImradAnalysis {
        val method = runCatching { MethodClass.valueOf(json.optString("methodClass").uppercase(Locale.ROOT)) }
            .getOrDefault(MethodClass.UNKNOWN)
        val stats = JsonUtil.objects(json.optJSONArray("statisticalFindings")).map {
            StatisticalFinding(
                statistic = it.optString("statistic").trim(),
                value = it.optString("value").trim(),
                interpretation = it.optString("interpretation").trim()
            )
        }.filter { it.statistic.isNotEmpty() || it.value.isNotEmpty() }

        return ImradAnalysis(
            title = json.optString("title").trim().ifEmpty { fallbackTitle },
            researchProblem = json.optString("researchProblem").trim(),
            objective = json.optString("objective").trim(),
            introductionSummary = json.optString("introductionSummary").trim(),
            methodClass = method,
            methodDesign = json.optString("methodDesign").trim(),
            participantsOrData = json.optString("participantsOrData").trim(),
            instruments = json.optString("instruments").trim(),
            analysisTechniques = JsonUtil.strings(json.optJSONArray("analysisTechniques")),
            keyFindings = JsonUtil.strings(json.optJSONArray("keyFindings")),
            statisticalFindings = stats,
            discussionSummary = json.optString("discussionSummary").trim(),
            implications = JsonUtil.strings(json.optJSONArray("implications")),
            limitations = JsonUtil.strings(json.optJSONArray("limitations")),
            researchGaps = JsonUtil.strings(json.optJSONArray("researchGaps")),
            futureWork = JsonUtil.strings(json.optJSONArray("futureWork")),
            conclusion = json.optString("conclusion").trim(),
            keywords = JsonUtil.strings(json.optJSONArray("keywords"))
        )
    }
}

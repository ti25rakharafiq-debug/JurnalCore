package com.jurnalcore.slr.extract

import com.jurnalcore.slr.model.ResearchType
import com.jurnalcore.slr.spi.ParsedPaper
import java.util.Locale

/**
 * Deterministic, fully offline mapping from `core-parser` output
 * (IMRAD sections + TextRank sentences) to Literature Matrix fields.
 */
object PaperFieldExtractor {

    data class Extracted(
        val researchType: ResearchType,
        val objective: String,
        val methodology: String,
        val population: String,
        val keyFindings: String,
        val gaps: String,
        val hasEmpiricalMethod: Boolean
    )

    private val sentenceSplit = Regex("(?<=[.!?])\\s+(?=[A-Z0-9\"'(\\[])")
    private val spaces = Regex("\\s+")

    private val OBJECTIVE_CUES = listOf(
        "aim", "objective", "purpose", "this study", "this paper", "this research", "this article",
        "we investigate", "we examine", "we propose", "we analyze", "we analyse", "is to ",
        "bertujuan", "tujuan", "penelitian ini"
    )

    private val METHOD_CUES = listOf(
        "method", "design", "approach", "survey", "questionnaire", "interview", "experiment",
        "simulation", "case study", "regression", "stopwatch", "time study", "work sampling",
        "observation", "data were collected", "we collected", "analysis was", "systematic",
        "framework", "model", "metode", "kuesioner", "wawancara", "observasi", "dianalisis"
    )

    private val POPULATION_CUES = listOf(
        "participants", "respondents", "sample", "dataset", "data set", "subjects", "operators",
        "workers", "employees", "companies", "factories", "firms", "n =", "n=", "population",
        "records", "articles", "papers", "responden", "sampel", "populasi", "partisipan",
        "karyawan", "operator", "perusahaan"
    )

    private val FINDING_CUES = listOf(
        "found", "show", "result", "reveal", "indicate", "demonstrate", "significant", "improve",
        "reduc", "increas", "decreas", "conclude", "outperform", "hasil", "menunjukkan",
        "ditemukan", "disimpulkan", "meningkat", "menurun"
    )

    private val GAP_CUES = listOf(
        "limitation", "limited by", "future research", "future work", "further research",
        "further stud", "should be explored", "remains unclear", "lack of", "scarce", "few studies",
        "research gap", "did not consider", "beyond the scope", "small sample", "generaliz",
        "keterbatasan", "penelitian selanjutnya", "penelitian lebih lanjut", "tidak mencakup"
    )

    private val EMPIRICAL_CUES = listOf(
        "participants", "respondents", "questionnaire", "survey", "interview", "experiment",
        "case study", "data were collected", "we collected", "dataset", "sample size",
        "observation", "measured", "stopwatch", "time study", "simulation", "responden",
        "kuesioner", "wawancara", "observasi", "pengumpulan data"
    )

    private val QUANT_CUES = listOf(
        "regression", "anova", "t-test", "statistical", "survey", "questionnaire", "experiment",
        "simulation", "correlation", "structural equation", "p <", "p<", "stopwatch", "time study",
        "measurement", "quantitative", "likert", "sample size", "kuantitatif", "kuesioner", "regresi"
    )

    private val QUAL_CUES = listOf(
        "interview", "focus group", "thematic", "grounded theory", "ethnograph", "case study",
        "qualitative", "content analysis", "phenomenolog", "kualitatif", "wawancara"
    )

    private val SLR_CUES = listOf(
        "systematic literature review", "systematic review", "prisma", "meta-analysis",
        "scoping review", "bibliometric analysis", "tinjauan pustaka sistematis"
    )

    private val MIXED_CUES = listOf("mixed method", "mixed-method", "metode campuran")

    fun extract(p: ParsedPaper): Extracted {
        val abstractSentences = splitSentences(p.abstractText)
        val intro = splitSentences(p.imrad.introduction)
        val methods = splitSentences(p.imrad.methods)
        val results = splitSentences(p.imrad.results)
        val discussion = splitSentences(p.imrad.discussion)
        val conclusion = splitSentences(p.imrad.conclusion)
        val ranked = p.textRankSentences.map { spaces.replace(it, " ").trim() }.filter { it.isNotEmpty() }

        val classifierText = (p.title + " " + p.abstractText + " " + p.imrad.methods.take(6000))
            .lowercase(Locale.ROOT)
        val type = classifyResearchType(classifierText)

        val objectiveSentences = pick(abstractSentences + intro.takeLast(8), OBJECTIVE_CUES, 1)
            .ifEmpty { abstractSentences.take(1) }
            .ifEmpty { ranked.take(1) }

        val methodSentences = pick(methods.take(25) + abstractSentences, METHOD_CUES, 2)
            .ifEmpty { methods.take(1) }

        val populationSentences = pick(methods.take(30) + abstractSentences, POPULATION_CUES, 2)

        val findingSentences = pick(abstractSentences + results.take(30) + conclusion, FINDING_CUES, 2)
            .ifEmpty { ranked.take(2) }

        val gapSentences = pick(discussion + conclusion + intro.takeLast(5), GAP_CUES, 2)

        val empirical = type != ResearchType.SLR &&
            (type != ResearchType.UNKNOWN || EMPIRICAL_CUES.any { classifierText.contains(it) })

        return Extracted(
            researchType = type,
            objective = join(objectiveSentences),
            methodology = join(methodSentences),
            population = join(populationSentences),
            keyFindings = join(findingSentences),
            gaps = join(gapSentences),
            hasEmpiricalMethod = empirical
        )
    }

    fun classifyResearchType(textLower: String): ResearchType {
        if (SLR_CUES.any { textLower.contains(it) }) return ResearchType.SLR
        if (MIXED_CUES.any { textLower.contains(it) }) return ResearchType.MIXED
        val quant = QUANT_CUES.count { textLower.contains(it) }
        val qual = QUAL_CUES.count { textLower.contains(it) }
        return when {
            quant == 0 && qual == 0 -> ResearchType.UNKNOWN
            quant > 0 && qual > 0 && minOf(quant, qual) >= 2 -> ResearchType.MIXED
            quant >= qual -> ResearchType.QUANTITATIVE
            else -> ResearchType.QUALITATIVE
        }
    }

    fun splitSentences(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return spaces.replace(text, " ").trim()
            .split(sentenceSplit)
            .map { it.trim() }
            .filter { it.length in 25..900 }
    }

    private fun score(sentence: String, cues: List<String>): Int {
        val lower = sentence.lowercase(Locale.ROOT)
        return cues.count { lower.contains(it) }
    }

    private fun pick(sentences: List<String>, cues: List<String>, max: Int): List<String> {
        val scored = sentences.mapIndexed { index, s -> Triple(index, s, score(s, cues)) }
            .filter { it.third > 0 }
        return scored
            .sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenBy { it.first })
            .take(max)
            .sortedBy { it.first }
            .map { it.second }
    }

    private fun join(sentences: List<String>): String =
        sentences.joinToString(" ") { clip(it, 320) }

    private fun clip(text: String, max: Int): String {
        if (text.length <= max) return text
        val cut = text.take(max)
        val atSpace = if (cut.contains(' ')) cut.substringBeforeLast(' ') else cut
        return atSpace.trimEnd(',', ';', ':', ' ') + "…"
    }
}

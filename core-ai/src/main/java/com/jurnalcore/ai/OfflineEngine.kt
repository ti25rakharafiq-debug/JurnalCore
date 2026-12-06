package com.jurnalcore.ai

import com.jurnalcore.domain.model.ImradSections
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.parser.ImradExtractor
import com.jurnalcore.parser.ResearchGapHeuristics
import com.jurnalcore.parser.TextUtils
import kotlin.math.sqrt

class OfflineEngine(private val glossary: OfflineGlossary) {

    /** Extractive summary: top-scoring sentences by term frequency, returned in original order. */
    fun summarize(text: String, maxSentences: Int): String {
        val sentences = TextUtils.sentences(text)
        if (sentences.size <= maxSentences) return sentences.joinToString(" ")
        val tf = HashMap<String, Int>()
        sentences.forEach { s ->
            TextUtils.words(s).filter { it.length > 2 && it !in TextUtils.STOPWORDS }
                .forEach { tf[it] = (tf[it] ?: 0) + 1 }
        }
        val scored = sentences.mapIndexed { index, sentence ->
            val tokens = TextUtils.words(sentence).filter { it.length > 2 && it !in TextUtils.STOPWORDS }
            val base = if (tokens.isEmpty()) 0.0 else tokens.sumOf { (tf[it] ?: 0).toDouble() } / sqrt(tokens.size.toDouble())
            val positionBonus = if (index < 2) 1.15 else 1.0
            index to base * positionBonus
        }
        return scored.sortedByDescending { it.second }
            .take(maxSentences)
            .sortedBy { it.first }
            .joinToString(" ") { sentences[it.first] }
    }

    fun keywords(text: String, limit: Int = 8): List<String> =
        TextUtils.words(text).filter { it.length > 3 && it !in TextUtils.STOPWORDS }
            .groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(limit).map { it.key }

    fun translate(text: String, from: String, to: String): String = glossary.translate(text, from, to)

    fun researchGap(paper: PaperDocument): String = ResearchGapHeuristics.find(paper.imradSections)

    fun refine(raw: ImradSections): ImradSections {
        val objectives = raw.objectives.ifBlank { ImradExtractor.findObjectives("${raw.abstractText} ${raw.background}") }
        val type = raw.researchType.ifBlank {
            ImradExtractor.detectResearchType("${raw.methodology.ifBlank { raw.abstractText }} ${raw.abstractText}")
        }
        val limitations = raw.limitations.ifBlank { ImradExtractor.findLimitations("${raw.discussion} ${raw.conclusion}") }
        return raw.copy(objectives = objectives, researchType = type, limitations = limitations)
    }
}

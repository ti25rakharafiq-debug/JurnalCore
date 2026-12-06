package com.jurnalcore.ai.screening

import com.jurnalcore.ai.analysis.MethodClassifier
import com.jurnalcore.ai.model.AiEngine
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.MethodClass
import com.jurnalcore.ai.model.PaperDocument
import com.jurnalcore.ai.model.PrismaCriteria
import com.jurnalcore.ai.model.PrismaFlow
import com.jurnalcore.ai.model.PrismaReport
import com.jurnalcore.ai.model.ScreeningDecision
import com.jurnalcore.ai.model.ScreeningResult
import com.jurnalcore.ai.util.TextTools
import java.util.Locale

/** Deterministic PRISMA title/abstract screening used offline and as fallback for Gemini screening. */
class LocalPrismaScreener {

    private fun normTitle(t: String): String =
        t.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun normDoi(d: String?): String? =
        d?.trim()?.lowercase(Locale.ROOT)
            ?.removePrefix("[https://doi.org/](https://doi.org/)")
            ?.removePrefix("doi:")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    fun markDuplicates(papers: List<PaperDocument>): Set<String> {
        val seenDoi = HashSet<String>()
        val seenTitle = HashSet<String>()
        val dups = LinkedHashSet<String>()
        for (p in papers) {
            val doi = normDoi(p.doi)
            val title = normTitle(p.title)
            val isDup = (doi != null && doi in seenDoi) || (title.isNotEmpty() && title in seenTitle)
            if (isDup) {
                dups.add(p.id)
            } else {
                if (doi != null) seenDoi.add(doi)
                if (title.isNotEmpty()) seenTitle.add(title)
            }
        }
        return dups
    }

    fun duplicateResult(paper: PaperDocument, language: LanguageCode): ScreeningResult {
        val id = language == LanguageCode.INDONESIAN
        return ScreeningResult(
            paperId = paper.id,
            title = paper.title,
            decision = ScreeningDecision.EXCLUDE,
            reasons = listOf(
                if (id) "Duplikat dari entri lain (DOI atau judul sama)" else "Duplicate of another record (same DOI or title)"
            ),
            confidence = 1.0,
            engine = AiEngine.LOCAL,
            isDuplicate = true
        )
    }

    private fun languageOf(paper: PaperDocument): String =
        paper.language?.lowercase(Locale.ROOT)?.take(2)?.takeIf { it.isNotEmpty() }
            ?: TextTools.detectLanguage(paper.abstractText ?: paper.fullText.take(3000)).tag

    /** Metadata rules (year, language, method) that are always applied deterministically, even in online mode. */
    fun hardCheck(paper: PaperDocument, criteria: PrismaCriteria, language: LanguageCode): ScreeningResult? {
        val id = language == LanguageCode.INDONESIAN
        val reasons = ArrayList<String>()
        val year = paper.year
        val minY = criteria.minYear
        val maxY = criteria.maxYear
        if (year != null && minY != null && year < minY) {
            reasons.add(
                if (id) "Tahun terbit $year lebih lama dari batas minimum $minY"
                else "Publication year $year is earlier than the minimum $minY"
            )
        }
        if (year != null && maxY != null && year > maxY) {
            reasons.add(
                if (id) "Tahun terbit $year melebihi batas maksimum $maxY"
                else "Publication year $year is later than the maximum $maxY"
            )
        }
        if (criteria.languages.isNotEmpty()) {
            val tag = languageOf(paper)
            if (tag !in criteria.languages) {
                reasons.add(
                    if (id) "Bahasa publikasi ($tag) di luar kriteria" else "Publication language ($tag) is outside the criteria"
                )
            }
        }
        if (criteria.methods.isNotEmpty()) {
            val m = MethodClassifier.classify(paper)
            if (m != MethodClass.UNKNOWN && criteria.methods.none { m.satisfies(it) }) {
                reasons.add(
                    if (id) "Metode penelitian (${m.label(language)}) tidak sesuai kriteria"
                    else "Research method (${m.label(language)}) does not match the criteria"
                )
            }
        }
        if (reasons.isEmpty()) return null
        return ScreeningResult(paper.id, paper.title, ScreeningDecision.EXCLUDE, reasons, 0.95, AiEngine.LOCAL)
    }

    private fun coverage(text: String, tokens: Set<String>): Double {
        val t = TextTools.tokenize(text).toSet()
        if (t.isEmpty()) return 1.0
        return t.count { it in tokens }.toDouble() / t.size
    }

    private fun screeningTokens(p: PaperDocument): Set<String> {
        val body = p.abstractText?.takeIf { it.isNotBlank() } ?: p.fullText.take(3000)
        return TextTools.tokenize(p.title + " " + body + " " + p.keywords.joinToString(" ")).toHashSet()
    }

    fun softScreen(paper: PaperDocument, criteria: PrismaCriteria, language: LanguageCode): ScreeningResult {
        val id = language == LanguageCode.INDONESIAN
        val tokens = screeningTokens(paper)
        val reasons = ArrayList<String>()
        var uncertain = false

        if ((criteria.minYear != null || criteria.maxYear != null) && paper.year == null) {
            uncertain = true
            reasons.add(if (id) "Tahun terbit tidak diketahui" else "Publication year is unknown")
        }
        if (criteria.methods.isNotEmpty() && MethodClassifier.classify(paper) == MethodClass.UNKNOWN) {
            uncertain = true
            reasons.add(if (id) "Metode penelitian tidak dapat diklasifikasikan" else "Research method could not be classified")
        }

        val violated = criteria.exclusion.filter { it.isNotBlank() && coverage(it, tokens) >= 0.6 }
        if (violated.isNotEmpty()) {
            violated.forEach {
                reasons.add(if (id) "Memenuhi kriteria eksklusi: $it" else "Matches exclusion criterion: $it")
            }
            return ScreeningResult(paper.id, paper.title, ScreeningDecision.EXCLUDE, reasons, 0.8, AiEngine.LOCAL)
        }

        val inclusion = criteria.inclusion.filter { it.isNotBlank() }
        val incCov = inclusion.map { it to coverage(it, tokens) }
        val satisfied = incCov.filter { it.second >= 0.5 }.map { it.first }
        val unsatisfied = incCov.filter { it.second < 0.5 }.map { it.first }
        val ratio = if (inclusion.isEmpty()) null else satisfied.size.toDouble() / inclusion.size
        val rqCov = criteria.researchQuestion.takeIf { it.isNotBlank() }?.let { coverage(it, tokens) }

        satisfied.forEach { reasons.add(if (id) "Memenuhi kriteria inklusi: $it" else "Meets inclusion criterion: $it") }
        unsatisfied.forEach { reasons.add(if (id) "Tidak terbukti memenuhi kriteria inklusi: $it" else "Not shown to meet inclusion criterion: $it") }
        if (rqCov != null) {
            val pct = (rqCov * 100).toInt()
            reasons.add(
                if (id) "Kesesuaian dengan pertanyaan penelitian: $pct%" else "Match with the research question: $pct%"
            )
        }

        val covs = incCov.map { it.second } + listOfNotNull(rqCov)
        val avg = if (covs.isEmpty()) 0.5 else covs.average()

        var decision: ScreeningDecision
        var confidence: Double
        when {
            ratio != null && ratio < 0.5 -> {
                decision = ScreeningDecision.EXCLUDE
                confidence = 0.7
            }
            rqCov != null && rqCov < 0.1 -> {
                decision = ScreeningDecision.EXCLUDE
                confidence = 0.65
            }
            (ratio != null && ratio < 1.0) || (rqCov != null && rqCov < 0.25) -> {
                decision = ScreeningDecision.MAYBE
                confidence = 0.5
            }
            else -> {
                decision = ScreeningDecision.INCLUDE
                confidence = (0.6 + 0.3 * avg).coerceIn(0.0, 0.95)
            }
        }
        if (decision == ScreeningDecision.INCLUDE && uncertain) {
            decision = ScreeningDecision.MAYBE
            confidence = 0.5
        }
        return ScreeningResult(paper.id, paper.title, decision, reasons, confidence, AiEngine.LOCAL)
    }

    fun screenOne(paper: PaperDocument, criteria: PrismaCriteria, language: LanguageCode): ScreeningResult =
        hardCheck(paper, criteria, language) ?: softScreen(paper, criteria, language)

    fun screenAll(papers: List<PaperDocument>, criteria: PrismaCriteria, language: LanguageCode): PrismaReport {
        val dups = markDuplicates(papers)
        val results = papers.map {
            if (it.id in dups) duplicateResult(it, language) else screenOne(it, criteria, language)
        }
        return buildReport(criteria, results)
    }

    fun buildReport(criteria: PrismaCriteria, results: List<ScreeningResult>): PrismaReport {
        val duplicates = results.count { it.isDuplicate }
        val flow = PrismaFlow(
            identified = results.size,
            duplicatesRemoved = duplicates,
            screened = results.size - duplicates,
            excluded = results.count { !it.isDuplicate && it.decision == ScreeningDecision.EXCLUDE },
            uncertain = results.count { it.decision == ScreeningDecision.MAYBE },
            included = results.count { it.decision == ScreeningDecision.INCLUDE }
        )
        return PrismaReport(criteria, results, flow)
    }
}

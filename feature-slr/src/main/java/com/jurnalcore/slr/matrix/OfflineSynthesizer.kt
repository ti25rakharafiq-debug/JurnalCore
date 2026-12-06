package com.jurnalcore.slr.matrix

import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.util.TextNormalizer
import java.util.Locale
import kotlin.math.roundToInt

/** Deterministic cross-paper synthesis that works with no network access. */
class OfflineSynthesizer(private val language: SynthesisLanguage = SynthesisLanguage.ID) {

    private class GapGroup(val en: String, val id: String, val cues: List<String>)

    private val gapGroups = listOf(
        GapGroup(
            "small or non-representative samples",
            "sampel kecil atau kurang representatif",
            listOf("small sample", "limited sample", "sample size", "convenience sample", "non-probability", "sampel terbatas", "jumlah sampel")
        ),
        GapGroup(
            "single-case or single-context settings",
            "konteks kasus tunggal (satu perusahaan/lokasi)",
            listOf("single case", "one company", "one factory", "single company", "single site", "specific industry", "studi kasus tunggal", "satu perusahaan")
        ),
        GapGroup(
            "limited generalizability of findings",
            "generalisasi temuan yang terbatas",
            listOf("generaliz", "generalis", "digeneralisasi")
        ),
        GapGroup(
            "lack of longitudinal or long-term evidence",
            "minimnya bukti longitudinal atau jangka panjang",
            listOf("longitudinal", "long-term", "jangka panjang")
        ),
        GapGroup(
            "explicit calls for further research",
            "seruan eksplisit untuk penelitian lanjutan",
            listOf("future research", "further research", "future work", "further stud", "penelitian selanjutnya", "penelitian lebih lanjut")
        )
    )

    private val positiveCues = listOf(
        "significant improvement", "significantly improved", "improved", "reduced", "decreased",
        "effective", "positive effect", "significant positive", "meningkat", "menurun", "berpengaruh signifikan"
    )

    private val negativeCues = listOf(
        "no significant", "not significant", "did not", "no effect", "ineffective", "insufficient",
        "inconsistent", "negative effect", "tidak signifikan", "tidak berpengaruh"
    )

    private val stopwords = setOf(
        "study", "analysis", "using", "based", "approach", "effect", "effects", "review", "paper",
        "research", "towards", "toward", "between", "among", "their", "which", "during", "through",
        "about", "after", "before", "under", "case", "model", "models", "method", "methods",
        "penelitian", "analisis", "pengaruh", "terhadap", "dengan", "untuk", "dalam", "pada"
    )

    private fun t(en: String, id: String): String = if (language == SynthesisLanguage.EN) en else id

    fun synthesize(papers: List<PaperRecord>): SynthesisNarrative {
        val n = papers.size
        if (n == 0) {
            return SynthesisNarrative(emptyList(), emptyList(), emptyList(), "", SynthesisOrigin.OFFLINE_DETERMINISTIC)
        }

        val themes = topThemes(papers)
        val themeLines = ArrayList<String>()
        for ((keyword, count) in themes) {
            themeLines.add(
                t(
                    "\"$keyword\" appears in $count of $n studies (${pct(count, n)}%)",
                    "\"$keyword\" muncul pada $count dari $n studi (${pct(count, n)}%)"
                )
            )
        }
        val methodSummary = methodLine(papers)
        themeLines.add(methodSummary)
        val yearSummary = yearLine(papers)
        if (yearSummary != null) themeLines.add(yearSummary)

        val contradictions = contradictions(papers, themes.map { it.first }.take(4))
        val gaps = gapLines(papers)

        val years = papers.mapNotNull { it.year }
        val span = if (years.isEmpty()) "" else " (${years.min()}–${years.max()})"
        val themeText = if (themes.isEmpty()) {
            t("no dominant keyword", "tidak ada kata kunci dominan")
        } else {
            joinList(themes.take(4).map { "\"${it.first}\"" })
        }

        val narrative = buildString {
            append(
                t(
                    "The synthesis of $n studies$span shows that the most recurrent themes are $themeText. ",
                    "Sintesis terhadap $n studi$span menunjukkan bahwa tema yang paling sering muncul adalah $themeText. "
                )
            )
            append(methodSummary).append(". ")
            if (contradictions.isNotEmpty()) {
                append(
                    t(
                        "Potential inconsistencies were detected: ${contradictions.first()} ",
                        "Terindikasi temuan yang belum konsisten: ${contradictions.first()} "
                    )
                )
            } else {
                append(
                    t(
                        "No clear contradictions were detected across the reported findings. ",
                        "Tidak terdeteksi kontradiksi yang jelas pada temuan yang dilaporkan. "
                    )
                )
            }
            if (gaps.isNotEmpty()) {
                append(
                    t(
                        "The most frequently reported gaps are: ${gaps.take(3).joinToString("; ")}.",
                        "Celah penelitian yang paling sering dilaporkan adalah: ${gaps.take(3).joinToString("; ")}."
                    )
                )
            }
        }.trim()

        return SynthesisNarrative(themeLines, contradictions, gaps, narrative, SynthesisOrigin.OFFLINE_DETERMINISTIC)
    }

    private fun topThemes(papers: List<PaperRecord>): List<Pair<String, Int>> {
        val n = papers.size
        val minCount = if (n >= 10) 2 else 1

        val fromKeywords = HashMap<String, Int>()
        for (p in papers) {
            p.keywords.map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.length >= 3 }
                .distinct()
                .forEach { fromKeywords[it] = (fromKeywords[it] ?: 0) + 1 }
        }
        var ranked = fromKeywords.entries
            .filter { it.value >= minCount }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key to it.value }

        if (ranked.size < 3) {
            val fromTitles = HashMap<String, Int>()
            for (p in papers) {
                TextNormalizer.normalizeTitle(p.title).split(' ')
                    .filter { it.length >= 5 && it !in stopwords }
                    .distinct()
                    .forEach { fromTitles[it] = (fromTitles[it] ?: 0) + 1 }
            }
            val extra = fromTitles.entries
                .filter { it.value >= minCount && ranked.none { r -> r.first == it.key } }
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { it.key to it.value }
            ranked = ranked + extra
        }
        return ranked.take(6)
    }

    private fun methodLine(papers: List<PaperRecord>): String {
        val n = papers.size
        val distribution = papers.groupingBy { it.researchType }.eachCount().entries
            .sortedByDescending { it.value }
            .joinToString(", ") { "${it.key.label} ${it.value} (${pct(it.value, n)}%)" }
        return t("Research designs: $distribution", "Desain penelitian: $distribution")
    }

    private fun yearLine(papers: List<PaperRecord>): String? {
        val years = papers.mapNotNull { it.year }
        if (years.isEmpty()) return null
        val peak = years.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .first()
        return t(
            "Publication years span ${years.min()}–${years.max()}; most studies appeared in ${peak.key} (${peak.value})",
            "Tahun publikasi ${years.min()}–${years.max()}; terbanyak pada ${peak.key} (${peak.value} studi)"
        )
    }

    private fun contradictions(papers: List<PaperRecord>, keywords: List<String>): List<String> {
        val lines = ArrayList<String>()
        for (keyword in keywords) {
            val group = papers.filter {
                (it.title + " " + it.keywords.joinToString(" ")).lowercase(Locale.ROOT).contains(keyword)
            }
            if (group.size < 2) continue
            val negatives = group.filter { p ->
                val f = p.keyFindings.lowercase(Locale.ROOT)
                negativeCues.any { f.contains(it) }
            }
            val positives = group.filter { p ->
                val f = p.keyFindings.lowercase(Locale.ROOT)
                positiveCues.any { f.contains(it) } && negativeCues.none { f.contains(it) }
            }
            if (positives.isNotEmpty() && negatives.isNotEmpty()) {
                val pos = positives.take(3).joinToString(", ") { cite(it) }
                val neg = negatives.take(3).joinToString(", ") { cite(it) }
                lines.add(
                    t(
                        "On \"$keyword\", $pos report positive or significant effects whereas $neg report non-significant or negative results (heuristic detection).",
                        "Pada \"$keyword\", $pos melaporkan efek positif/signifikan sedangkan $neg melaporkan hasil tidak signifikan atau negatif (deteksi heuristik)."
                    )
                )
            }
            if (lines.size >= 3) break
        }
        return lines
    }

    private fun gapLines(papers: List<PaperRecord>): List<String> {
        val n = papers.size
        val lines = ArrayList<Pair<Int, String>>()
        for (group in gapGroups) {
            val count = papers.count { p ->
                val g = p.gaps.lowercase(Locale.ROOT)
                g.isNotBlank() && group.cues.any { g.contains(it) }
            }
            if (count > 0) {
                lines.add(count to t("$count of $n studies: ${group.en}", "$count dari $n studi: ${group.id}"))
            }
        }
        val result = lines.sortedByDescending { it.first }.map { it.second }.toMutableList()
        val silent = papers.count { it.gaps.isBlank() }
        if (silent > 0) {
            result.add(
                t(
                    "$silent of $n studies do not explicitly report limitations",
                    "$silent dari $n studi tidak melaporkan keterbatasan secara eksplisit"
                )
            )
        }
        return result.take(6)
    }

    private fun cite(p: PaperRecord): String {
        val surname = TextNormalizer.surnameOf(p.authors.firstOrNull().orEmpty()).ifBlank { "Anonymous" }
        return "$surname (${p.year ?: "n.d."})"
    }

    private fun pct(count: Int, total: Int): Int =
        if (total == 0) 0 else (count * 100.0 / total).roundToInt()

    private fun joinList(items: List<String>): String {
        if (items.isEmpty()) return ""
        if (items.size == 1) return items[0]
        val and = t("and", "dan")
        return items.dropLast(1).joinToString(", ") + " $and " + items.last()
    }
}

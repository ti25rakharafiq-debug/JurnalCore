package com.jurnalcore.ai.analysis

import com.jurnalcore.ai.model.ImradAnalysis
import com.jurnalcore.ai.model.ImradSection
import com.jurnalcore.ai.model.LanguageCode
import com.jurnalcore.ai.model.MethodClass
import com.jurnalcore.ai.model.PaperDocument
import com.jurnalcore.ai.model.StatisticalFinding
import com.jurnalcore.ai.util.AcademicTextCleaner
import com.jurnalcore.ai.util.SectionSplitter
import com.jurnalcore.ai.util.SplitSections
import com.jurnalcore.ai.util.TextRank
import com.jurnalcore.ai.util.TextTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Port for the deterministic offline IMRAD + TextRank engine.
 * The built-in implementation below is self-contained; an adapter around the
 * `core-parser` module can be injected into SemiAiOrchestrator instead.
 */
interface LocalAnalysisEngine {
    suspend fun analyze(paper: PaperDocument, language: LanguageCode): ImradAnalysis

    suspend fun summarizeSection(
        paper: PaperDocument,
        section: ImradSection?,
        language: LanguageCode,
        maxSentences: Int = 6
    ): String
}

class BuiltInLocalAnalysisEngine : LocalAnalysisEngine {

    private class Prepared(val text: String, val split: SplitSections) {
        fun sec(s: ImradSection): String = split.sections[s].orEmpty()
        fun body(): String = split.sections.filterKeys { it != ImradSection.REFERENCES }.values.joinToString("\n")
    }

    private fun prepare(paper: PaperDocument): Prepared {
        val t = AcademicTextCleaner.clean(paper.fullText)
        return Prepared(t, SectionSplitter.split(t))
    }

    override suspend fun analyze(paper: PaperDocument, language: LanguageCode): ImradAnalysis =
        withContext(Dispatchers.Default) { analyzeBlocking(paper) }

    override suspend fun summarizeSection(
        paper: PaperDocument,
        section: ImradSection?,
        language: LanguageCode,
        maxSentences: Int
    ): String = withContext(Dispatchers.Default) {
        val p = prepare(paper)
        val text = if (section == null) p.body() else p.sec(section)
        val sentences = TextRank.summarize(text, maxSentences)
        if (sentences.isEmpty()) {
            if (language == LanguageCode.INDONESIAN) {
                "Bagian \"${section?.label(language) ?: "makalah"}\" tidak ditemukan dalam teks jurnal ini."
            } else {
                "The \"${section?.label(language) ?: "paper"}\" section was not found in this paper's text."
            }
        } else {
            sentences.joinToString(" ")
        }
    }

    private fun analyzeBlocking(paper: PaperDocument): ImradAnalysis {
        val p = prepare(paper)
        val abstractText = paper.abstractText?.takeIf { it.isNotBlank() }
            ?: p.sec(ImradSection.ABSTRACT).ifBlank { p.sec(ImradSection.OTHER).take(2500) }
        val intro = p.sec(ImradSection.INTRODUCTION).ifBlank { abstractText }
        val methods = p.sec(ImradSection.METHODS)
        val results = p.sec(ImradSection.RESULTS)
        val discussion = p.sec(ImradSection.DISCUSSION).ifBlank { results }
        val conclusion = p.sec(ImradSection.CONCLUSION)
        val body = p.body()

        val abstractS = TextTools.splitSentences(abstractText)
        val introS = TextTools.splitSentences(intro)
        val methodS = TextTools.splitSentences(methods.ifBlank { body.take(30000) })
        val resultS = TextTools.splitSentences(results.ifBlank { abstractText })
        val discS = TextTools.splitSentences(discussion)
        val concS = TextTools.splitSentences(conclusion)
        val bodyS = TextTools.splitSentences(body)

        val methodClass = paper.methodHint?.takeIf { it != MethodClass.UNKNOWN }
            ?: MethodClassifier.classifyText(methods.ifBlank { abstractText + "\n" + body.take(12000) } + "\n" + abstractText)

        val problemCands = introS.filter { PROBLEM_CUE.containsMatchIn(it) && it.length in 30..450 }
        val problem = if (problemCands.isNotEmpty()) TextRank.topSentences(problemCands, 1).joinToString(" ")
        else TextRank.summarize(intro, 1).joinToString(" ")

        val objective = (abstractS + introS).filter { OBJECTIVE_CUE.containsMatchIn(it) && it.length in 30..450 }
            .distinct().take(2).joinToString(" ")

        val design = methodS.firstOrNull { DESIGN_CUE.containsMatchIn(it) && it.length in 30..450 }.orEmpty()
        val participants = methodS.firstOrNull { PARTICIPANT_CUE.containsMatchIn(it) && it.length in 30..450 }.orEmpty()
        val instruments = methodS.firstOrNull { INSTRUMENT_CUE.containsMatchIn(it) && it.length in 30..450 }.orEmpty()

        val techBasis = (methods + "\n" + results).lowercase(Locale.ROOT)
        val techniques = TECHNIQUES.filter { it.second.containsMatchIn(techBasis) }.map { it.first }

        val findingCands = TextRank.candidates(resultS)
        val cueFindings = findingCands.filter { FINDING_CUE.containsMatchIn(it) || it.any { c -> c.isDigit() } }
        val findings = TextRank.topSentences(if (cueFindings.size >= 3) cueFindings else findingCands, 5)

        val stats = extractStatistics(resultS + abstractS.filter { s -> s.any { it.isDigit() } })

        val discussionSummary = TextRank.summarize(discussion, 2).joinToString(" ")
        val implications = pick(discS + concS, IMPLICATION_CUE, 3)
        val limitations = pick(discS + concS + bodyS.takeLast(400), LIMITATION_CUE, 3)
        val gaps = pick(abstractS + introS, GAP_CUE, 3)
        val future = pick(discS + concS + bodyS, FUTURE_CUE, 3)
        val conclusionText = if (concS.isNotEmpty()) TextRank.summarize(conclusion, 2).joinToString(" ")
        else discS.takeLast(2).joinToString(" ")

        return ImradAnalysis(
            title = paper.title,
            researchProblem = problem,
            objective = objective,
            introductionSummary = TextRank.summarize(intro, 2).joinToString(" "),
            methodClass = methodClass,
            methodDesign = design,
            participantsOrData = participants,
            instruments = instruments,
            analysisTechniques = techniques,
            keyFindings = findings,
            statisticalFindings = stats,
            discussionSummary = discussionSummary,
            implications = implications,
            limitations = limitations,
            researchGaps = gaps,
            futureWork = future,
            conclusion = conclusionText,
            keywords = extractKeywords(paper, p.text)
        )
    }

    private fun pick(sentences: List<String>, cue: Regex, limit: Int): List<String> =
        sentences.filter { cue.containsMatchIn(it) && it.length in 30..450 }.distinct().take(limit)

    private fun extractStatistics(sentences: List<String>): List<StatisticalFinding> {
        data class Hit(val sentence: String, val labels: List<String>, val values: List<String>)
        val hits = ArrayList<Hit>()
        for (s in sentences) {
            val labels = ArrayList<String>()
            val values = ArrayList<String>()
            for ((label, regex) in STAT_PATTERNS) {
                val found = regex.findAll(s).map { it.value.trim() }.toList()
                if (found.isNotEmpty()) {
                    labels.add(label)
                    values.addAll(found)
                }
            }
            if (labels.isNotEmpty()) hits.add(Hit(s, labels, values.distinct().take(6)))
        }
        return hits.sortedByDescending { it.labels.size }
            .distinctBy { it.sentence }
            .take(8)
            .map {
                StatisticalFinding(
                    statistic = it.labels.joinToString(", "),
                    value = it.values.joinToString("; "),
                    interpretation = it.sentence.take(280)
                )
            }
    }

    private fun extractKeywords(paper: PaperDocument, text: String): List<String> {
        if (paper.keywords.isNotEmpty()) return paper.keywords.take(10)
        KEYWORD_LINE.find(text)?.let { m ->
            val items = m.groupValues[2].split(Regex("[,;·•]")).map { it.trim().trimEnd('.') }
                .filter { it.length in 2..60 }
            if (items.isNotEmpty()) return items.take(10)
        }
        val counts = HashMap<String, Int>()
        for (w in TextTools.rawTokens(text)) {
            if (w.length < 5 || w in TextTools.STOPWORDS || w in GENERIC_WORDS || w.all { it.isDigit() }) continue
            counts.merge(w, 1) { a, b -> a + b }
        }
        return counts.entries.sortedByDescending { it.value }.take(8).map { it.key }
    }

    companion object {
        private val IC = RegexOption.IGNORE_CASE

        private val PROBLEM_CUE = Regex(
            "problem|challenge|however|gap|issue|lack|difficult|masalah|tantangan|namun|kendala|kesenjangan|permasalahan", IC
        )
        private val OBJECTIVE_CUE = Regex(
            "\\b(aim|aims|objective|objectives|purpose|goal|this study|this paper|this research|this article|" +
                "we (?:investigate|examine|propose|aim|explore|analy[sz]e)|tujuan|bertujuan|penelitian ini|studi ini|artikel ini)\\b", IC
        )
        private val DESIGN_CUE = Regex(
            "\\b(design|approach|we conducted|this study (?:used|employed|adopted)|was conducted|desain|pendekatan|" +
                "penelitian ini (?:menggunakan|dilakukan)|metode yang digunakan)\\b", IC
        )
        private val PARTICIPANT_CUE = Regex(
            "\\b(participants?|respondents?|samples?|subjects?|dataset|data were collected|n\\s*=|responden|partisipan|" +
                "sampel|populasi|informan|peserta)\\b", IC
        )
        private val INSTRUMENT_CUE = Regex(
            "\\b(questionnaire|instrument|scale|interview|survey|measure|tool|software|spss|nvivo|kuesioner|angket|" +
                "wawancara|skala|observasi|alat ukur)\\b", IC
        )
        private val FINDING_CUE = Regex(
            "significant|signifikan|found|menunjukkan|showed|revealed|increase|decrease|higher|lower|correlat|" +
                "berpengaruh|terdapat|indicated|demonstrated|ditemukan|meningkat|menurun", IC
        )
        private val IMPLICATION_CUE = Regex(
            "implication|implikasi|suggests?|contribut|practical|theoretical|memberikan kontribusi|menyarankan|" +
                "recommend|rekomendasi", IC
        )
        private val LIMITATION_CUE = Regex(
            "limitation|limitations|keterbatasan|limited by|small sample|cannot be generali[sz]ed|" +
                "tidak dapat digeneralisasi|caveat|constraint", IC
        )
        private val GAP_CUE = Regex(
            "few studies|little research|limited research|remains? unclear|has not been|have not been|lack of|scarce|" +
                "\\bgap\\b|understudied|underexplored|belum banyak|belum ada|masih terbatas|kesenjangan|research gap|" +
                "kurangnya|minim", IC
        )
        private val FUTURE_CUE = Regex(
            "future research|future work|future studies|further research|further studies|penelitian selanjutnya|" +
                "penelitian mendatang|studi lanjutan|penelitian lebih lanjut|disarankan untuk penelitian", IC
        )
        private val KEYWORD_LINE = Regex("(?im)^\\s*(keywords?|kata kunci)\\s*[:\\-—]\\s*(.+)$")

        private val GENERIC_WORDS = setOf(
            "study", "paper", "results", "research", "using", "based", "also", "used", "analysis", "table", "figure",
            "penelitian", "hasil", "dengan", "dalam", "adalah", "dapat", "yang", "pada", "article", "journal", "data"
        )

        private val TECHNIQUES: List<Pair<String, Regex>> = listOf(
            "Regression" to Regex("regress|regresi"),
            "ANOVA" to Regex("anova"),
            "t-test" to Regex("t-test|uji[- ]t\\b|t test"),
            "Chi-square" to Regex("chi-?square|chi square|khi kuadrat"),
            "Correlation" to Regex("correlation|korelasi|pearson|spearman"),
            "SEM / PLS-SEM" to Regex("structural equation|\\bsem\\b|pls-sem|smartpls"),
            "Factor analysis" to Regex("factor analysis|analisis faktor|\\befa\\b|\\bcfa\\b"),
            "Thematic analysis" to Regex("thematic analysis|analisis tematik"),
            "Content analysis" to Regex("content analysis|analisis isi"),
            "Grounded theory" to Regex("grounded theory"),
            "Descriptive statistics" to Regex("descriptive statistic|statistik deskriptif"),
            "Nonparametric tests" to Regex("mann-whitney|wilcoxon|kruskal"),
            "Cronbach's alpha" to Regex("cronbach"),
            "Machine learning" to Regex("machine learning|deep learning|neural network|random forest|\\bsvm\\b"),
            "Meta-analysis" to Regex("meta-analysis|meta-analisis"),
            "Triangulation" to Regex("triangulat")
        )

        private val STAT_PATTERNS: List<Pair<String, Regex>> = listOf(
            "p-value" to Regex("""\bp\s*[<=>≤≥]\s*0?\.\d+(?:[eE]-?\d+)?""", RegexOption.IGNORE_CASE),
            "correlation (r)" to Regex("""\br\s*\(?\d*\)?\s*=\s*[-−–]?0?\.\d+"""),
            "t-test" to Regex("""\bt\s*\(\d+(?:\.\d+)?\)\s*=\s*[-−–]?\d+(?:\.\d+)?"""),
            "F-test" to Regex("""\bF\s*\(\d+\s*,\s*\d+\)\s*=\s*\d+(?:\.\d+)?"""),
            "chi-square" to Regex(
                """(?:χ2|χ²|chi-square|chi square)\s*(?:\(\d+(?:,\s*N\s*=\s*\d+)?\))?\s*=\s*\d+(?:\.\d+)?""",
                RegexOption.IGNORE_CASE
            ),
            "R-squared" to Regex("""\bR\s*(?:2|²)\s*=\s*0?\.\d+""", RegexOption.IGNORE_CASE),
            "beta" to Regex("""[βΒ]\s*=\s*[-−–]?0?\.\d+"""),
            "effect size (d)" to Regex("""\b[Cc]ohen'?s?\s*d\s*=\s*[-−–]?\d*\.?\d+|\bd\s*=\s*[-−–]?\d*\.\d+"""),
            "confidence interval" to Regex("""\b\d{2}\s*%\s*CI\s*[\[(][^\])]{3,30}[\])]""", RegexOption.IGNORE_CASE),
            "sample size" to Regex("""\b[Nn]\s*=\s*\d[\d,]*"""),
            "mean / SD" to Regex("""\b(?:M|SD|Mean)\s*=\s*[-−–]?\d+(?:\.\d+)?"""),
            "percentage" to Regex("""\b\d+(?:[.,]\d+)?\s?%""")
        )
    }
}

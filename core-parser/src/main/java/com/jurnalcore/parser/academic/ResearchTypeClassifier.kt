package com.jurnalcore.parser.academic

import com.jurnalcore.parser.model.ResearchType
import com.jurnalcore.parser.model.ResearchTypeResult
import kotlin.math.min

object ResearchTypeClassifier {

    private val SLR_TERMS = listOf(
        "systematic literature review", "systematic review", "prisma", "meta-analysis", "meta analysis",
        "scoping review", "bibliometric analysis", "inclusion criteria", "exclusion criteria",
        "tinjauan pustaka sistematis", "studi literatur sistematis", "kriteria inklusi", "kriteria eksklusi",
        "scopus", "web of science", "ieee xplore"
    )

    private val RND_TERMS = listOf(
        "research and development", "r&d", "addie", "borg and gall", "borg & gall", "4-d model", "4d model",
        "waterfall", "agile", "scrum", "prototyping", "prototype", "system usability scale", "black box testing",
        "penelitian pengembangan", "pengembangan sistem", "pengembangan media", "uji kelayakan", "validasi ahli"
    )

    private val MIXED_TERMS = listOf(
        "mixed method", "mixed-method", "mixed methods", "sequential explanatory", "sequential exploratory",
        "convergent parallel", "triangulation design", "metode campuran", "kombinasi kuantitatif dan kualitatif"
    )

    private val QUANT_TERMS = listOf(
        "quantitative", "kuantitatif", "regression", "regresi", "anova", "t-test", "uji t", "chi-square",
        "correlation", "korelasi", "spss", "smartpls", "sem-pls", "structural equation", "likert",
        "questionnaire", "kuesioner", "angket", "hypothesis", "hipotesis", "p-value", "p <", "significance",
        "signifikansi", "standard deviation", "standar deviasi", "population and sample", "populasi dan sampel",
        "purposive sampling", "random sampling", "slovin", "accuracy", "precision", "recall", "f1-score", "rmse"
    )

    private val QUAL_TERMS = listOf(
        "qualitative", "kualitatif", "phenomenology", "fenomenologi", "ethnography", "etnografi",
        "grounded theory", "case study", "studi kasus", "narrative inquiry", "thematic analysis",
        "analisis tematik", "content analysis", "analisis isi", "in-depth interview", "wawancara mendalam",
        "semi-structured interview", "wawancara semi terstruktur", "focus group discussion", "fgd",
        "participant observation", "observasi partisipan", "informant", "informan", "nvivo", "atlas.ti",
        "triangulation", "triangulasi", "miles and huberman", "miles & huberman", "deskriptif kualitatif"
    )

    private fun scoreTerms(primary: String, secondary: String, terms: List<String>, evidenceOut: MutableList<String>): Double {
        var score = 0.0
        for (term in terms) {
            val re = Regex("""\b${Regex.escape(term)}\b""", RegexOption.IGNORE_CASE)
            val pHits = re.findAll(primary).count()
            val sHits = re.findAll(secondary).count()
            if (pHits > 0 || sHits > 0) {
                score += pHits * 2.0 + sHits * 0.75
                if (evidenceOut.size < 6) evidenceOut.add(term)
            }
        }
        return score
    }

    fun classify(primary: String, secondary: String): ResearchTypeResult {
        val pLow = primary.lowercase()
        val sLow = secondary.lowercase()

        val slrEv = ArrayList<String>()
        val rndEv = ArrayList<String>()
        val mixEv = ArrayList<String>()
        val quantEv = ArrayList<String>()
        val qualEv = ArrayList<String>()

        val slrScore = scoreTerms(pLow, sLow, SLR_TERMS, slrEv)
        val rndScore = scoreTerms(pLow, sLow, RND_TERMS, rndEv)
        val mixScore = scoreTerms(pLow, sLow, MIXED_TERMS, mixEv)
        val quantScore = scoreTerms(pLow, sLow, QUANT_TERMS, quantEv)
        val qualScore = scoreTerms(pLow, sLow, QUAL_TERMS, qualEv)

        if (slrScore >= 4.0 && slrScore >= quantScore && slrScore >= qualScore) {
            return ResearchTypeResult(ResearchType.SYSTEMATIC_REVIEW, min(0.98, 0.55 + slrScore * 0.05), slrEv)
        }
        if (rndScore >= 4.0 && rndScore >= quantScore * 0.8 && rndScore >= qualScore * 0.8) {
            return ResearchTypeResult(ResearchType.RESEARCH_AND_DEVELOPMENT, min(0.96, 0.55 + rndScore * 0.05), rndEv)
        }
        if (mixScore >= 2.0 || (quantScore >= 4.5 && qualScore >= 4.5 && min(quantScore, qualScore) >= 0.55 * maxOf(quantScore, qualScore))) {
            val combined = (mixEv + quantEv.take(2) + qualEv.take(2)).distinct()
            return ResearchTypeResult(ResearchType.MIXED_METHODS, min(0.94, 0.55 + (mixScore + min(quantScore, qualScore)) * 0.04), combined)
        }
        if (quantScore > qualScore && quantScore >= 2.0) {
            val ratio = quantScore / (quantScore + qualScore + 1.0)
            return ResearchTypeResult(ResearchType.QUANTITATIVE, min(0.97, 0.50 + ratio * 0.45), quantEv)
        }
        if (qualScore > quantScore && qualScore >= 2.0) {
            val ratio = qualScore / (quantScore + qualScore + 1.0)
            return ResearchTypeResult(ResearchType.QUALITATIVE, min(0.97, 0.50 + ratio * 0.45), qualEv)
        }

        return ResearchTypeResult(ResearchType.UNKNOWN, 0.0, emptyList())
    }
}

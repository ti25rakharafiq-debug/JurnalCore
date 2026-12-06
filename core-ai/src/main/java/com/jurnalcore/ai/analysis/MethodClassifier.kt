package com.jurnalcore.ai.analysis

import com.jurnalcore.ai.model.ImradSection
import com.jurnalcore.ai.model.MethodClass
import com.jurnalcore.ai.model.PaperDocument
import com.jurnalcore.ai.util.SectionSplitter
import java.util.Locale

object MethodClassifier {

    private val QUANT = Regex(
        "questionnaire|survey|regression|anova|t-test|statistical|spss|correlation|hypothes|likert|kuesioner|angket|" +
            "regresi|statistik|hipotesis|kuantitatif|quantitative|sample size|cronbach"
    )
    private val QUAL = Regex(
        "interview|thematic|grounded theory|ethnograph|phenomenolog|focus group|qualitative|wawancara|kualitatif|" +
            "fenomenologi|etnografi|observasi|nvivo|informan"
    )
    private val MIXED = Regex(
        "mixed[- ]methods?|metode campuran|penelitian campuran|explanatory sequential|exploratory sequential|convergent design"
    )
    private val SYSTEMATIC = Regex(
        "systematic review|meta-analysis|meta-analisis|prisma|scoping review|literature review|systematic literature|" +
            "tinjauan pustaka sistematis|kajian literatur|studi literatur|tinjauan sistematis"
    )
    private val EXPERIMENT = Regex(
        "experiment|randomi[sz]ed|control group|treatment group|quasi-experiment|eksperimen|kelompok kontrol|pre-?test|post-?test"
    )
    private val SURVEY = Regex("survey|cross-sectional|survei")
    private val CASE = Regex("case study|studi kasus")
    private val THEORY = Regex("conceptual paper|theoretical paper|kajian teoretis|conceptual analysis|artikel konseptual")

    fun classify(paper: PaperDocument): MethodClass {
        paper.methodHint?.takeIf { it != MethodClass.UNKNOWN }?.let { return it }
        val raw = paper.fullText
        val split = SectionSplitter.split(raw)
        val methods = split.sections[ImradSection.METHODS].orEmpty()
        val basis = if (split.headingsDetected && methods.isNotBlank()) methods.take(20000) else raw.take(15000)
        return classifyText(paper.abstractText.orEmpty() + "\n" + basis)
    }

    fun classifyText(text: String): MethodClass {
        val t = text.lowercase(Locale.ROOT)
        fun count(r: Regex) = r.findAll(t).count()
        val mixed = count(MIXED)
        val sys = count(SYSTEMATIC)
        val exp = count(EXPERIMENT)
        val surv = count(SURVEY)
        val cs = count(CASE)
        val quant = count(QUANT)
        val qual = count(QUAL)
        val theo = count(THEORY)
        return when {
            mixed >= 1 -> MethodClass.MIXED_METHODS
            sys >= 2 || (sys >= 1 && quant + qual < 3) -> MethodClass.SYSTEMATIC_REVIEW
            quant >= 3 && qual >= 3 && minOf(quant, qual) * 2 >= maxOf(quant, qual) -> MethodClass.MIXED_METHODS
            exp >= 2 && exp >= qual -> MethodClass.EXPERIMENTAL
            cs >= 2 && cs >= quant -> MethodClass.CASE_STUDY
            surv >= 2 && quant >= qual -> MethodClass.SURVEY
            quant > qual && quant >= 1 -> MethodClass.QUANTITATIVE
            qual > quant && qual >= 1 -> MethodClass.QUALITATIVE
            quant == qual && quant >= 1 -> MethodClass.QUANTITATIVE
            theo >= 1 -> MethodClass.THEORETICAL
            else -> MethodClass.UNKNOWN
        }
    }
}

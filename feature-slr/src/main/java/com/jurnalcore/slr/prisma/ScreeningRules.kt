package com.jurnalcore.slr.prisma

import com.jurnalcore.slr.model.ExclusionReasons
import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.model.ResearchType
import java.util.Locale

sealed class RuleVerdict {
    object Pass : RuleVerdict()
    data class Exclude(val reason: String) : RuleVerdict()
    data class Undetermined(val note: String) : RuleVerdict()
}

interface ScreeningRule {
    val name: String
    fun evaluate(paper: PaperRecord, config: PrismaConfig): RuleVerdict
}

class YearRangeRule : ScreeningRule {
    override val name = "Publication year range"

    override fun evaluate(paper: PaperRecord, config: PrismaConfig): RuleVerdict {
        val year = paper.year ?: return RuleVerdict.Undetermined("Missing publication year")
        return if (year in config.yearMin..config.yearMax) {
            RuleVerdict.Pass
        } else {
            RuleVerdict.Exclude(ExclusionReasons.WRONG_YEAR)
        }
    }
}

class EmpiricalMethodRule : ScreeningRule {
    override val name = "Empirical methodology present"

    override fun evaluate(paper: PaperRecord, config: PrismaConfig): RuleVerdict {
        if (!config.requireEmpirical) return RuleVerdict.Pass
        if (paper.researchType == ResearchType.SLR && config.allowReviews) return RuleVerdict.Pass
        if (paper.methodology.isBlank() && paper.abstractText.isBlank()) {
            return RuleVerdict.Undetermined("No methodology or abstract text could be extracted")
        }
        return if (paper.hasEmpiricalMethod) RuleVerdict.Pass else RuleVerdict.Exclude(ExclusionReasons.NON_EMPIRICAL)
    }
}

class PopulationKeywordRule : ScreeningRule {
    override val name = "Irrelevant population keywords"

    override fun evaluate(paper: PaperRecord, config: PrismaConfig): RuleVerdict {
        if (config.excludedPopulationKeywords.isEmpty()) return RuleVerdict.Pass
        val haystack = (paper.title + " " + paper.abstractText + " " + paper.population).lowercase(Locale.ROOT)
        val hit = config.excludedPopulationKeywords.any { haystack.contains(it.trim().lowercase(Locale.ROOT)) }
        return if (hit) RuleVerdict.Exclude(ExclusionReasons.IRRELEVANT_POPULATION) else RuleVerdict.Pass
    }
}

class TopicKeywordRule : ScreeningRule {
    override val name = "Required topic keywords"

    override fun evaluate(paper: PaperRecord, config: PrismaConfig): RuleVerdict {
        if (config.requiredTopicKeywords.isEmpty()) return RuleVerdict.Pass
        val haystack = (paper.title + " " + paper.abstractText + " " + paper.keywords.joinToString(" "))
            .lowercase(Locale.ROOT)
        if (haystack.isBlank()) return RuleVerdict.Undetermined("No title, abstract or keywords available")
        val hit = config.requiredTopicKeywords.any { haystack.contains(it.trim().lowercase(Locale.ROOT)) }
        return if (hit) RuleVerdict.Pass else RuleVerdict.Exclude(ExclusionReasons.IRRELEVANT_TOPIC)
    }
}

object DefaultScreeningRules {
    fun all(): List<ScreeningRule> = listOf(
        YearRangeRule(),
        EmpiricalMethodRule(),
        PopulationKeywordRule(),
        TopicKeywordRule()
    )
}

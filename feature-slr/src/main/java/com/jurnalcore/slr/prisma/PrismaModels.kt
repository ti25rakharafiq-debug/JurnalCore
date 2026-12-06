package com.jurnalcore.slr.prisma

import com.jurnalcore.slr.model.ResearchType
import org.json.JSONArray
import org.json.JSONObject

enum class PrismaStage(val label: String) {
    IDENTIFICATION("Identification"),
    SCREENING("Screening"),
    ELIGIBILITY("Eligibility"),
    INCLUDED("Included")
}

data class PrismaConfig(
    val yearMin: Int = 2020,
    val yearMax: Int = 2026,
    val requireEmpirical: Boolean = true,
    val allowReviews: Boolean = true,
    val excludedPopulationKeywords: List<String> = emptyList(),
    val requiredTopicKeywords: List<String> = emptyList()
) {
    fun toJson(): String {
        val o = JSONObject()
        o.put("yearMin", yearMin)
        o.put("yearMax", yearMax)
        o.put("requireEmpirical", requireEmpirical)
        o.put("allowReviews", allowReviews)
        o.put("excludedPopulationKeywords", JSONArray(excludedPopulationKeywords))
        o.put("requiredTopicKeywords", JSONArray(requiredTopicKeywords))
        return o.toString()
    }

    companion object {
        fun fromJson(raw: String?): PrismaConfig {
            if (raw.isNullOrBlank()) return PrismaConfig()
            return try {
                val o = JSONObject(raw)
                PrismaConfig(
                    yearMin = o.optInt("yearMin", 2020),
                    yearMax = o.optInt("yearMax", 2026),
                    requireEmpirical = o.optBoolean("requireEmpirical", true),
                    allowReviews = o.optBoolean("allowReviews", true),
                    excludedPopulationKeywords = strings(o.optJSONArray("excludedPopulationKeywords")),
                    requiredTopicKeywords = strings(o.optJSONArray("requiredTopicKeywords"))
                )
            } catch (e: Exception) {
                PrismaConfig()
            }
        }

        private fun strings(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        }
    }
}

data class PrismaCounts(
    val identified: Int,
    val identifiedBySource: Map<String, Int>,
    val duplicatesRemoved: Int,
    val removedOtherReasons: Int,
    val removedOtherBreakdown: Map<String, Int>,
    val screened: Int,
    val pendingScreening: Int,
    val excludedScreening: Int,
    val screeningExclusionReasons: Map<String, Int>,
    val fullTextAssessed: Int,
    val pendingEligibility: Int,
    val fullTextExcluded: Int,
    val fullTextExclusionReasons: Map<String, Int>,
    val included: Int,
    val includedByResearchType: Map<ResearchType, Int>
)

data class PrismaSnapshot(
    val stage: PrismaStage,
    val counts: PrismaCounts,
    val config: PrismaConfig,
    val canAdvance: Boolean,
    val blockers: List<String>
)

data class TransitionResult(
    val success: Boolean,
    val stage: PrismaStage,
    val message: String
)

data class AutoScreeningReport(
    val excludedByReason: Map<String, Int>,
    val advanced: Int,
    val undetermined: Int,
    val message: String
)

data class VoiceScreeningResult(
    val success: Boolean,
    val message: String,
    val paperId: String? = null
)

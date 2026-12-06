package com.jurnalcore.prisma

import com.jurnalcore.domain.LibraryMeta
import com.jurnalcore.domain.Paper
import com.jurnalcore.domain.ScreeningStage
import com.jurnalcore.export.prisma.PrismaCounts

object PrismaCalculator {

    fun compute(papers: List<Paper>, meta: LibraryMeta): PrismaCounts {
        val db = papers.size + meta.duplicatesRemoved + meta.databaseExtra
        val reg = meta.registerRecords
        val identified = db + reg
        val removed = meta.duplicatesRemoved + meta.automationIneligible + meta.otherRemoved
        val screened = (identified - removed).coerceAtLeast(0)
        val excludedScreening = papers.count { it.stage == ScreeningStage.EXCLUDED_SCREENING }
        val sought = (screened - excludedScreening).coerceAtLeast(0)
        val notRetrieved = meta.reportsNotRetrieved.coerceAtLeast(0)
        val assessed = (sought - notRetrieved).coerceAtLeast(0)
        val excludedFulltext = papers.filter { it.stage == ScreeningStage.EXCLUDED_FULLTEXT }
        val reasons = excludedFulltext
            .groupBy { it.excludeReason.trim().ifBlank { "Alasan tidak disebutkan" } }
            .map { (reason, list) -> reason to list.size }
            .sortedByDescending { it.second }
        val included = papers.count { it.stage == ScreeningStage.INCLUDED }
        return PrismaCounts(
            databaseRecords = db,
            registerRecords = reg,
            duplicatesRemoved = meta.duplicatesRemoved,
            automationIneligible = meta.automationIneligible,
            otherRemoved = meta.otherRemoved,
            recordsScreened = screened,
            recordsExcluded = excludedScreening,
            reportsSought = sought,
            reportsNotRetrieved = notRetrieved,
            reportsAssessed = assessed,
            reportsExcluded = reasons,
            studiesIncluded = included,
            reportsIncluded = included
        )
    }
}

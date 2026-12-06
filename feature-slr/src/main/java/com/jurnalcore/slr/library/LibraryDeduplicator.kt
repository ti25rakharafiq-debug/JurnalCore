package com.jurnalcore.slr.library

import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.model.ResearchType
import com.jurnalcore.slr.model.SlrStatus
import com.jurnalcore.slr.util.StringSimilarity
import com.jurnalcore.slr.util.TextNormalizer
import kotlin.math.max
import kotlin.math.min

enum class MatchTier(val label: String) {
    SHA256("Exact SHA-256 hash"),
    DOI("Normalized DOI"),
    FUZZY("Title + first author + year (fuzzy)")
}

data class DuplicateMatch(
    val keepId: String,
    val duplicateId: String,
    val tier: MatchTier,
    val score: Double
)

data class DuplicateGroup(
    val keeper: PaperRecord,
    val matches: List<Pair<PaperRecord, DuplicateMatch>>
) {
    val duplicateIds: Set<String>
        get() = matches.map { it.first.id }.toSet()
}

data class MergeOutcome(
    val merged: PaperRecord,
    val duplicateIds: Set<String>
)

class LibraryDeduplicator(val threshold: Double = 0.90) {

    /** Finds the best existing record that [candidate] duplicates, or null. */
    fun findMatch(candidate: PaperRecord, existing: Collection<PaperRecord>): DuplicateMatch? {
        var best: DuplicateMatch? = null
        for (other in existing) {
            if (other.id == candidate.id) continue
            val (tier, score) = compare(other, candidate) ?: continue
            val match = DuplicateMatch(other.id, candidate.id, tier, score)
            val current = best
            if (current == null || rank(match) > rank(current)) best = match
        }
        return best
    }

    /** Scans the whole library and returns groups of duplicates, each with its best keeper. */
    fun scanLibrary(papers: List<PaperRecord>): List<DuplicateGroup> {
        val ordered = papers.sortedWith(
            compareBy<PaperRecord>(
                { it.status == SlrStatus.DUPLICATE },
                { -completeness(it) },
                { it.addedAt }
            )
        )
        val assigned = HashSet<String>()
        val groups = ArrayList<DuplicateGroup>()

        for (i in ordered.indices) {
            val keeper = ordered[i]
            if (keeper.id in assigned) continue
            val matches = ArrayList<Pair<PaperRecord, DuplicateMatch>>()
            for (j in i + 1 until ordered.size) {
                val other = ordered[j]
                if (other.id in assigned) continue
                val (tier, score) = compare(keeper, other) ?: continue
                matches.add(other to DuplicateMatch(keeper.id, other.id, tier, score))
                assigned.add(other.id)
            }
            if (matches.isNotEmpty()) {
                assigned.add(keeper.id)
                groups.add(DuplicateGroup(keeper, matches))
            }
        }
        return groups
    }

    /** One-tap merge: folds missing metadata of the duplicates into the keeper. */
    fun mergeGroup(group: DuplicateGroup): MergeOutcome {
        var merged = group.keeper
        for ((dup, _) in group.matches) merged = fillGaps(merged, dup)
        val status = if (merged.status == SlrStatus.DUPLICATE) SlrStatus.UNSCREENED else merged.status
        merged = merged.copy(
            status = status,
            duplicateOf = null,
            exclusionReason = if (status == SlrStatus.UNSCREENED) null else merged.exclusionReason
        )
        return MergeOutcome(merged, group.duplicateIds)
    }

    fun mergeAll(groups: List<DuplicateGroup>): List<MergeOutcome> = groups.map { mergeGroup(it) }

    /** Bulk removal: ids of every non-keeper record in all groups. */
    fun bulkRemovalIds(groups: List<DuplicateGroup>): Set<String> =
        groups.flatMap { it.duplicateIds }.toSet()

    internal fun compare(a: PaperRecord, b: PaperRecord): Pair<MatchTier, Double>? {
        if (a.sha256.isNotEmpty() && a.sha256 == b.sha256) return MatchTier.SHA256 to 1.0

        val doiA = TextNormalizer.normalizeDoi(a.doi)
        val doiB = TextNormalizer.normalizeDoi(b.doi)
        if (doiA != null && doiB != null && doiA == doiB) return MatchTier.DOI to 1.0

        return fuzzy(a, b)
    }

    private fun fuzzy(a: PaperRecord, b: PaperRecord): Pair<MatchTier, Double>? {
        val titleA = TextNormalizer.normalizeTitle(a.title)
        val titleB = TextNormalizer.normalizeTitle(b.title)
        if (titleA.isBlank() || titleB.isBlank()) return null

        val lengthRatio = min(titleA.length, titleB.length).toDouble() / max(titleA.length, titleB.length).toDouble()
        if (lengthRatio < 0.8) return null

        val yearA = a.year
        val yearB = b.year
        if (yearA != null && yearB != null && yearA != yearB) return null

        val titleSim = StringSimilarity.hybrid(titleA, titleB)
        if (titleSim <= threshold) return null

        val authorA = TextNormalizer.firstAuthorKey(a.authors)
        val authorB = TextNormalizer.firstAuthorKey(b.authors)

        if (authorA.isEmpty() || authorB.isEmpty()) {
            val strongTitle = titleSim >= 0.97
            val yearsKnownAndEqual = yearA != null && yearB != null
            return if (strongTitle && yearsKnownAndEqual) MatchTier.FUZZY to titleSim else null
        }

        val authorSim = StringSimilarity.jaroWinkler(authorA, authorB)
        if (authorSim <= threshold) return null

        return MatchTier.FUZZY to (0.7 * titleSim + 0.3 * authorSim)
    }

    private fun rank(m: DuplicateMatch): Double = (2 - m.tier.ordinal) * 10.0 + m.score

    private fun completeness(p: PaperRecord): Int {
        var score = 0
        if (p.title.isNotBlank()) score++
        if (p.authors.isNotEmpty()) score++
        if (p.year != null) score++
        if (!p.doi.isNullOrBlank()) score += 2
        if (!p.journal.isNullOrBlank()) score++
        if (p.abstractText.isNotBlank()) score++
        if (p.keywords.isNotEmpty()) score++
        if (p.objective.isNotBlank()) score++
        if (p.methodology.isNotBlank()) score++
        if (p.population.isNotBlank()) score++
        if (p.keyFindings.isNotBlank()) score++
        if (p.gaps.isNotBlank()) score++
        if (p.researchType != ResearchType.UNKNOWN) score++
        return score
    }

    private fun fillGaps(base: PaperRecord, other: PaperRecord): PaperRecord = base.copy(
        title = base.title.ifBlank { other.title },
        authors = if (base.authors.isEmpty()) other.authors else base.authors,
        year = base.year ?: other.year,
        doi = base.doi ?: other.doi,
        journal = base.journal ?: other.journal,
        abstractText = if (base.abstractText.length >= other.abstractText.length) base.abstractText else other.abstractText,
        keywords = (base.keywords + other.keywords).distinctBy { it.trim().lowercase() },
        tags = (base.tags + other.tags).distinctBy { it.trim().lowercase() },
        researchType = if (base.researchType == ResearchType.UNKNOWN) other.researchType else base.researchType,
        objective = base.objective.ifBlank { other.objective },
        methodology = base.methodology.ifBlank { other.methodology },
        population = base.population.ifBlank { other.population },
        keyFindings = base.keyFindings.ifBlank { other.keyFindings },
        gaps = base.gaps.ifBlank { other.gaps },
        hasEmpiricalMethod = base.hasEmpiricalMethod || other.hasEmpiricalMethod,
        pageCount = max(base.pageCount, other.pageCount)
    )
}

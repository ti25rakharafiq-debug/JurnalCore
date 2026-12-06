package com.jurnalcore.slr.library

import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.model.ResearchType
import com.jurnalcore.slr.model.SlrStatus
import com.jurnalcore.slr.util.TextNormalizer
import java.util.Locale

enum class LibrarySort {
    ADDED_DESC,
    YEAR_DESC,
    YEAR_ASC,
    TITLE_ASC,
    FIRST_AUTHOR_ASC,
    STATUS
}

data class LibraryFilter(
    val query: String = "",
    val yearRange: IntRange? = null,
    val researchTypes: Set<ResearchType> = emptySet(),
    val authors: Set<String> = emptySet(),
    val keywords: Set<String> = emptySet(),
    val tags: Set<String> = emptySet(),
    val statuses: Set<SlrStatus> = emptySet(),
    val includeDuplicates: Boolean = false
)

data class LibraryFacets(
    val years: Map<Int, Int>,
    val researchTypes: Map<ResearchType, Int>,
    val authors: Map<String, Int>,
    val keywords: Map<String, Int>,
    val tags: Map<String, Int>,
    val statuses: Map<SlrStatus, Int>
)

object LibraryQueryEngine {

    fun query(
        papers: List<PaperRecord>,
        filter: LibraryFilter = LibraryFilter(),
        sort: LibrarySort = LibrarySort.ADDED_DESC
    ): List<PaperRecord> {
        val needle = filter.query.trim().lowercase(Locale.ROOT)
        val authorNeedles = filter.authors.map { TextNormalizer.stripDiacritics(it).lowercase(Locale.ROOT) }
        val keywordNeedles = filter.keywords.map { it.trim().lowercase(Locale.ROOT) }
        val tagNeedles = filter.tags.map { it.trim().lowercase(Locale.ROOT) }
        val range = filter.yearRange

        val filtered = papers.filter { p ->
            val year = p.year
            val duplicateAllowed =
                filter.includeDuplicates || p.status != SlrStatus.DUPLICATE || SlrStatus.DUPLICATE in filter.statuses
            val statusOk = filter.statuses.isEmpty() || p.status in filter.statuses
            val typeOk = filter.researchTypes.isEmpty() || p.researchType in filter.researchTypes
            val yearOk = range == null || (year != null && year in range)
            val authorOk = authorNeedles.isEmpty() || p.authors.any { a ->
                val normalized = TextNormalizer.stripDiacritics(a).lowercase(Locale.ROOT)
                authorNeedles.any { normalized.contains(it) }
            }
            val keywordOk = keywordNeedles.isEmpty() ||
                p.keywords.any { k -> keywordNeedles.contains(k.trim().lowercase(Locale.ROOT)) }
            val tagOk = tagNeedles.isEmpty() ||
                p.tags.any { t -> tagNeedles.contains(t.trim().lowercase(Locale.ROOT)) }
            val textOk = needle.isEmpty() || buildString {
                append(p.title).append(' ')
                append(p.authors.joinToString(" ")).append(' ')
                append(p.abstractText).append(' ')
                append(p.keywords.joinToString(" ")).append(' ')
                append(p.tags.joinToString(" ")).append(' ')
                append(p.journal.orEmpty()).append(' ')
                append(p.doi.orEmpty())
            }.lowercase(Locale.ROOT).contains(needle)

            duplicateAllowed && statusOk && typeOk && yearOk && authorOk && keywordOk && tagOk && textOk
        }

        return when (sort) {
            LibrarySort.ADDED_DESC -> filtered.sortedByDescending { it.addedAt }
            LibrarySort.YEAR_DESC -> filtered.sortedWith(
                compareByDescending<PaperRecord> { it.year ?: Int.MIN_VALUE }.thenBy { it.title.lowercase(Locale.ROOT) }
            )
            LibrarySort.YEAR_ASC -> filtered.sortedWith(
                compareBy<PaperRecord> { it.year ?: Int.MAX_VALUE }.thenBy { it.title.lowercase(Locale.ROOT) }
            )
            LibrarySort.TITLE_ASC -> filtered.sortedBy { it.title.lowercase(Locale.ROOT) }
            LibrarySort.FIRST_AUTHOR_ASC -> filtered.sortedBy { TextNormalizer.firstAuthorKey(it.authors) }
            LibrarySort.STATUS -> filtered.sortedWith(
                compareBy<PaperRecord> { it.status.ordinal }.thenByDescending { it.addedAt }
            )
        }
    }

    fun facets(papers: List<PaperRecord>): LibraryFacets {
        val visible = papers.filter { it.status != SlrStatus.DUPLICATE }
        return LibraryFacets(
            years = visible.mapNotNull { it.year }.groupingBy { it }.eachCount().toSortedMap(),
            researchTypes = visible.groupingBy { it.researchType }.eachCount(),
            authors = countStrings(visible.flatMap { it.authors }),
            keywords = countStrings(visible.flatMap { it.keywords }),
            tags = countStrings(visible.flatMap { it.tags }),
            statuses = papers.groupingBy { it.status }.eachCount()
        )
    }

    private fun countStrings(values: List<String>): Map<String, Int> =
        values.map { it.trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it.lowercase(Locale.ROOT) }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .associate { it.key to it.value }
}

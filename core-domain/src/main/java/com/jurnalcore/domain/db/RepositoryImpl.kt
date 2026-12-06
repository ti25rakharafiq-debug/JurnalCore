package com.jurnalcore.domain.db

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.jurnalcore.domain.model.DuplicateReason
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.model.PaperQuery
import com.jurnalcore.domain.model.PaperSort
import com.jurnalcore.domain.model.PaperSummary
import com.jurnalcore.domain.model.PrismaState
import com.jurnalcore.domain.model.ProcessingStatus
import com.jurnalcore.domain.repository.PaperRepository
import com.jurnalcore.domain.repository.PrismaRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

private const val AUTHOR_SEP = "; "

internal fun PaperEntity.toDomain() = PaperDocument(
    id = id,
    sha256Hash = sha256Hash,
    filePath = filePath,
    title = title,
    authors = authors.split(AUTHOR_SEP).filter { it.isNotBlank() },
    year = year,
    journalOrBook = journalOrBook,
    volume = volume,
    issue = issue,
    pages = pages,
    doi = doi,
    rawCleanTranscript = rawCleanTranscript,
    translatedTranscript = translatedTranscript,
    imradSections = imrad,
    processingStatus = processingStatus,
    createdAt = createdAt,
    inclusionStatus = inclusionStatus,
    exclusionReason = exclusionReason
)

internal fun PaperDocument.toEntity() = PaperEntity(
    id = id,
    sha256Hash = sha256Hash,
    filePath = filePath,
    title = title,
    authors = authors.joinToString(AUTHOR_SEP),
    year = year,
    journalOrBook = journalOrBook,
    volume = volume,
    issue = issue,
    pages = pages,
    doi = doi.lowercase(),
    rawCleanTranscript = rawCleanTranscript,
    translatedTranscript = translatedTranscript,
    imrad = imradSections,
    processingStatus = processingStatus,
    createdAt = createdAt,
    inclusionStatus = inclusionStatus,
    exclusionReason = exclusionReason
)

internal fun PaperSummaryRow.toSummary() = PaperSummary(
    id = id,
    title = title,
    authors = authors.split(AUTHOR_SEP).filter { it.isNotBlank() },
    year = year,
    journalOrBook = journalOrBook,
    doi = doi,
    researchType = researchType,
    processingStatus = processingStatus,
    inclusionStatus = inclusionStatus,
    exclusionReason = exclusionReason,
    createdAt = createdAt
)

class PaperRepositoryImpl(
    private val paperDao: PaperDao,
    private val duplicateDao: DuplicateDao
) : PaperRepository {

    override fun observeSummaries(query: PaperQuery): Flow<List<PaperSummary>> =
        paperDao.observeSummaries(buildQuery(query)).map { rows -> rows.map { it.toSummary() } }

    override fun observe(id: Long): Flow<PaperDocument?> = paperDao.observeById(id).map { it?.toDomain() }

    override suspend fun get(id: Long): PaperDocument? = paperDao.getById(id)?.toDomain()

    override suspend fun getCompletedByInclusion(statuses: Set<InclusionStatus>): List<PaperDocument> =
        paperDao.getCompletedByInclusion(statuses.map { it.name }).map { it.toDomain() }

    override suspend fun findByHash(sha256: String): PaperDocument? = paperDao.findByHash(sha256)?.toDomain()

    override suspend fun findByDoi(doi: String): PaperDocument? =
        if (doi.isBlank()) null else paperDao.findByDoi(doi.lowercase())?.toDomain()

    override suspend fun idTitles(): List<Pair<Long, String>> = paperDao.idTitles().map { it.id to it.title }

    override suspend fun insert(paper: PaperDocument): Long = paperDao.insert(paper.toEntity())

    override suspend fun update(paper: PaperDocument) = paperDao.update(paper.toEntity())

    override suspend fun delete(id: Long) = paperDao.delete(id)

    override suspend fun setProcessingStatus(id: Long, status: ProcessingStatus) = paperDao.updateStatus(id, status)

    override suspend fun setInclusion(id: Long, status: InclusionStatus, reason: String) =
        paperDao.updateInclusion(id, status, reason)

    override suspend fun logDuplicate(
        matchedPaperId: Long?,
        reason: DuplicateReason,
        fingerprint: String,
        sourceName: String
    ) {
        duplicateDao.insert(
            DuplicateLogEntity(
                matchedPaperId = matchedPaperId,
                reason = reason.name,
                fingerprint = fingerprint,
                sourceName = sourceName,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    private fun buildQuery(q: PaperQuery): SupportSQLiteQuery {
        val sql = StringBuilder(
            "SELECT id, title, authors, year, journalOrBook, doi, imrad_researchType AS researchType, " +
                "processingStatus, inclusionStatus, exclusionReason, createdAt FROM papers WHERE 1 = 1"
        )
        val args = mutableListOf<Any>()
        ftsExpression(q.text)?.let {
            sql.append(" AND id IN (SELECT rowid FROM paper_fts WHERE paper_fts MATCH ?)")
            args += it
        }
        q.author?.takeIf { it.isNotBlank() }?.let {
            sql.append(" AND authors LIKE ?")
            args += "%${it.trim()}%"
        }
        q.methodologyType?.takeIf { it.isNotBlank() }?.let {
            sql.append(" AND imrad_researchType LIKE ?")
            args += "%${it.trim()}%"
        }
        q.inclusionStatus?.let {
            sql.append(" AND inclusionStatus = ?")
            args += it.name
        }
        q.yearFrom?.let {
            sql.append(" AND year >= ?")
            args += it.toLong()
        }
        q.yearTo?.let {
            sql.append(" AND year <= ?")
            args += it.toLong()
        }
        sql.append(
            when (q.sort) {
                PaperSort.RECENT -> " ORDER BY createdAt DESC"
                PaperSort.YEAR_DESC -> " ORDER BY year IS NULL, year DESC, title COLLATE NOCASE ASC"
                PaperSort.YEAR_ASC -> " ORDER BY year IS NULL, year ASC, title COLLATE NOCASE ASC"
                PaperSort.AUTHOR_ASC -> " ORDER BY authors COLLATE NOCASE ASC"
                PaperSort.TITLE_ASC -> " ORDER BY title COLLATE NOCASE ASC"
            }
        )
        return SimpleSQLiteQuery(sql.toString(), args.toTypedArray())
    }

    private fun ftsExpression(text: String): String? {
        val tokens = text.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "\"$it\"*" }
    }
}

class PrismaRepositoryImpl(
    private val paperDao: PaperDao,
    private val duplicateDao: DuplicateDao
) : PrismaRepository {

    override fun observeState(): Flow<PrismaState> = combine(
        paperDao.observeTotal(),
        duplicateDao.observeCount(),
        paperDao.observeStatusCounts(),
        paperDao.observeExclusionReasons()
    ) { total, duplicates, statusCounts, reasons ->
        val byStatus = statusCounts.associate { it.status to it.total }
        val excludedScreening = byStatus[InclusionStatus.EXCLUDED_SCREENING] ?: 0
        val excludedFullText = byStatus[InclusionStatus.EXCLUDED_FULL_TEXT] ?: 0
        val reasonMap = reasons
            .groupBy { it.reason.ifBlank { "Unspecified" } }
            .mapValues { entry -> entry.value.sumOf { it.total } }
        PrismaState(
            identifiedCount = total + duplicates,
            duplicatesRemoved = duplicates,
            screenedTitleAbstract = total,
            excludedScreeningCount = excludedScreening,
            exclusionReasonsMap = reasonMap,
            fullTextAssessed = total - excludedScreening,
            excludedFullTextCount = excludedFullText,
            includedCount = byStatus[InclusionStatus.INCLUDED] ?: 0
        )
    }
}

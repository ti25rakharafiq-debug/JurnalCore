package com.jurnalcore.domain.repository

import com.jurnalcore.domain.model.DuplicateReason
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.PaperDocument
import com.jurnalcore.domain.model.PaperQuery
import com.jurnalcore.domain.model.PaperSummary
import com.jurnalcore.domain.model.PrismaState
import com.jurnalcore.domain.model.ProcessingStatus
import kotlinx.coroutines.flow.Flow

interface PaperRepository {
    fun observeSummaries(query: PaperQuery = PaperQuery()): Flow<List<PaperSummary>>
    fun observe(id: Long): Flow<PaperDocument?>
    suspend fun get(id: Long): PaperDocument?
    suspend fun getCompletedByInclusion(statuses: Set<InclusionStatus>): List<PaperDocument>
    suspend fun findByHash(sha256: String): PaperDocument?
    suspend fun findByDoi(doi: String): PaperDocument?
    suspend fun idTitles(): List<Pair<Long, String>>
    suspend fun insert(paper: PaperDocument): Long
    suspend fun update(paper: PaperDocument)
    suspend fun delete(id: Long)
    suspend fun setProcessingStatus(id: Long, status: ProcessingStatus)
    suspend fun setInclusion(id: Long, status: InclusionStatus, reason: String = "")
    suspend fun logDuplicate(matchedPaperId: Long?, reason: DuplicateReason, fingerprint: String, sourceName: String)
}

interface PrismaRepository {
    fun observeState(): Flow<PrismaState>
}

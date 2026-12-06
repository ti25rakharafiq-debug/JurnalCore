package com.jurnalcore.domain.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.ProcessingStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface PaperDao {
    @Insert suspend fun insert(entity: PaperEntity): Long
    @Update suspend fun update(entity: PaperEntity)

    @Query("SELECT * FROM papers WHERE id = :id")
    suspend fun getById(id: Long): PaperEntity?

    @Query("SELECT * FROM papers WHERE id = :id")
    fun observeById(id: Long): Flow<PaperEntity?>

    @Query("SELECT * FROM papers WHERE sha256Hash = :hash LIMIT 1")
    suspend fun findByHash(hash: String): PaperEntity?

    @Query("SELECT * FROM papers WHERE doi != '' AND doi = :doi COLLATE NOCASE LIMIT 1")
    suspend fun findByDoi(doi: String): PaperEntity?

    @Query("SELECT * FROM papers WHERE processingStatus = 'COMPLETED' AND inclusionStatus IN (:statuses) ORDER BY year ASC, id ASC")
    suspend fun getCompletedByInclusion(statuses: List<String>): List<PaperEntity>

    @Query("DELETE FROM papers WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE papers SET processingStatus = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: ProcessingStatus)

    @Query("UPDATE papers SET inclusionStatus = :status, exclusionReason = :reason WHERE id = :id")
    suspend fun updateInclusion(id: Long, status: InclusionStatus, reason: String)

    @Query("SELECT id, title FROM papers WHERE title != ''")
    suspend fun idTitles(): List<IdTitle>

    @Query("SELECT COUNT(*) FROM papers")
    fun observeTotal(): Flow<Int>

    @Query("SELECT inclusionStatus AS status, COUNT(*) AS total FROM papers GROUP BY inclusionStatus")
    fun observeStatusCounts(): Flow<List<StatusCount>>

    @Query(
        "SELECT inclusionStatus AS status, exclusionReason AS reason, COUNT(*) AS total FROM papers " +
            "WHERE inclusionStatus IN ('EXCLUDED_SCREENING', 'EXCLUDED_FULL_TEXT') " +
            "GROUP BY inclusionStatus, exclusionReason"
    )
    fun observeExclusionReasons(): Flow<List<ReasonCount>>

    @RawQuery(observedEntities = [PaperEntity::class, PaperFtsEntity::class])
    fun observeSummaries(query: SupportSQLiteQuery): Flow<List<PaperSummaryRow>>
}

@Dao
interface DuplicateDao {
    @Insert suspend fun insert(entity: DuplicateLogEntity): Long

    @Query("SELECT COUNT(*) FROM duplicate_log")
    fun observeCount(): Flow<Int>
}

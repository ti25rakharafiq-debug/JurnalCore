package com.jurnalcore.domain.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import com.jurnalcore.domain.model.ImradSections
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.ProcessingStatus

@Entity(
    tableName = "papers",
    indices = [
        Index(value = ["sha256Hash"], unique = true),
        Index(value = ["doi"]),
        Index(value = ["year"]),
        Index(value = ["inclusionStatus"])
    ]
)
data class PaperEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sha256Hash: String,
    val filePath: String,
    val title: String,
    val authors: String,
    val year: Int?,
    val journalOrBook: String,
    val volume: String,
    val issue: String,
    val pages: String,
    val doi: String,
    val rawCleanTranscript: String,
    val translatedTranscript: String,
    @Embedded(prefix = "imrad_") val imrad: ImradSections,
    val processingStatus: ProcessingStatus,
    val createdAt: Long,
    val inclusionStatus: InclusionStatus,
    val exclusionReason: String
)

@Fts4(contentEntity = PaperEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "paper_fts")
data class PaperFtsEntity(
    val title: String,
    val authors: String,
    val journalOrBook: String,
    val doi: String,
    val rawCleanTranscript: String,
    @ColumnInfo(name = "imrad_abstractText") val abstractText: String
)

@Entity(tableName = "duplicate_log")
data class DuplicateLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val matchedPaperId: Long?,
    val reason: String,
    val fingerprint: String,
    val sourceName: String,
    val createdAt: Long
)

data class IdTitle(val id: Long, val title: String)
data class StatusCount(val status: InclusionStatus, val total: Int)
data class ReasonCount(val status: InclusionStatus, val reason: String, val total: Int)

data class PaperSummaryRow(
    val id: Long,
    val title: String,
    val authors: String,
    val year: Int?,
    val journalOrBook: String,
    val doi: String,
    val researchType: String,
    val processingStatus: ProcessingStatus,
    val inclusionStatus: InclusionStatus,
    val exclusionReason: String,
    val createdAt: Long
)

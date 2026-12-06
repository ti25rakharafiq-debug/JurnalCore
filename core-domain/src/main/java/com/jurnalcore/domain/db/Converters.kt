package com.jurnalcore.domain.db

import androidx.room.TypeConverter
import com.jurnalcore.domain.model.InclusionStatus
import com.jurnalcore.domain.model.ProcessingStatus

class Converters {
    @TypeConverter fun processingToString(value: ProcessingStatus): String = value.name
    @TypeConverter fun stringToProcessing(value: String): ProcessingStatus =
        ProcessingStatus.entries.firstOrNull { it.name == value } ?: ProcessingStatus.FAILED

    @TypeConverter fun inclusionToString(value: InclusionStatus): String = value.name
    @TypeConverter fun stringToInclusion(value: String): InclusionStatus =
        InclusionStatus.entries.firstOrNull { it.name == value } ?: InclusionStatus.PENDING
}

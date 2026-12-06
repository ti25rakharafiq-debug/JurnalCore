package com.jurnalcore.slr.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BatchStage(val label: String) {
    IDLE("Idle"),
    PREPARING("Preparing"),
    OCR("OCR"),
    PARSING("Parsing"),
    DEDUPLICATING("Deduplicating"),
    INDEXING("Indexing"),
    DONE("Done"),
    CANCELLED("Cancelled")
}

data class FailedFile(val name: String, val reason: String)

data class BatchProgress(
    val currentFileIndex: Int = 0,
    val totalFiles: Int = 0,
    val currentFileName: String = "",
    val currentStage: BatchStage = BatchStage.IDLE,
    val completedCount: Int = 0,
    val duplicateCount: Int = 0,
    val failedFiles: List<FailedFile> = emptyList(),
    val activeStages: Map<String, BatchStage> = emptyMap(),
    val isRunning: Boolean = false
) {
    val failedCount: Int
        get() = failedFiles.size

    val fraction: Float
        get() = if (totalFiles == 0) 0f else (completedCount + failedFiles.size).toFloat() / totalFiles.toFloat()
}

object BatchProgressBus {
    private val _progress = MutableStateFlow(BatchProgress())
    val progress: StateFlow<BatchProgress> = _progress.asStateFlow()

    fun reset(totalFiles: Int) {
        _progress.value = BatchProgress(
            totalFiles = totalFiles,
            currentStage = BatchStage.PREPARING,
            isRunning = true
        )
    }

    fun update(transform: (BatchProgress) -> BatchProgress) {
        _progress.update(transform)
    }

    fun clear() {
        _progress.value = BatchProgress()
    }
}

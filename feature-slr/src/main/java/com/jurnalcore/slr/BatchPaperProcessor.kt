package com.jurnalcore.slr

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

data class BatchProgress(
    val total: Int,
    val processed: Int,
    val added: Int,
    val duplicates: Int,
    val failed: Int,
    val currentFile: String = ""
)

class BatchPaperProcessor(private val pipeline: PaperIngestPipeline) {

    /** Processes any number of PDFs (35+ supported) with bounded concurrency to keep memory and OCR load stable. */
    fun process(files: List<File>, concurrency: Int = 2): Flow<BatchProgress> = channelFlow {
        val total = files.size
        val gate = Semaphore(concurrency.coerceIn(1, 4))
        val processed = AtomicInteger()
        val added = AtomicInteger()
        val duplicates = AtomicInteger()
        val failed = AtomicInteger()
        send(BatchProgress(total, 0, 0, 0, 0))
        for (file in files) {
            launch {
                gate.withPermit {
                    when (pipeline.ingest(file)) {
                        is IngestResult.Added -> added.incrementAndGet()
                        is IngestResult.Duplicate -> duplicates.incrementAndGet()
                        is IngestResult.Failed -> failed.incrementAndGet()
                    }
                    send(
                        BatchProgress(
                            total,
                            processed.incrementAndGet(),
                            added.get(),
                            duplicates.get(),
                            failed.get(),
                            file.name
                        )
                    )
                }
            }
        }
    }
}

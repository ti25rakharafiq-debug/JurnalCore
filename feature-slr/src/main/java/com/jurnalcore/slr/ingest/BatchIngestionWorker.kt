package com.jurnalcore.slr.ingest

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.jurnalcore.slr.data.LibraryRepository
import com.jurnalcore.slr.extract.PaperFieldExtractor
import com.jurnalcore.slr.library.LibraryDeduplicator
import com.jurnalcore.slr.model.BatchProgressBus
import com.jurnalcore.slr.model.BatchStage
import com.jurnalcore.slr.model.FailedFile
import com.jurnalcore.slr.model.PaperRecord
import com.jurnalcore.slr.model.SlrStatus
import com.jurnalcore.slr.spi.PaperParser
import com.jurnalcore.slr.spi.SlrServices
import com.jurnalcore.slr.util.TextNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.coroutineContext

class BatchIngestionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val manifestPath = inputData.getString(KEY_MANIFEST)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Missing import manifest."))
        val manifest = File(manifestPath)
        val sources = if (manifest.exists()) {
            manifest.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }

        BatchProgressBus.reset(sources.size)

        val parser = SlrServices.paperParser
        if (sources.isEmpty() || parser == null) {
            val reason = if (parser == null) {
                "PaperParser is not registered (SlrServices.paperParser)."
            } else {
                "Nothing to import."
            }
            BatchProgressBus.update {
                it.copy(
                    isRunning = false,
                    currentStage = BatchStage.DONE,
                    failedFiles = it.failedFiles + FailedFile("batch", reason)
                )
            }
            manifest.delete()
            return Result.failure(workDataOf(KEY_ERROR to reason))
        }

        val sourceLabel = inputData.getString(KEY_SOURCE_LABEL) ?: DEFAULT_SOURCE_LABEL
        val requested = inputData.getInt(KEY_CONCURRENCY, 0)
        val concurrency = (if (requested <= 0) defaultConcurrency() else requested).coerceIn(1, 6)

        val repository = LibraryRepository.get(applicationContext)
        val deduplicator = LibraryDeduplicator()
        val semaphore = Semaphore(concurrency)

        reportForeground(0, sources.size)

        try {
            coroutineScope {
                sources.mapIndexed { index, source ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            processSource(index, source, sourceLabel, parser, repository, deduplicator, sources.size)
                        }
                    }
                }.awaitAll()
            }
        } catch (e: CancellationException) {
            BatchProgressBus.update {
                it.copy(isRunning = false, currentStage = BatchStage.CANCELLED, activeStages = emptyMap())
            }
            manifest.delete()
            throw e
        }

        BatchProgressBus.update {
            it.copy(isRunning = false, currentStage = BatchStage.DONE, activeStages = emptyMap())
        }
        manifest.delete()

        val finalState = BatchProgressBus.progress.value
        return Result.success(
            workDataOf(
                KEY_COMPLETED to finalState.completedCount,
                KEY_FAILED to finalState.failedCount,
                KEY_DUPLICATES to finalState.duplicateCount
            )
        )
    }

    private suspend fun processSource(
        index: Int,
        source: String,
        sourceLabel: String,
        parser: PaperParser,
        repository: LibraryRepository,
        deduplicator: LibraryDeduplicator,
        total: Int
    ) {
        val uri = Uri.parse(source)
        val displayName = resolveDisplayName(uri)
        val key = "#${index + 1} $displayName"
        var temp: File? = null
        var finalFile: File? = null
        var succeeded = false

        try {
            setStage(index, displayName, key, BatchStage.PREPARING)
            val staging = File(applicationContext.cacheDir, "slr_stage_${index}_${System.nanoTime()}.tmp")
            temp = staging
            val sha = copyAndHash(uri, staging)

            setStage(index, displayName, key, BatchStage.DEDUPLICATING)
            val existing = repository.findBySha(sha)
            if (existing != null) {
                val keeperId = if (existing.status == SlrStatus.DUPLICATE) {
                    existing.duplicateOf ?: existing.id
                } else {
                    existing.id
                }
                repository.insertRaw(
                    existing.copy(
                        id = UUID.randomUUID().toString(),
                        fileName = displayName,
                        sourceLabel = sourceLabel,
                        status = SlrStatus.DUPLICATE,
                        duplicateOf = keeperId,
                        exclusionReason = null,
                        addedAt = System.currentTimeMillis()
                    )
                )
                staging.delete()
                finishFile(key, duplicate = true, total = total)
                succeeded = true
                return
            }

            val dest = File(repository.pdfDir, "$sha.pdf")
            if (dest.exists()) staging.delete() else moveFile(staging, dest)
            finalFile = dest

            var ocrText: String? = null
            if (parser.needsOcr(dest)) {
                setStage(index, displayName, key, BatchStage.OCR)
                ocrText = parser.runOcr(dest)
            }

            setStage(index, displayName, key, BatchStage.PARSING)
            val parsed = parser.parse(dest, ocrText)
            val extracted = PaperFieldExtractor.extract(parsed)

            val record = PaperRecord(
                sha256 = sha,
                filePath = dest.absolutePath,
                fileName = displayName,
                sourceLabel = sourceLabel,
                title = parsed.title.trim().ifBlank { displayName.substringBeforeLast('.') },
                authors = parsed.authors.map { it.trim() }.filter { it.isNotEmpty() },
                year = parsed.year?.takeIf { it in 1900..2100 },
                doi = TextNormalizer.normalizeDoi(parsed.doi) ?: parsed.doi?.trim()?.takeIf { it.isNotEmpty() },
                journal = parsed.journal?.trim()?.takeIf { it.isNotEmpty() },
                abstractText = parsed.abstractText.trim(),
                keywords = parsed.keywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                researchType = extracted.researchType,
                objective = extracted.objective,
                methodology = extracted.methodology,
                population = extracted.population,
                keyFindings = extracted.keyFindings,
                gaps = extracted.gaps,
                hasEmpiricalMethod = extracted.hasEmpiricalMethod,
                pageCount = parsed.pageCount
            )

            setStage(index, displayName, key, BatchStage.DEDUPLICATING)
            val outcome = repository.insertWithDedup(record, deduplicator)

            setStage(index, displayName, key, BatchStage.INDEXING)
            val indexer = SlrServices.paperIndexer
            if (indexer != null) {
                try {
                    indexer.index(outcome.record)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Index failures never invalidate an ingested record.
                }
            }

            finishFile(
                key,
                duplicate = outcome is LibraryRepository.InsertOutcome.FlaggedDuplicate,
                total = total
            )
            succeeded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failFile(key, displayName, e.message ?: e.javaClass.simpleName, total)
        } finally {
            temp?.let { if (it.exists()) it.delete() }
            val produced = finalFile
            if (!succeeded && produced != null && !repository.isPathReferenced(produced.absolutePath)) {
                produced.delete()
            }
        }
    }

    private suspend fun copyAndHash(uri: Uri, destination: File): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = applicationContext.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open $uri")
        input.use { source ->
            destination.outputStream().buffered().use { sink ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = source.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    sink.write(buffer, 0, read)
                }
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun moveFile(source: File, destination: File) {
        destination.parentFile?.mkdirs()
        if (!source.renameTo(destination)) {
            source.copyTo(destination, overwrite = true)
            source.delete()
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        if (uri.scheme == "content") {
            runCatching {
                applicationContext.contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (column >= 0) {
                                val name = cursor.getString(column)
                                if (!name.isNullOrBlank()) return name
                            }
                        }
                    }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString()
    }

    private fun setStage(index: Int, displayName: String, key: String, stage: BatchStage) {
        BatchProgressBus.update { p ->
            p.copy(
                currentFileIndex = maxOf(p.currentFileIndex, index + 1),
                currentFileName = displayName,
                currentStage = stage,
                activeStages = p.activeStages + (key to stage)
            )
        }
    }

    private suspend fun finishFile(key: String, duplicate: Boolean, total: Int) {
        BatchProgressBus.update { p ->
            p.copy(
                completedCount = p.completedCount + 1,
                duplicateCount = p.duplicateCount + if (duplicate) 1 else 0,
                activeStages = p.activeStages - key
            )
        }
        val state = BatchProgressBus.progress.value
        reportForeground(state.completedCount + state.failedCount, total)
    }

    private suspend fun failFile(key: String, name: String, reason: String, total: Int) {
        BatchProgressBus.update { p ->
            p.copy(
                failedFiles = p.failedFiles + FailedFile(name, reason),
                activeStages = p.activeStages - key
            )
        }
        val state = BatchProgressBus.progress.value
        reportForeground(state.completedCount + state.failedCount, total)
    }

    private suspend fun reportForeground(done: Int, total: Int) {
        try {
            setForeground(buildForegroundInfo(done, total))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Foreground promotion can be refused by the OS; ingestion continues regardless.
        }
    }

    private fun buildForegroundInfo(done: Int, total: Int): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Literature import", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setContentTitle("Importing literature")
            .setContentText("$done of $total PDF files processed")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(total, done, false)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "slr_batch_ingestion"
        const val KEY_MANIFEST = "manifest_path"
        const val KEY_SOURCE_LABEL = "source_label"
        const val KEY_CONCURRENCY = "concurrency"
        const val KEY_ERROR = "error"
        const val KEY_COMPLETED = "completed"
        const val KEY_FAILED = "failed"
        const val KEY_DUPLICATES = "duplicates"
        const val DEFAULT_SOURCE_LABEL = "Local library"

        private const val CHANNEL_ID = "slr_import"
        private const val NOTIFICATION_ID = 7301

        fun defaultConcurrency(): Int {
            val cores = Runtime.getRuntime().availableProcessors()
            val memoryBudget = (Runtime.getRuntime().maxMemory() / (96L * 1024L * 1024L)).toInt()
            return minOf(maxOf(1, cores - 1), maxOf(1, memoryBudget)).coerceIn(1, 4)
        }

        /** Enqueue any number of PDF sources (file:// or persisted content:// URIs). */
        fun enqueue(
            context: Context,
            sources: List<Uri>,
            sourceLabel: String = DEFAULT_SOURCE_LABEL,
            concurrency: Int = 0
        ): UUID {
            val manifest = File(context.cacheDir, "slr_manifest_${System.currentTimeMillis()}.txt")
            manifest.writeText(sources.joinToString("\n") { it.toString() })
            val request = OneTimeWorkRequestBuilder<BatchIngestionWorker>()
                .setInputData(
                    workDataOf(
                        KEY_MANIFEST to manifest.absolutePath,
                        KEY_SOURCE_LABEL to sourceLabel,
                        KEY_CONCURRENCY to concurrency
                    )
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            return request.id
        }

        fun enqueueFolder(
            context: Context,
            folder: File,
            sourceLabel: String = folder.name,
            concurrency: Int = 0
        ): UUID? {
            val pdfs = folder.walkTopDown()
                .filter { it.isFile && it.extension.equals("pdf", ignoreCase = true) }
                .sortedBy { it.absolutePath }
                .map { Uri.fromFile(it) }
                .toList()
            if (pdfs.isEmpty()) return null
            return enqueue(context, pdfs, sourceLabel, concurrency)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

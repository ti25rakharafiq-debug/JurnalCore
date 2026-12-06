package com.jurnalcore.slr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File

class BatchImportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val processor: BatchPaperProcessor by inject()

    override suspend fun doWork(): Result {
        val files = inboxDir(applicationContext)
            .listFiles { f -> f.isFile && f.extension.equals("pdf", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()
        if (files.isEmpty()) return Result.success()

        runCatching { setForeground(foregroundInfo(0, files.size)) }
        var last = BatchProgress(files.size, 0, 0, 0, 0)
        processor.process(files).collect { progress ->
            last = progress
            setProgress(
                workDataOf(
                    KEY_TOTAL to progress.total,
                    KEY_PROCESSED to progress.processed,
                    KEY_ADDED to progress.added,
                    KEY_DUPLICATES to progress.duplicates,
                    KEY_FAILED to progress.failed
                )
            )
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification(progress.processed, progress.total))
        }
        return Result.success(
            workDataOf(KEY_ADDED to last.added, KEY_DUPLICATES to last.duplicates, KEY_FAILED to last.failed)
        )
    }

    private fun foregroundInfo(processed: Int, total: Int): ForegroundInfo {
        val notification = buildNotification(processed, total)
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(processed: Int, total: Int): Notification {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Paper import", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Processing papers")
            .setContentText("$processed / $total")
            .setProgress(total, processed, false)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val KEY_TOTAL = "total"
        const val KEY_PROCESSED = "processed"
        const val KEY_ADDED = "added"
        const val KEY_DUPLICATES = "duplicates"
        const val KEY_FAILED = "failed"
        private const val CHANNEL_ID = "batch_import"
        private const val NOTIFICATION_ID = 4101
        private const val UNIQUE_NAME = "jurnalcore_batch_import"

        fun inboxDir(context: Context): File = File(context.filesDir, "inbox").apply { mkdirs() }

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<BatchImportWorker>().build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}

package com.booksmanhwa.platform.downloads

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.database.BooksManhwaDatabase
import com.booksmanhwa.platform.database.entity.DownloadEntity
import java.io.File
import java.util.UUID

interface DownloadScheduler {
    suspend fun enqueueDownload(
        contentType: ContentType,
        itemId: String,
        itemTitle: String,
        chapterId: String?,
        chapterTitle: String?,
        sourceUrl: String,
        suggestedFileName: String,
        mimeType: String? = null,
        expectedSha256: String? = null,
        allowedDomains: Set<String> = emptySet(),
        wifiOnly: Boolean = true
    ): String

    suspend fun cancelDownload(downloadId: String)
    suspend fun retryDownload(downloadId: String, wifiOnly: Boolean = true)
    suspend fun deleteDownloadAndFile(downloadId: String)
    fun resolveLocalFile(localRelativePath: String?): File?
}

class WorkManagerDownloadScheduler(
    context: Context,
    private val database: BooksManhwaDatabase,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : DownloadScheduler {

    private val appContext = context.applicationContext
    private val workManager: WorkManager by lazy { WorkManager.getInstance(appContext) }

    override suspend fun enqueueDownload(
        contentType: ContentType,
        itemId: String,
        itemTitle: String,
        chapterId: String?,
        chapterTitle: String?,
        sourceUrl: String,
        suggestedFileName: String,
        mimeType: String?,
        expectedSha256: String?,
        allowedDomains: Set<String>,
        wifiOnly: Boolean
    ): String {
        val chapterKey = chapterId ?: "__FULL__"
        val existing = database.downloadDao().findByItemAndChapter(contentType.name, itemId, chapterKey)
        val downloadId = existing?.downloadId ?: "dl_${UUID.randomUUID()}"
        val safeFileName = InputValidators.sanitizeFileName(suggestedFileName, maxLength = 96)
        val workRequest = buildWorkRequest(
            downloadId = downloadId,
            sourceUrl = sourceUrl,
            safeFileName = safeFileName,
            expectedSha256 = expectedSha256,
            allowedDomains = allowedDomains,
            wifiOnly = wifiOnly
        )
        val now = clockMs()
        database.downloadDao().upsert(
            DownloadEntity(
                downloadId = downloadId,
                contentType = contentType.name,
                itemId = itemId,
                itemTitle = itemTitle,
                chapterId = chapterId,
                chapterKey = chapterKey,
                chapterTitle = chapterTitle,
                status = DownloadStatus.QUEUED.name,
                bytesDownloaded = 0L,
                totalBytes = 0L,
                progressPercent = 0,
                localRelativePath = null,
                errorMessage = null,
                retryCount = existing?.retryCount ?: 0,
                workManagerId = workRequest.id.toString(),
                sourceUrl = sourceUrl,
                expectedSha256 = expectedSha256,
                mimeType = mimeType,
                allowedDomainsCsv = allowedDomains.joinToString(","),
                suggestedFileName = safeFileName,
                createdAtEpochMs = existing?.createdAtEpochMs ?: now,
                updatedAtEpochMs = now
            )
        )
        workManager.enqueueUniqueWork(uniqueWorkName(downloadId), ExistingWorkPolicy.REPLACE, workRequest)
        return downloadId
    }

    override suspend fun cancelDownload(downloadId: String) {
        workManager.cancelUniqueWork(uniqueWorkName(downloadId))
        database.downloadDao().updateStatusIfIn(
            downloadId = downloadId,
            newStatus = DownloadStatus.CANCELLED.name,
            allowedFromStatuses = listOf(
                DownloadStatus.QUEUED.name,
                DownloadStatus.DOWNLOADING.name,
                DownloadStatus.PAUSED.name
            ),
            errorMessage = null,
            updatedAt = clockMs()
        )
        database.downloadDao().getById(downloadId)?.suggestedFileName?.let { safeName ->
            val part = File(File(appContext.filesDir, DownloadWorker.OFFLINE_DIR_NAME), "$safeName.part")
            if (part.exists()) part.delete()
        }
    }

    override suspend fun retryDownload(downloadId: String, wifiOnly: Boolean) {
        val entity = database.downloadDao().getById(downloadId) ?: return
        val url = entity.sourceUrl?.takeIf { it.isNotBlank() } ?: return
        val safeName = entity.suggestedFileName?.takeIf { it.isNotBlank() }
            ?: InputValidators.sanitizeFileName("${entity.itemTitle}_${entity.downloadId}", maxLength = 96)
        val domains = entity.allowedDomainsCsv
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()

        val updatedRows = database.downloadDao().retryDownloadIfIn(
            downloadId = downloadId,
            queuedStatus = DownloadStatus.QUEUED.name,
            allowedFromStatuses = listOf(DownloadStatus.FAILED.name, DownloadStatus.CANCELLED.name),
            updatedAt = clockMs()
        )
        if (updatedRows == 0) return

        val workRequest = buildWorkRequest(
            downloadId = downloadId,
            sourceUrl = url,
            safeFileName = safeName,
            expectedSha256 = entity.expectedSha256,
            allowedDomains = domains,
            wifiOnly = wifiOnly
        )
        database.downloadDao().updateWorkManagerId(downloadId, workRequest.id.toString(), clockMs())
        workManager.enqueueUniqueWork(uniqueWorkName(downloadId), ExistingWorkPolicy.REPLACE, workRequest)
    }

    override suspend fun deleteDownloadAndFile(downloadId: String) {
        workManager.cancelUniqueWork(uniqueWorkName(downloadId))
        val entity = database.downloadDao().getById(downloadId)
        entity?.localRelativePath?.let { rel -> resolveLocalFile(rel)?.delete() }
        entity?.suggestedFileName?.let { safeName ->
            File(File(appContext.filesDir, DownloadWorker.OFFLINE_DIR_NAME), "$safeName.part").delete()
        }
        database.downloadDao().deleteById(downloadId)
    }

    override fun resolveLocalFile(localRelativePath: String?): File? {
        if (localRelativePath.isNullOrBlank()) return null
        val offlineRoot = File(appContext.filesDir, DownloadWorker.OFFLINE_DIR_NAME).canonicalFile
        val candidate = File(appContext.filesDir, localRelativePath).canonicalFile
        val rootPrefix = offlineRoot.path + File.separator
        if (!candidate.path.startsWith(rootPrefix)) return null
        return candidate.takeIf { it.exists() && it.isFile }
    }

    private fun buildWorkRequest(
        downloadId: String,
        sourceUrl: String,
        safeFileName: String,
        expectedSha256: String?,
        allowedDomains: Set<String>,
        wifiOnly: Boolean
    ) = OneTimeWorkRequestBuilder<DownloadWorker>()
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
        )
        .setInputData(
            Data.Builder()
                .putString(DownloadWorker.KEY_DOWNLOAD_ID, downloadId)
                .putString(DownloadWorker.KEY_URL, sourceUrl)
                .putString(DownloadWorker.KEY_FILE_NAME, safeFileName)
                .putString(DownloadWorker.KEY_EXPECTED_SHA256, expectedSha256.orEmpty())
                .putString(DownloadWorker.KEY_ALLOWED_DOMAINS, allowedDomains.joinToString(","))
                .putLong(DownloadWorker.KEY_MAX_BYTES, DownloadWorker.DEFAULT_MAX_DOWNLOAD_BYTES)
                .build()
        )
        .addTag(uniqueWorkName(downloadId))
        .build()

    private fun uniqueWorkName(downloadId: String): String = "dl_$downloadId"
}

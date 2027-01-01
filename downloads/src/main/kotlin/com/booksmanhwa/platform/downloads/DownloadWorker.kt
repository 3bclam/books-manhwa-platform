package com.booksmanhwa.platform.downloads

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.network.AddressPolicy
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.IanaIpAddressPolicy
import com.booksmanhwa.platform.core.network.NetworkErrorCode
import com.booksmanhwa.platform.core.network.NetworkRequest
import com.booksmanhwa.platform.core.network.SafeHttpClientFactory
import com.booksmanhwa.platform.core.network.StreamingDownloadResult
import com.booksmanhwa.platform.database.BooksManhwaDatabase
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * WorkManager worker that streams authorized HTTPS downloads safely into app-private
 * `filesDir/offline/` with SSRF/redirect validation, byte caps, optional SHA-256 verification,
 * cooperative cancellation cleanup, and atomic `.part` -> final rename.
 */
class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: return Result.failure()
        val url = inputData.getString(KEY_URL) ?: return Result.failure()
        val rawRelativeName = inputData.getString(KEY_FILE_NAME) ?: return Result.failure()
        val expectedSha256 = inputData.getString(KEY_EXPECTED_SHA256)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val maxBytes = inputData.getLong(KEY_MAX_BYTES, DEFAULT_MAX_DOWNLOAD_BYTES).coerceIn(1024L, MAX_HARD_CAP_BYTES)
        val allowedDomainsRaw = inputData.getString(KEY_ALLOWED_DOMAINS).orEmpty()
        val allowedDomains = allowedDomainsRaw.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()

        val db = BooksManhwaDatabase.create(applicationContext)
        val dao = db.downloadDao()

        val transitioned = dao.updateStatusIfIn(
            downloadId = downloadId,
            newStatus = DownloadStatus.DOWNLOADING.name,
            allowedFromStatuses = listOf(DownloadStatus.QUEUED.name, DownloadStatus.PAUSED.name),
            errorMessage = null,
            updatedAt = System.currentTimeMillis()
        )
        if (transitioned == 0) {
            return Result.success()
        }

        val offlineRoot = File(applicationContext.filesDir, OFFLINE_DIR_NAME).canonicalFile
        if (!offlineRoot.exists() && !offlineRoot.mkdirs()) {
            dao.updateStatusIfIn(
                downloadId = downloadId,
                newStatus = DownloadStatus.FAILED.name,
                allowedFromStatuses = listOf(DownloadStatus.DOWNLOADING.name),
                errorMessage = "Unable to create offline storage directory",
                updatedAt = System.currentTimeMillis()
            )
            return Result.failure()
        }

        val safeName = InputValidators.sanitizeFileName(rawRelativeName, maxLength = 96)
        val finalFile = File(offlineRoot, safeName).canonicalFile
        val partFile = File(offlineRoot, "$safeName.part").canonicalFile
        val rootPrefix = offlineRoot.path + File.separator
        if (!finalFile.path.startsWith(rootPrefix) || !partFile.path.startsWith(rootPrefix)) {
            dao.updateStatusIfIn(
                downloadId = downloadId,
                newStatus = DownloadStatus.FAILED.name,
                allowedFromStatuses = listOf(DownloadStatus.DOWNLOADING.name),
                errorMessage = "Invalid destination file path",
                updatedAt = System.currentTimeMillis()
            )
            return Result.failure()
        }

        val executor = BoundedRedirectExecutor(
            client = SafeHttpClientFactory.createUntrustedClient(addressPolicy = addressPolicy),
            addressPolicy = addressPolicy
        )
        val domainPredicate: ((String) -> Boolean)? = if (allowedDomains.isEmpty()) null else { host ->
            val lower = host.lowercase()
            allowedDomains.any { pat ->
                if (pat.startsWith("*.")) {
                    val suffix = pat.removePrefix("*.")
                    lower.endsWith(".$suffix") && lower.length > suffix.length + 1
                } else {
                    lower == pat
                }
            }
        }

        var lastReportedBytes = 0L
        var lastReportedPct = -1
        val digest = MessageDigest.getInstance("SHA-256")

        return try {
            val streamResult = FileOutputStream(partFile).use { fos ->
                executor.executeToSink(
                    requestSpec = NetworkRequest(
                        url = url,
                        method = "GET",
                        maxResponseBytes = maxBytes,
                        isDomainAllowed = domainPredicate
                    ),
                    onChunk = { buffer, len, totalRead, declaredLength ->
                        if (isStopped) {
                            throw CancellationException("Download cancelled by user or system")
                        }
                        fos.write(buffer, 0, len)
                        digest.update(buffer, 0, len)
                        val pct = if (declaredLength > 0L) ((totalRead * 100L) / declaredLength).toInt().coerceIn(0, 99) else 0
                        if (pct != lastReportedPct || totalRead - lastReportedBytes >= PROGRESS_BYTE_STEP) {
                            lastReportedPct = pct
                            lastReportedBytes = totalRead
                            dao.updateProgress(
                                downloadId = downloadId,
                                bytesDownloaded = totalRead,
                                totalBytes = if (declaredLength > 0L) declaredLength else totalRead,
                                progressPercent = pct,
                                updatedAt = System.currentTimeMillis()
                            )
                        }
                    }
                )
            }

            when (streamResult) {
                is StreamingDownloadResult.Success -> {
                    if (streamResult.statusCode !in 200..299) {
                        partFile.delete()
                        dao.updateStatusIfIn(
                            downloadId = downloadId,
                            newStatus = DownloadStatus.FAILED.name,
                            allowedFromStatuses = listOf(DownloadStatus.DOWNLOADING.name),
                            errorMessage = "HTTP ${streamResult.statusCode}",
                            updatedAt = System.currentTimeMillis()
                        )
                        return Result.failure()
                    }
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (expectedSha256 != null && actualSha != expectedSha256) {
                        partFile.delete()
                        dao.updateStatusIfIn(
                            downloadId = downloadId,
                            newStatus = DownloadStatus.FAILED.name,
                            allowedFromStatuses = listOf(DownloadStatus.DOWNLOADING.name),
                            errorMessage = "SHA-256 verification failed",
                            updatedAt = System.currentTimeMillis()
                        )
                        return Result.failure()
                    }
                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    val size = finalFile.length()
                    dao.markCompleted(
                        downloadId = downloadId,
                        completedStatus = DownloadStatus.COMPLETED.name,
                        bytesDownloaded = size,
                        totalBytes = size,
                        localRelativePath = "$OFFLINE_DIR_NAME/${finalFile.name}",
                        updatedAt = System.currentTimeMillis()
                    )
                    Result.success()
                }
                is StreamingDownloadResult.Failure -> {
                    partFile.delete()
                    dao.updateStatusIfIn(
                        downloadId = downloadId,
                        newStatus = DownloadStatus.FAILED.name,
                        allowedFromStatuses = listOf(DownloadStatus.DOWNLOADING.name),
                        errorMessage = streamResult.message,
                        updatedAt = System.currentTimeMillis()
                    )
                    if (streamResult.code == NetworkErrorCode.IO_FAILURE || streamResult.code == NetworkErrorCode.DNS_FAILURE) {
                        if (runAttemptCount < 2) Result.retry() else Result.failure()
                    } else {
                        Result.failure()
                    }
                }
            }
        } catch (ce: CancellationException) {
            partFile.delete()
            dao.updateStatusIfIn(
                downloadId = downloadId,
                newStatus = DownloadStatus.CANCELLED.name,
                allowedFromStatuses = listOf(DownloadStatus.DOWNLOADING.name, DownloadStatus.QUEUED.name),
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
            throw ce
        } catch (e: Exception) {
            partFile.delete()
            dao.updateStatusIfIn(
                downloadId = downloadId,
                newStatus = DownloadStatus.FAILED.name,
                allowedFromStatuses = listOf(DownloadStatus.DOWNLOADING.name),
                errorMessage = e.message ?: "Download failed",
                updatedAt = System.currentTimeMillis()
            )
            Result.failure()
        }
    }

    companion object {
        const val OFFLINE_DIR_NAME = "offline"
        const val KEY_DOWNLOAD_ID = "download_id"
        const val KEY_URL = "url"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_EXPECTED_SHA256 = "expected_sha256"
        const val KEY_MAX_BYTES = "max_bytes"
        const val KEY_ALLOWED_DOMAINS = "allowed_domains"
        const val DEFAULT_MAX_DOWNLOAD_BYTES = 100L * 1024L * 1024L
        const val MAX_HARD_CAP_BYTES = 200L * 1024L * 1024L
        private const val PROGRESS_BYTE_STEP = 128L * 1024L

        internal var addressPolicy: AddressPolicy = IanaIpAddressPolicy
    }
}

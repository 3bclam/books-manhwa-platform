package com.booksmanhwa.platform.database.repository

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import com.booksmanhwa.platform.core.common.ArabicNormalizer
import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.common.UrlErrorCode
import com.booksmanhwa.platform.core.common.UrlValidationResult
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppErrorCode
import com.booksmanhwa.platform.core.model.AppResult
import com.booksmanhwa.platform.core.model.ContentIdentity
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.model.SearchHistoryItem
import com.booksmanhwa.platform.core.model.UnifiedLibraryItem
import com.booksmanhwa.platform.core.model.UserCollection
import com.booksmanhwa.platform.database.BooksManhwaDatabase
import com.booksmanhwa.platform.database.entity.CollectionEntity
import com.booksmanhwa.platform.database.entity.RepositoryEntity
import com.booksmanhwa.platform.database.entity.SearchHistoryEntity
import com.booksmanhwa.platform.database.mapper.EntityMappers.toDomain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.UUID

interface LibraryRepository {
    fun observeLibraryItems(): Flow<List<UnifiedLibraryItem>>
    fun observeCollections(): Flow<List<UserCollection>>
    suspend fun createCollection(name: String): AppResult<Unit>
    suspend fun deleteCollection(collectionId: String)

    fun observeSearchHistory(limit: Int = 20): Flow<List<SearchHistoryItem>>
    suspend fun recordSearch(query: String, category: ContentType?)
    suspend fun deleteSearchEntry(id: Long)
    suspend fun clearSearchHistory()

    fun observeDownloads(): Flow<List<DownloadItem>>
    suspend fun cancelDownload(downloadId: String)
    suspend fun retryDownload(downloadId: String)

    fun observeRepositories(): Flow<List<RepositoryRecord>>
    suspend fun addExternalRepository(name: String, rawUrl: String): AppResult<RepositoryRecord>
    suspend fun setRepositoryEnabled(repoId: String, enabled: Boolean)
    suspend fun removeRepository(repoId: String): AppResult<Unit>

    fun observeExtensions(): Flow<List<ExtensionRecord>>
    suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean)
}

class RoomLibraryRepository(
    private val db: BooksManhwaDatabase,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) : LibraryRepository {

    override fun observeLibraryItems(): Flow<List<UnifiedLibraryItem>> {
        return combine(
            db.bookDao().observeLibraryBooks(),
            db.seriesDao().observeLibrarySeries(),
            db.readingProgressDao().observeLatestPerItem()
        ) { books, series, progressList ->
            val latestProgress = progressList
                .groupBy { "${it.contentType}:${it.itemId}" }
                .mapValues { (_, items) -> items.maxByOrNull { it.updatedAtEpochMs } }

            val bookItems = books.map { b ->
                val domain = b.toDomain()
                val prog = latestProgress["${ContentType.BOOK.name}:${domain.id}"]
                UnifiedLibraryItem(
                    itemId = domain.id,
                    contentType = ContentType.BOOK,
                    sourceId = domain.sourceId,
                    title = domain.title,
                    creator = domain.author,
                    coverRef = domain.localCoverPath ?: domain.coverUrl,
                    languageTag = domain.languageTag,
                    isFavorite = domain.isFavorite,
                    readingStatus = domain.readingStatus,
                    progressPercent = prog?.percentComplete ?: 0f,
                    lastUpdatedEpochMs = maxOf(domain.updatedAtEpochMs, prog?.updatedAtEpochMs ?: 0L)
                )
            }

            val seriesItems = series.map { s ->
                val domain = s.toDomain()
                val prog = latestProgress["${domain.contentType.name}:${domain.id}"]
                UnifiedLibraryItem(
                    itemId = domain.id,
                    contentType = domain.contentType,
                    sourceId = domain.sourceId,
                    title = domain.title,
                    creator = domain.author ?: domain.artist,
                    coverRef = domain.localCoverPath ?: domain.coverUrl,
                    languageTag = domain.languageTag,
                    isFavorite = domain.isFavorite,
                    readingStatus = domain.readingStatus,
                    progressPercent = prog?.percentComplete ?: 0f,
                    lastUpdatedEpochMs = maxOf(domain.updatedAtEpochMs, prog?.updatedAtEpochMs ?: 0L)
                )
            }

            (bookItems + seriesItems).sortedByDescending { it.lastUpdatedEpochMs }
        }
    }

    override fun observeCollections(): Flow<List<UserCollection>> =
        db.collectionDao().observeCollectionsWithCounts().map { list ->
            list.map { it.toDomain() }
        }

    override suspend fun createCollection(name: String): AppResult<Unit> {
        val trimmed = name.trim()
        if (trimmed.length < 2) {
            return AppResult.Failure(
                AppError.Validation(
                    reason = "Collection name must be at least 2 characters",
                    code = AppErrorCode.COLLECTION_NAME_TOO_SHORT
                )
            )
        }
        return try {
            db.collectionDao().insert(
                CollectionEntity(
                    collectionId = "col_${UUID.randomUUID()}",
                    name = trimmed,
                    sortOrder = 0,
                    createdAtEpochMs = clockMs()
                )
            )
            AppResult.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SQLiteConstraintException) {
            AppResult.Failure(
                AppError.Conflict(
                    reason = "A collection with that name already exists",
                    code = AppErrorCode.COLLECTION_DUPLICATE
                )
            )
        } catch (e: SQLiteException) {
            AppResult.Failure(
                AppError.Storage(
                    reason = e.message ?: "Database storage error",
                    code = AppErrorCode.STORAGE_ERROR
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(
                AppError.Unknown(
                    message = e.message ?: "Unexpected error",
                    code = AppErrorCode.UNKNOWN_ERROR
                )
            )
        }
    }

    override suspend fun deleteCollection(collectionId: String) {
        db.collectionDao().deleteById(collectionId)
    }

    override fun observeSearchHistory(limit: Int): Flow<List<SearchHistoryItem>> =
        db.searchHistoryDao().observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override suspend fun recordSearch(query: String, category: ContentType?) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val normalized = ArabicNormalizer.normalize(trimmed)
        if (normalized.isEmpty()) return
        try {
            db.withTransaction {
                val existing = db.searchHistoryDao().findByNormalized(normalized)
                db.searchHistoryDao().upsert(
                    SearchHistoryEntity(
                        id = existing?.id ?: 0L,
                        query = trimmed,
                        normalizedQuery = normalized,
                        categoryFilter = category?.name,
                        searchedAtEpochMs = clockMs()
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SQLiteConstraintException) {
            // Concurrent duplicate normalizedQuery insert; ignore safely instead of crashing.
        }
    }

    override suspend fun deleteSearchEntry(id: Long) {
        db.searchHistoryDao().deleteById(id)
    }

    override suspend fun clearSearchHistory() {
        db.searchHistoryDao().clearAll()
    }

    override fun observeDownloads(): Flow<List<DownloadItem>> =
        db.downloadDao().observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun cancelDownload(downloadId: String) {
        db.downloadDao().updateStatusIfIn(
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
    }

    override suspend fun retryDownload(downloadId: String) {
        db.downloadDao().retryDownloadIfIn(
            downloadId = downloadId,
            queuedStatus = DownloadStatus.QUEUED.name,
            allowedFromStatuses = listOf(
                DownloadStatus.FAILED.name,
                DownloadStatus.CANCELLED.name
            ),
            updatedAt = clockMs()
        )
    }

    override fun observeRepositories(): Flow<List<RepositoryRecord>> =
        db.repositoryDao().observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun addExternalRepository(name: String, rawUrl: String): AppResult<RepositoryRecord> {
        val trimmedName = name.trim()
        if (trimmedName.length < 2) {
            return AppResult.Failure(
                AppError.Validation(
                    reason = "Repository name must be at least 2 characters",
                    code = AppErrorCode.REPO_NAME_TOO_SHORT
                )
            )
        }
        val validatedUrl = when (val res = InputValidators.validateRepositoryUrl(rawUrl)) {
            is UrlValidationResult.Invalid -> return AppResult.Failure(
                AppError.Validation(reason = res.reason, code = res.code.toAppErrorCode())
            )
            is UrlValidationResult.Valid -> res.normalizedUrl
        }
        val repoId = ContentIdentity.computeStableRepoId(validatedUrl)
        return try {
            db.withTransaction {
                if (db.repositoryDao().getById(repoId) != null ||
                    db.repositoryDao().getByManifestUrl(validatedUrl) != null
                ) {
                    return@withTransaction AppResult.Failure(
                        AppError.Conflict(
                            reason = "Repository URL is already registered",
                            code = AppErrorCode.REPO_DUPLICATE
                        )
                    )
                }
                val entity = RepositoryEntity(
                    repoId = repoId,
                    name = trimmedName,
                    manifestUrl = validatedUrl,
                    tier = RepositoryTier.EXTERNAL.name,
                    signingKeyId = null,
                    signingPublicKeyBase64 = null,
                    isEnabled = true,
                    // Manifest fetching and Ed25519 signature verification are implemented in Phase 2.
                    health = RepositoryHealth.UNKNOWN.name,
                    lastError = null,
                    lastCheckedAtEpochMs = null,
                    addedAtEpochMs = clockMs()
                )
                db.repositoryDao().upsert(entity)
                AppResult.Success(entity.toDomain())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SQLiteConstraintException) {
            AppResult.Failure(
                AppError.Conflict(
                    reason = "Repository URL is already registered",
                    code = AppErrorCode.REPO_DUPLICATE
                )
            )
        } catch (e: SQLiteException) {
            AppResult.Failure(
                AppError.Storage(
                    reason = e.message ?: "Database storage error",
                    code = AppErrorCode.STORAGE_ERROR
                )
            )
        }
    }

    override suspend fun setRepositoryEnabled(repoId: String, enabled: Boolean) {
        db.repositoryDao().setEnabled(repoId, enabled)
    }

    override suspend fun removeRepository(repoId: String): AppResult<Unit> {
        return try {
            db.withTransaction {
                val installed = db.extensionDao().getByRepoId(repoId)
                if (installed.isNotEmpty()) {
                    return@withTransaction AppResult.Failure(
                        AppError.Conflict(
                            reason = "Uninstall extensions belonging to this repository before removing it",
                            code = AppErrorCode.REPO_HAS_EXTENSIONS
                        )
                    )
                }
                db.repositoryDao().deleteById(repoId)
                AppResult.Success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SQLiteConstraintException) {
            AppResult.Failure(
                AppError.Conflict(
                    reason = "Uninstall extensions belonging to this repository before removing it",
                    code = AppErrorCode.REPO_HAS_EXTENSIONS
                )
            )
        } catch (e: SQLiteException) {
            AppResult.Failure(
                AppError.Storage(
                    reason = e.message ?: "Database storage error",
                    code = AppErrorCode.STORAGE_ERROR
                )
            )
        }
    }

    override fun observeExtensions(): Flow<List<ExtensionRecord>> =
        db.extensionDao().observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        db.extensionDao().setEnabled(extensionId, enabled)
    }

    private fun UrlErrorCode.toAppErrorCode(): AppErrorCode = when (this) {
        UrlErrorCode.EMPTY -> AppErrorCode.URL_EMPTY
        UrlErrorCode.MALFORMED -> AppErrorCode.URL_MALFORMED
        UrlErrorCode.HTTPS_REQUIRED -> AppErrorCode.URL_HTTPS_REQUIRED
        UrlErrorCode.USERINFO_FORBIDDEN -> AppErrorCode.URL_USERINFO_FORBIDDEN
        UrlErrorCode.MISSING_HOST -> AppErrorCode.URL_MISSING_HOST
        UrlErrorCode.INVALID_PORT -> AppErrorCode.URL_INVALID_PORT
        UrlErrorCode.BLOCKED_HOST -> AppErrorCode.URL_BLOCKED_HOST
    }
}

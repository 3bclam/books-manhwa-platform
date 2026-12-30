package com.booksmanhwa.platform.database.repository

import com.booksmanhwa.platform.core.common.ArabicNormalizer
import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.common.UrlValidationResult
import com.booksmanhwa.platform.core.model.AppError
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
            db.readingProgressDao().observeRecent(200)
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
            return AppResult.Failure(AppError.Validation("Collection name must be at least 2 characters"))
        }
        return runCatching {
            db.collectionDao().insert(
                CollectionEntity(
                    collectionId = "col_${UUID.randomUUID()}",
                    name = trimmed,
                    sortOrder = 0,
                    createdAtEpochMs = clockMs()
                )
            )
            AppResult.Success(Unit)
        }.getOrElse {
            AppResult.Failure(AppError.Conflict("A collection with that name already exists"))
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

    override suspend fun deleteSearchEntry(id: Long) {
        db.searchHistoryDao().deleteById(id)
    }

    override suspend fun clearSearchHistory() {
        db.searchHistoryDao().clearAll()
    }

    override fun observeDownloads(): Flow<List<DownloadItem>> =
        db.downloadDao().observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun cancelDownload(downloadId: String) {
        db.downloadDao().updateStatus(
            downloadId = downloadId,
            status = DownloadStatus.CANCELLED.name,
            errorMessage = null,
            updatedAt = clockMs()
        )
    }

    override suspend fun retryDownload(downloadId: String) {
        db.downloadDao().updateStatus(
            downloadId = downloadId,
            status = DownloadStatus.QUEUED.name,
            errorMessage = null,
            updatedAt = clockMs()
        )
    }

    override fun observeRepositories(): Flow<List<RepositoryRecord>> =
        db.repositoryDao().observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun addExternalRepository(name: String, rawUrl: String): AppResult<RepositoryRecord> {
        val trimmedName = name.trim()
        if (trimmedName.length < 2) {
            return AppResult.Failure(AppError.Validation("Repository name must be at least 2 characters"))
        }
        val validatedUrl = when (val res = InputValidators.validateRepositoryUrl(rawUrl)) {
            is UrlValidationResult.Invalid -> return AppResult.Failure(AppError.Validation(res.reason))
            is UrlValidationResult.Valid -> res.normalizedUrl
        }
        val repoId = ContentIdentity.computeStableRepoId(validatedUrl)
        if (db.repositoryDao().getById(repoId) != null) {
            return AppResult.Failure(AppError.Conflict("Repository URL is already registered"))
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
        return AppResult.Success(entity.toDomain())
    }

    override suspend fun setRepositoryEnabled(repoId: String, enabled: Boolean) {
        db.repositoryDao().setEnabled(repoId, enabled)
    }

    override suspend fun removeRepository(repoId: String): AppResult<Unit> {
        val installed = db.extensionDao().getByRepoId(repoId)
        if (installed.isNotEmpty()) {
            return AppResult.Failure(
                AppError.Conflict("Uninstall extensions belonging to this repository before removing it")
            )
        }
        db.repositoryDao().deleteById(repoId)
        return AppResult.Success(Unit)
    }

    override fun observeExtensions(): Flow<List<ExtensionRecord>> =
        db.extensionDao().observeAll().map { list -> list.map { it.toDomain() } }

    override suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        db.extensionDao().setEnabled(extensionId, enabled)
    }
}

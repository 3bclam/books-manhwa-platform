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
import com.booksmanhwa.platform.core.model.Book
import com.booksmanhwa.platform.core.model.ContentIdentity
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.ReadingHistoryEntry
import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.model.SavedNote
import com.booksmanhwa.platform.core.model.SavedQuote
import com.booksmanhwa.platform.core.model.SearchHistoryItem
import com.booksmanhwa.platform.core.model.Series
import com.booksmanhwa.platform.core.model.UnifiedLibraryItem
import com.booksmanhwa.platform.core.model.UserCollection
import com.booksmanhwa.platform.database.BooksManhwaDatabase
import com.booksmanhwa.platform.database.entity.CollectionEntity
import com.booksmanhwa.platform.database.entity.ExtensionEntity
import com.booksmanhwa.platform.database.entity.NoteEntity
import com.booksmanhwa.platform.database.entity.QuoteEntity
import com.booksmanhwa.platform.database.entity.ReadingProgressEntity
import com.booksmanhwa.platform.database.entity.RepositoryEntity
import com.booksmanhwa.platform.database.entity.SearchHistoryEntity
import com.booksmanhwa.platform.database.mapper.EntityMappers.toDomain
import com.booksmanhwa.platform.database.mapper.EntityMappers.toEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.UUID

sealed interface SaveQuoteResult {
    data class Saved(val quote: SavedQuote) : SaveQuoteResult
    data class Duplicate(val existing: SavedQuote) : SaveQuoteResult
}

interface LibraryRepository {
    fun observeLibraryItems(): Flow<List<UnifiedLibraryItem>>
    fun observeReadingHistory(): Flow<List<ReadingHistoryEntry>>
    fun observeCollections(): Flow<List<UserCollection>>
    suspend fun createCollection(name: String): AppResult<Unit>
    suspend fun deleteCollection(collectionId: String)

    suspend fun getBookById(bookId: String): Book?
    suspend fun upsertBook(book: Book)
    suspend fun setBookFavorite(bookId: String, favorite: Boolean)
    suspend fun getSeriesById(seriesId: String): Series?
    suspend fun recordReadingProgress(
        contentType: ContentType,
        itemId: String,
        chapterId: String?,
        locatorJson: String,
        percentComplete: Float
    )
    suspend fun getLatestProgressPercent(contentType: ContentType, itemId: String): Float

    fun observeQuotes(): Flow<List<SavedQuote>>
    fun observeQuotesForItem(itemId: String): Flow<List<SavedQuote>>
    suspend fun addQuote(
        contentType: ContentType,
        itemId: String,
        bookTitle: String,
        author: String?,
        chapterIndex: Int,
        chapterTitle: String?,
        locatorJson: String,
        selectedText: String,
        isRtl: Boolean
    ): SaveQuoteResult
    suspend fun deleteQuote(quoteId: String)

    fun observeNotes(): Flow<List<SavedNote>>
    fun observeNotesForItem(itemId: String): Flow<List<SavedNote>>
    suspend fun addNote(
        contentType: ContentType,
        itemId: String,
        bookTitle: String,
        author: String?,
        chapterIndex: Int,
        chapterTitle: String?,
        locatorJson: String,
        selectedText: String,
        noteText: String,
        isRtl: Boolean
    ): SavedNote
    suspend fun updateNote(noteId: String, noteText: String)
    suspend fun deleteNote(noteId: String)

    fun observeSearchHistory(limit: Int = 20): Flow<List<SearchHistoryItem>>
    suspend fun recordSearch(query: String, category: ContentType?)
    suspend fun deleteSearchEntry(id: Long)
    suspend fun clearSearchHistory()

    fun observeDownloads(): Flow<List<DownloadItem>>
    suspend fun cancelDownload(downloadId: String)
    suspend fun retryDownload(downloadId: String)

    fun observeRepositories(): Flow<List<RepositoryRecord>>
    suspend fun addExternalRepository(
        name: String,
        rawUrl: String,
        tier: RepositoryTier = RepositoryTier.EXTERNAL,
        fixedRepoId: String? = null
    ): AppResult<RepositoryRecord>
    suspend fun upsertVerifiedRepository(record: RepositoryRecord)
    suspend fun updateRepositoryHealth(
        repoId: String,
        health: RepositoryHealth,
        lastError: String?,
        signingKeyId: String? = null,
        signingPublicKeyBase64: String? = null
    )
    suspend fun setRepositoryEnabled(repoId: String, enabled: Boolean)
    suspend fun removeRepository(repoId: String): AppResult<Unit>

    fun observeExtensions(): Flow<List<ExtensionRecord>>
    suspend fun upsertExtension(record: ExtensionRecord, sha256: String?, localBundlePath: String?)
    suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean)
    suspend fun deleteExtension(extensionId: String)
}

@Serializable
data class HighlightsExportBundle(
    val schemaVersion: Int = 1,
    val exportedAtEpochMs: Long,
    val quotes: List<SavedQuote>,
    val notes: List<SavedNote>
)

object HighlightsExporter {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun toMarkdown(quotes: List<SavedQuote>, notes: List<SavedNote>): String = buildString {
        appendLine("# Books & Manhwa — My Highlights")
        appendLine()
        if (quotes.isNotEmpty()) {
            appendLine("## Quotes (${quotes.size})")
            appendLine()
            quotes.forEach { q ->
                appendLine("> ${q.selectedText.replace("\n", "\n> ")}")
                val ch = q.chapterTitle?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                val by = q.author?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
                appendLine("— **${q.bookTitle}**$by$ch")
                appendLine()
            }
        }
        if (notes.isNotEmpty()) {
            appendLine("## Notes (${notes.size})")
            appendLine()
            notes.forEach { n ->
                if (n.selectedText.isNotBlank()) {
                    appendLine("> ${n.selectedText.replace("\n", "\n> ")}")
                }
                appendLine("**Note:** ${n.noteText}")
                val ch = n.chapterTitle?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                val by = n.author?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
                appendLine("— **${n.bookTitle}**$by$ch")
                appendLine()
            }
        }
    }

    fun toJson(quotes: List<SavedQuote>, notes: List<SavedNote>, exportedAtEpochMs: Long = System.currentTimeMillis()): String =
        json.encodeToString(HighlightsExportBundle(exportedAtEpochMs = exportedAtEpochMs, quotes = quotes, notes = notes))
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

    override fun observeReadingHistory(): Flow<List<ReadingHistoryEntry>> {
        return combine(
            db.readingProgressDao().observeLatestPerItem(),
            db.bookDao().observeLibraryBooks(),
            db.seriesDao().observeLibrarySeries()
        ) { progressList, books, series ->
            val booksById = books.associateBy { it.id }
            val seriesById = series.associateBy { it.id }
            progressList.mapNotNull { rp ->
                val ct = ContentType.entries.firstOrNull { it.name == rp.contentType } ?: ContentType.BOOK
                val b = booksById[rp.itemId]
                val s = seriesById[rp.itemId]
                val title = b?.title ?: s?.title ?: return@mapNotNull null
                val creator = b?.author ?: s?.author ?: s?.artist
                ReadingHistoryEntry(
                    progressId = rp.progressId,
                    contentType = ct,
                    itemId = rp.itemId,
                    title = title,
                    creator = creator,
                    percentComplete = rp.percentComplete,
                    isCompleted = rp.isCompleted,
                    locatorJson = rp.locatorJson,
                    updatedAtEpochMs = rp.updatedAtEpochMs
                )
            }.sortedByDescending { it.updatedAtEpochMs }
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

    override suspend fun getBookById(bookId: String): Book? =
        db.bookDao().getById(bookId)?.toDomain()

    override suspend fun upsertBook(book: Book) {
        db.bookDao().upsert(book.toEntity())
    }

    override suspend fun setBookFavorite(bookId: String, favorite: Boolean) {
        db.bookDao().setFavorite(bookId, favorite, clockMs())
    }

    override suspend fun getSeriesById(seriesId: String): Series? =
        db.seriesDao().getById(seriesId)?.toDomain()

    override suspend fun recordReadingProgress(
        contentType: ContentType,
        itemId: String,
        chapterId: String?,
        locatorJson: String,
        percentComplete: Float
    ) {
        val clamped = percentComplete.coerceIn(0f, 100f)
        val chapterKey = chapterId ?: "__root__"
        val progressId = "prog_${contentType.name}_${itemId}_$chapterKey"
        db.readingProgressDao().upsert(
            ReadingProgressEntity(
                progressId = progressId,
                contentType = contentType.name,
                itemId = itemId,
                chapterId = chapterId,
                chapterKey = chapterKey,
                locatorJson = locatorJson,
                percentComplete = clamped,
                isCompleted = clamped >= 99.5f,
                updatedAtEpochMs = clockMs()
            )
        )
    }

    override suspend fun getLatestProgressPercent(contentType: ContentType, itemId: String): Float =
        db.readingProgressDao().observeLatestForItem(contentType.name, itemId).first()?.percentComplete ?: 0f

    override fun observeQuotes(): Flow<List<SavedQuote>> =
        db.quoteDao().observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeQuotesForItem(itemId: String): Flow<List<SavedQuote>> =
        db.quoteDao().observeForItem(itemId).map { list -> list.map { it.toDomain() } }

    override suspend fun addQuote(
        contentType: ContentType,
        itemId: String,
        bookTitle: String,
        author: String?,
        chapterIndex: Int,
        chapterTitle: String?,
        locatorJson: String,
        selectedText: String,
        isRtl: Boolean
    ): SaveQuoteResult {
        val trimmed = selectedText.trim()
        val hash = computeQuoteHash(itemId, chapterIndex, trimmed)
        return db.withTransaction {
            val existing = db.quoteDao().findByHash(itemId, hash)
            if (existing != null) {
                return@withTransaction SaveQuoteResult.Duplicate(existing.toDomain())
            }
            val entity = QuoteEntity(
                quoteId = "qt_${UUID.randomUUID()}",
                contentType = contentType.name,
                itemId = itemId,
                bookTitle = bookTitle.trim().ifEmpty { "Untitled Book" },
                author = author?.trim()?.takeIf { it.isNotEmpty() },
                chapterIndex = chapterIndex.coerceAtLeast(0),
                chapterTitle = chapterTitle?.trim()?.takeIf { it.isNotEmpty() },
                locatorJson = locatorJson,
                selectedText = trimmed,
                normalizedHash = hash,
                isRtl = isRtl,
                createdAtEpochMs = clockMs()
            )
            val rowId = db.quoteDao().insertIgnore(entity)
            if (rowId == -1L) {
                val dup = db.quoteDao().findByHash(itemId, hash)
                if (dup != null) return@withTransaction SaveQuoteResult.Duplicate(dup.toDomain())
            }
            SaveQuoteResult.Saved(entity.toDomain())
        }
    }

    override suspend fun deleteQuote(quoteId: String) {
        db.quoteDao().deleteById(quoteId)
    }

    override fun observeNotes(): Flow<List<SavedNote>> =
        db.noteDao().observeAll().map { list -> list.map { it.toDomain() } }

    override fun observeNotesForItem(itemId: String): Flow<List<SavedNote>> =
        db.noteDao().observeForItem(itemId).map { list -> list.map { it.toDomain() } }

    override suspend fun addNote(
        contentType: ContentType,
        itemId: String,
        bookTitle: String,
        author: String?,
        chapterIndex: Int,
        chapterTitle: String?,
        locatorJson: String,
        selectedText: String,
        noteText: String,
        isRtl: Boolean
    ): SavedNote {
        val now = clockMs()
        val entity = NoteEntity(
            noteId = "nt_${UUID.randomUUID()}",
            contentType = contentType.name,
            itemId = itemId,
            bookTitle = bookTitle.trim().ifEmpty { "Untitled Book" },
            author = author?.trim()?.takeIf { it.isNotEmpty() },
            chapterIndex = chapterIndex.coerceAtLeast(0),
            chapterTitle = chapterTitle?.trim()?.takeIf { it.isNotEmpty() },
            locatorJson = locatorJson,
            selectedText = selectedText.trim(),
            noteText = noteText.trim(),
            isRtl = isRtl,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        db.noteDao().upsert(entity)
        return entity.toDomain()
    }

    override suspend fun updateNote(noteId: String, noteText: String) {
        db.noteDao().updateText(noteId, noteText.trim(), clockMs())
    }

    override suspend fun deleteNote(noteId: String) {
        db.noteDao().deleteById(noteId)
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

    override suspend fun addExternalRepository(
        name: String,
        rawUrl: String,
        tier: RepositoryTier,
        fixedRepoId: String?
    ): AppResult<RepositoryRecord> {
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
        val repoId = fixedRepoId?.takeIf { it.isNotBlank() } ?: ContentIdentity.computeStableRepoId(validatedUrl)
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
                    tier = tier.name,
                    signingKeyId = null,
                    signingPublicKeyBase64 = null,
                    isEnabled = true,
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

    override suspend fun upsertVerifiedRepository(record: RepositoryRecord) {
        db.repositoryDao().upsert(record.toEntity())
    }

    override suspend fun updateRepositoryHealth(
        repoId: String,
        health: RepositoryHealth,
        lastError: String?,
        signingKeyId: String?,
        signingPublicKeyBase64: String?
    ) {
        db.withTransaction {
            val existing = db.repositoryDao().getById(repoId) ?: return@withTransaction
            db.repositoryDao().upsert(
                existing.copy(
                    health = health.name,
                    lastError = lastError,
                    signingKeyId = signingKeyId ?: existing.signingKeyId,
                    signingPublicKeyBase64 = signingPublicKeyBase64 ?: existing.signingPublicKeyBase64,
                    lastCheckedAtEpochMs = clockMs()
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

    override suspend fun upsertExtension(
        record: ExtensionRecord,
        sha256: String?,
        localBundlePath: String?
    ) {
        db.extensionDao().upsert(
            ExtensionEntity(
                extensionId = record.extensionId,
                repoId = record.repoId,
                name = record.name,
                description = record.description,
                author = record.author,
                versionName = record.versionName,
                versionCode = record.versionCode,
                apiVersion = record.apiVersion,
                runtimeType = record.runtimeType.name,
                supportedTypesJson = Json.encodeToString(record.supportedTypes.map { it.name }),
                supportedLanguagesJson = Json.encodeToString(record.supportedLanguages),
                requiredPermissionsJson = Json.encodeToString(record.requiredPermissions),
                sha256 = sha256,
                localBundlePath = localBundlePath,
                isEnabled = record.isEnabled,
                autoUpdate = record.autoUpdate,
                consecutiveFailures = record.consecutiveFailures,
                lastError = record.lastError,
                installedAtEpochMs = record.installedAtEpochMs
            )
        )
    }

    override suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        db.extensionDao().setEnabled(extensionId, enabled)
    }

    override suspend fun deleteExtension(extensionId: String) {
        db.extensionDao().deleteById(extensionId)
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

    companion object {
        fun computeQuoteHash(itemId: String, chapterIndex: Int, text: String): String {
            val normalized = ArabicNormalizer.normalize(text).lowercase()
            val input = "$itemId|$chapterIndex|$normalized".toByteArray(Charsets.UTF_8)
            val digest = MessageDigest.getInstance("SHA-256").digest(input)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

package com.booksmanhwa.platform.database.mapper

import com.booksmanhwa.platform.core.model.Book
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.ExtensionRuntimeType
import com.booksmanhwa.platform.core.model.LibraryReadingStatus
import com.booksmanhwa.platform.core.model.PublicationStatus
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.ReadingProgress
import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.model.SavedNote
import com.booksmanhwa.platform.core.model.SavedQuote
import com.booksmanhwa.platform.core.model.SearchHistoryItem
import com.booksmanhwa.platform.core.model.Series
import com.booksmanhwa.platform.core.model.UserCollection
import com.booksmanhwa.platform.database.dao.CollectionWithCount
import com.booksmanhwa.platform.database.entity.BookEntity
import com.booksmanhwa.platform.database.entity.DownloadEntity
import com.booksmanhwa.platform.database.entity.ExtensionEntity
import com.booksmanhwa.platform.database.entity.NoteEntity
import com.booksmanhwa.platform.database.entity.QuoteEntity
import com.booksmanhwa.platform.database.entity.ReadingProgressEntity
import com.booksmanhwa.platform.database.entity.RepositoryEntity
import com.booksmanhwa.platform.database.entity.SearchHistoryEntity
import com.booksmanhwa.platform.database.entity.SeriesEntity
import kotlinx.serialization.json.Json

internal object EntityMappers {
    const val CORRUPT_PERMISSIONS_SENTINEL = "__CORRUPT_PERMISSIONS_METADATA__"
    private val json = Json { ignoreUnknownKeys = true }

    private fun decodeStringList(raw: String): List<String> =
        runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())

    private fun decodeStringListStrict(raw: String): List<String>? =
        runCatching { json.decodeFromString<List<String>>(raw) }.getOrNull()

    private fun encodeStringList(list: List<String>): String =
        json.encodeToString(list)

    private inline fun <reified T : Enum<T>> safeEnum(name: String, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback

    fun RepositoryEntity.toDomain(): RepositoryRecord = RepositoryRecord(
        repoId = repoId,
        name = name,
        manifestUrl = manifestUrl,
        tier = safeEnum(tier, RepositoryTier.EXTERNAL),
        signingKeyId = signingKeyId,
        signingPublicKeyBase64 = signingPublicKeyBase64,
        isEnabled = isEnabled,
        health = safeEnum(health, RepositoryHealth.UNKNOWN),
        lastError = lastError,
        lastCheckedAtEpochMs = lastCheckedAtEpochMs,
        addedAtEpochMs = addedAtEpochMs
    )

    fun RepositoryRecord.toEntity(): RepositoryEntity = RepositoryEntity(
        repoId = repoId,
        name = name,
        manifestUrl = manifestUrl,
        tier = tier.name,
        signingKeyId = signingKeyId,
        signingPublicKeyBase64 = signingPublicKeyBase64,
        isEnabled = isEnabled,
        health = health.name,
        lastError = lastError,
        lastCheckedAtEpochMs = lastCheckedAtEpochMs,
        addedAtEpochMs = addedAtEpochMs
    )

    fun ExtensionEntity.toDomain(): ExtensionRecord {
        val parsedPermissions = decodeStringListStrict(requiredPermissionsJson)
        val hasCorruptPermissions = parsedPermissions == null
        return ExtensionRecord(
            extensionId = extensionId,
            repoId = repoId,
            name = name,
            description = description,
            author = author,
            versionName = versionName,
            versionCode = versionCode,
            apiVersion = apiVersion,
            runtimeType = safeEnum(runtimeType, ExtensionRuntimeType.DECLARATIVE_PIPELINE),
            supportedTypes = decodeStringList(supportedTypesJson).mapNotNull { name ->
                ContentType.entries.firstOrNull { it.name == name }
            },
            supportedLanguages = decodeStringList(supportedLanguagesJson),
            requiredPermissions = parsedPermissions ?: listOf(CORRUPT_PERMISSIONS_SENTINEL),
            isEnabled = if (hasCorruptPermissions) false else isEnabled,
            autoUpdate = if (hasCorruptPermissions) false else autoUpdate,
            consecutiveFailures = consecutiveFailures,
            lastError = if (hasCorruptPermissions) {
                lastError ?: "Corrupt permissions metadata; extension disabled for safety"
            } else {
                lastError
            },
            installedAtEpochMs = installedAtEpochMs
        )
    }

    fun BookEntity.toDomain(): Book = Book(
        id = id,
        sourceId = sourceId,
        extensionId = extensionId,
        externalId = externalId,
        title = title,
        normalizedTitle = normalizedTitle,
        author = author,
        description = description,
        coverUrl = coverUrl,
        localCoverPath = localCoverPath,
        languageTag = languageTag,
        genres = decodeStringList(genresJson),
        publisher = publisher,
        publicationDate = publicationDate,
        isbn = isbn,
        availableFormats = decodeStringList(availableFormatsJson).mapNotNull { name ->
            BookFormat.entries.firstOrNull { it.name == name }
        },
        isInLibrary = isInLibrary,
        isFavorite = isFavorite,
        readingStatus = safeEnum(readingStatus, LibraryReadingStatus.PLAN_TO_READ),
        addedAtEpochMs = addedAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )

    fun Book.toEntity(): BookEntity = BookEntity(
        id = id,
        sourceId = sourceId,
        extensionId = extensionId,
        externalId = externalId,
        title = title,
        normalizedTitle = normalizedTitle,
        author = author,
        description = description,
        coverUrl = coverUrl,
        localCoverPath = localCoverPath,
        languageTag = languageTag,
        genresJson = encodeStringList(genres),
        publisher = publisher,
        publicationDate = publicationDate,
        isbn = isbn,
        availableFormatsJson = encodeStringList(availableFormats.map { it.name }),
        isInLibrary = isInLibrary,
        isFavorite = isFavorite,
        readingStatus = readingStatus.name,
        addedAtEpochMs = addedAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )

    fun SeriesEntity.toDomain(): Series = Series(
        id = id,
        contentType = safeEnum(contentType, ContentType.MANHWA),
        sourceId = sourceId,
        extensionId = extensionId,
        externalId = externalId,
        title = title,
        alternativeTitles = decodeStringList(alternativeTitlesJson),
        normalizedTitle = normalizedTitle,
        description = description,
        coverUrl = coverUrl,
        localCoverPath = localCoverPath,
        author = author,
        artist = artist,
        genres = decodeStringList(genresJson),
        status = safeEnum(status, PublicationStatus.UNKNOWN),
        languageTag = languageTag,
        defaultReadingDirection = safeEnum(defaultReadingDirection, ReadingDirection.VERTICAL_STRIP),
        isInLibrary = isInLibrary,
        isFavorite = isFavorite,
        readingStatus = safeEnum(readingStatus, LibraryReadingStatus.PLAN_TO_READ),
        addedAtEpochMs = addedAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )

    fun ReadingProgressEntity.toDomain(): ReadingProgress = ReadingProgress(
        progressId = progressId,
        contentType = safeEnum(contentType, ContentType.BOOK),
        itemId = itemId,
        chapterId = chapterId,
        locatorJson = locatorJson,
        percentComplete = percentComplete,
        isCompleted = isCompleted,
        updatedAtEpochMs = updatedAtEpochMs
    )

    fun DownloadEntity.toDomain(): DownloadItem = DownloadItem(
        downloadId = downloadId,
        contentType = safeEnum(contentType, ContentType.BOOK),
        itemId = itemId,
        itemTitle = itemTitle,
        chapterId = chapterId,
        chapterTitle = chapterTitle,
        status = safeEnum(status, DownloadStatus.FAILED),
        bytesDownloaded = bytesDownloaded,
        totalBytes = totalBytes,
        progressPercent = progressPercent,
        localRelativePath = localRelativePath,
        errorMessage = errorMessage,
        retryCount = retryCount,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )

    fun CollectionWithCount.toDomain(): UserCollection = UserCollection(
        collectionId = collectionId,
        name = name,
        itemCount = itemCount,
        sortOrder = sortOrder,
        createdAtEpochMs = createdAtEpochMs
    )

    fun SearchHistoryEntity.toDomain(): SearchHistoryItem = SearchHistoryItem(
        id = id,
        query = query,
        categoryFilter = categoryFilter?.let { name -> ContentType.entries.firstOrNull { it.name == name } },
        searchedAtEpochMs = searchedAtEpochMs
    )

    fun QuoteEntity.toDomain(): SavedQuote = SavedQuote(
        quoteId = quoteId,
        contentType = safeEnum(contentType, ContentType.BOOK),
        itemId = itemId,
        bookTitle = bookTitle,
        author = author,
        chapterIndex = chapterIndex,
        chapterTitle = chapterTitle,
        locatorJson = locatorJson,
        selectedText = selectedText,
        normalizedHash = normalizedHash,
        isRtl = isRtl,
        createdAtEpochMs = createdAtEpochMs
    )

    fun SavedQuote.toEntity(): QuoteEntity = QuoteEntity(
        quoteId = quoteId,
        contentType = contentType.name,
        itemId = itemId,
        bookTitle = bookTitle,
        author = author,
        chapterIndex = chapterIndex,
        chapterTitle = chapterTitle,
        locatorJson = locatorJson,
        selectedText = selectedText,
        normalizedHash = normalizedHash,
        isRtl = isRtl,
        createdAtEpochMs = createdAtEpochMs
    )

    fun NoteEntity.toDomain(): SavedNote = SavedNote(
        noteId = noteId,
        contentType = safeEnum(contentType, ContentType.BOOK),
        itemId = itemId,
        bookTitle = bookTitle,
        author = author,
        chapterIndex = chapterIndex,
        chapterTitle = chapterTitle,
        locatorJson = locatorJson,
        selectedText = selectedText,
        noteText = noteText,
        isRtl = isRtl,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )

    fun SavedNote.toEntity(): NoteEntity = NoteEntity(
        noteId = noteId,
        contentType = contentType.name,
        itemId = itemId,
        bookTitle = bookTitle,
        author = author,
        chapterIndex = chapterIndex,
        chapterTitle = chapterTitle,
        locatorJson = locatorJson,
        selectedText = selectedText,
        noteText = noteText,
        isRtl = isRtl,
        createdAtEpochMs = createdAtEpochMs,
        updatedAtEpochMs = updatedAtEpochMs
    )
}

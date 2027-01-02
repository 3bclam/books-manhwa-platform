package com.booksmanhwa.platform.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "repositories",
    indices = [
        Index(value = ["manifestUrl"], unique = true),
        Index(value = ["tier", "isEnabled"])
    ]
)
data class RepositoryEntity(
    @PrimaryKey val repoId: String,
    val name: String,
    val manifestUrl: String,
    val tier: String,
    val signingKeyId: String?,
    val signingPublicKeyBase64: String?,
    val isEnabled: Boolean,
    val health: String,
    val lastError: String?,
    val lastCheckedAtEpochMs: Long?,
    val addedAtEpochMs: Long
)

@Entity(
    tableName = "extensions",
    foreignKeys = [
        ForeignKey(
            entity = RepositoryEntity::class,
            parentColumns = ["repoId"],
            childColumns = ["repoId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["repoId"]),
        Index(value = ["isEnabled"])
    ]
)
data class ExtensionEntity(
    @PrimaryKey val extensionId: String,
    val repoId: String,
    val name: String,
    val description: String?,
    val author: String,
    val versionName: String,
    val versionCode: Int,
    val apiVersion: Int,
    val runtimeType: String,
    val supportedTypesJson: String,
    val supportedLanguagesJson: String,
    val requiredPermissionsJson: String,
    val sha256: String?,
    val localBundlePath: String?,
    val isEnabled: Boolean,
    val autoUpdate: Boolean,
    val consecutiveFailures: Int,
    val lastError: String?,
    val installedAtEpochMs: Long
)

@Entity(
    tableName = "books",
    foreignKeys = [
        ForeignKey(
            entity = ExtensionEntity::class,
            parentColumns = ["extensionId"],
            childColumns = ["extensionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["extensionId"]),
        Index(value = ["sourceId", "externalId"], unique = true),
        Index(value = ["isInLibrary", "updatedAtEpochMs"]),
        Index(value = ["normalizedTitle"])
    ]
)
data class BookEntity(
    @PrimaryKey val id: String,
    val sourceId: String,
    val extensionId: String?,
    val externalId: String,
    val title: String,
    val normalizedTitle: String,
    val author: String?,
    val description: String?,
    val coverUrl: String?,
    val localCoverPath: String?,
    val languageTag: String,
    val genresJson: String,
    val publisher: String?,
    val publicationDate: String?,
    val isbn: String?,
    val availableFormatsJson: String,
    val isInLibrary: Boolean,
    val isFavorite: Boolean,
    val readingStatus: String,
    val addedAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "series",
    foreignKeys = [
        ForeignKey(
            entity = ExtensionEntity::class,
            parentColumns = ["extensionId"],
            childColumns = ["extensionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["extensionId"]),
        Index(value = ["contentType", "sourceId", "externalId"], unique = true),
        Index(value = ["contentType", "isInLibrary", "updatedAtEpochMs"]),
        Index(value = ["normalizedTitle"])
    ]
)
data class SeriesEntity(
    @PrimaryKey val id: String,
    val contentType: String,
    val sourceId: String,
    val extensionId: String?,
    val externalId: String,
    val title: String,
    val alternativeTitlesJson: String,
    val normalizedTitle: String,
    val description: String?,
    val coverUrl: String?,
    val localCoverPath: String?,
    val author: String?,
    val artist: String?,
    val genresJson: String,
    val status: String,
    val languageTag: String,
    val defaultReadingDirection: String,
    val isInLibrary: Boolean,
    val isFavorite: Boolean,
    val readingStatus: String,
    val addedAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "chapters",
    indices = [
        Index(value = ["contentType", "parentItemId", "externalId"], unique = true),
        Index(value = ["parentItemId", "chapterNumber"])
    ]
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val contentType: String,
    val parentItemId: String,
    val externalId: String,
    val title: String,
    val chapterNumber: Float?,
    val volumeNumber: Int?,
    val translatorGroup: String?,
    val languageTag: String?,
    val publishedAtEpochMs: Long?,
    val pageCount: Int?,
    val sourceUrl: String?,
    val downloadPermitted: Boolean,
    val isRead: Boolean
)

@Entity(
    tableName = "reading_progress",
    indices = [
        Index(value = ["contentType", "itemId", "chapterKey"], unique = true),
        Index(value = ["updatedAtEpochMs"])
    ]
)
data class ReadingProgressEntity(
    @PrimaryKey val progressId: String,
    val contentType: String,
    val itemId: String,
    val chapterId: String?,
    val chapterKey: String,
    val locatorJson: String,
    val percentComplete: Float,
    val isCompleted: Boolean,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["contentType", "itemId", "createdAtEpochMs"])
    ]
)
data class BookmarkEntity(
    @PrimaryKey val bookmarkId: String,
    val contentType: String,
    val itemId: String,
    val chapterId: String?,
    val title: String,
    val note: String?,
    val locatorJson: String,
    val createdAtEpochMs: Long
)

@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["contentType", "itemId", "chapterKey"], unique = true),
        Index(value = ["status", "updatedAtEpochMs"])
    ]
)
data class DownloadEntity(
    @PrimaryKey val downloadId: String,
    val contentType: String,
    val itemId: String,
    val itemTitle: String,
    val chapterId: String?,
    val chapterKey: String,
    val chapterTitle: String?,
    val status: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val progressPercent: Int,
    val localRelativePath: String?,
    val errorMessage: String?,
    val retryCount: Int,
    val workManagerId: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val sourceUrl: String? = null,
    val expectedSha256: String? = null,
    val mimeType: String? = null,
    val allowedDomainsCsv: String? = null,
    val suggestedFileName: String? = null
)

@Entity(
    tableName = "collections",
    indices = [
        Index(value = ["name"], unique = true)
    ]
)
data class CollectionEntity(
    @PrimaryKey val collectionId: String,
    val name: String,
    val sortOrder: Int,
    val createdAtEpochMs: Long
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "contentType", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["collectionId"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["collectionId"]),
        Index(value = ["contentType", "itemId"])
    ]
)
data class CollectionItemCrossRef(
    val collectionId: String,
    val contentType: String,
    val itemId: String,
    val addedAtEpochMs: Long
)

@Entity(
    tableName = "search_history",
    indices = [
        Index(value = ["normalizedQuery"], unique = true),
        Index(value = ["searchedAtEpochMs"])
    ]
)
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val normalizedQuery: String,
    val categoryFilter: String?,
    val searchedAtEpochMs: Long
)

/**
 * Saved reader quote. Intentionally omits a cascading FK to `books` so quotes survive
 * if a book file is removed or re-imported. Unique index prevents accidental duplicates.
 */
@Entity(
    tableName = "quotes",
    indices = [
        Index(value = ["itemId", "normalizedHash"], unique = true),
        Index(value = ["itemId", "createdAtEpochMs"]),
        Index(value = ["createdAtEpochMs"])
    ]
)
data class QuoteEntity(
    @PrimaryKey val quoteId: String,
    val contentType: String,
    val itemId: String,
    val bookTitle: String,
    val author: String?,
    val chapterIndex: Int,
    val chapterTitle: String?,
    val locatorJson: String,
    val selectedText: String,
    val normalizedHash: String,
    val isRtl: Boolean,
    val createdAtEpochMs: Long
)

/**
 * Saved reader note tied to a text selection or PDF page anchor. Survives book deletion/replacement.
 */
@Entity(
    tableName = "reader_notes",
    indices = [
        Index(value = ["itemId", "createdAtEpochMs"]),
        Index(value = ["updatedAtEpochMs"])
    ]
)
data class NoteEntity(
    @PrimaryKey val noteId: String,
    val contentType: String,
    val itemId: String,
    val bookTitle: String,
    val author: String?,
    val chapterIndex: Int,
    val chapterTitle: String?,
    val locatorJson: String,
    val selectedText: String,
    val noteText: String,
    val isRtl: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

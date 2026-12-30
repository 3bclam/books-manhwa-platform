package com.booksmanhwa.platform.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Book(
    val id: String,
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
    val genres: List<String>,
    val publisher: String?,
    val publicationDate: String?,
    val isbn: String?,
    val availableFormats: List<BookFormat>,
    val isInLibrary: Boolean,
    val isFavorite: Boolean,
    val readingStatus: LibraryReadingStatus,
    val addedAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
data class Series(
    val id: String,
    val contentType: ContentType,
    val sourceId: String,
    val extensionId: String?,
    val externalId: String,
    val title: String,
    val alternativeTitles: List<String>,
    val normalizedTitle: String,
    val description: String?,
    val coverUrl: String?,
    val localCoverPath: String?,
    val author: String?,
    val artist: String?,
    val genres: List<String>,
    val status: PublicationStatus,
    val languageTag: String,
    val defaultReadingDirection: ReadingDirection,
    val isInLibrary: Boolean,
    val isFavorite: Boolean,
    val readingStatus: LibraryReadingStatus,
    val addedAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
data class Chapter(
    val id: String,
    val contentType: ContentType,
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

@Serializable
data class RepositoryRecord(
    val repoId: String,
    val name: String,
    val manifestUrl: String,
    val tier: RepositoryTier,
    val signingKeyId: String?,
    val signingPublicKeyBase64: String?,
    val isEnabled: Boolean,
    val health: RepositoryHealth,
    val lastError: String?,
    val lastCheckedAtEpochMs: Long?,
    val addedAtEpochMs: Long
)

@Serializable
data class ExtensionRecord(
    val extensionId: String,
    val repoId: String,
    val name: String,
    val description: String?,
    val author: String,
    val versionName: String,
    val versionCode: Int,
    val apiVersion: Int,
    val runtimeType: ExtensionRuntimeType,
    val supportedTypes: List<ContentType>,
    val supportedLanguages: List<String>,
    val requiredPermissions: List<String>,
    val isEnabled: Boolean,
    val autoUpdate: Boolean,
    val consecutiveFailures: Int,
    val lastError: String?,
    val installedAtEpochMs: Long
)

@Serializable
data class ReadingProgress(
    val progressId: String,
    val contentType: ContentType,
    val itemId: String,
    val chapterId: String?,
    val locatorJson: String,
    val percentComplete: Float,
    val isCompleted: Boolean,
    val updatedAtEpochMs: Long
)

@Serializable
data class Bookmark(
    val bookmarkId: String,
    val contentType: ContentType,
    val itemId: String,
    val chapterId: String?,
    val title: String,
    val note: String?,
    val locatorJson: String,
    val createdAtEpochMs: Long
)

@Serializable
data class DownloadItem(
    val downloadId: String,
    val contentType: ContentType,
    val itemId: String,
    val itemTitle: String,
    val chapterId: String?,
    val chapterTitle: String?,
    val status: DownloadStatus,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val progressPercent: Int,
    val localRelativePath: String?,
    val errorMessage: String?,
    val retryCount: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
data class UserCollection(
    val collectionId: String,
    val name: String,
    val itemCount: Int,
    val sortOrder: Int,
    val createdAtEpochMs: Long
)

@Serializable
data class SearchHistoryItem(
    val id: Long,
    val query: String,
    val categoryFilter: ContentType?,
    val searchedAtEpochMs: Long
)

@Serializable
data class UnifiedLibraryItem(
    val itemId: String,
    val contentType: ContentType,
    val sourceId: String,
    val title: String,
    val creator: String?,
    val coverRef: String?,
    val languageTag: String,
    val isFavorite: Boolean,
    val readingStatus: LibraryReadingStatus,
    val progressPercent: Float,
    val lastUpdatedEpochMs: Long
)

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val downloadWifiOnly: Boolean = true,
    val autoUpdateExtensions: Boolean = true,
    val defaultComicDirection: ReadingDirection = ReadingDirection.VERTICAL_STRIP,
    val epubFontSizeSp: Float = 18f,
    val epubLineHeight: Float = 1.55f
)

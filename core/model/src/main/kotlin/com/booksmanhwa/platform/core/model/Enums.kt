package com.booksmanhwa.platform.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ContentType {
    BOOK,
    MANGA,
    MANHWA
}

@Serializable
enum class BookFormat {
    ONLINE_TEXT,
    EPUB,
    PDF
}

@Serializable
enum class ReadingDirection {
    LTR,
    RTL,
    VERTICAL_STRIP
}

@Serializable
enum class PublicationStatus {
    ONGOING,
    COMPLETED,
    HIATUS,
    CANCELLED,
    UNKNOWN
}

@Serializable
enum class LibraryReadingStatus {
    PLAN_TO_READ,
    READING,
    COMPLETED,
    ON_HOLD
}

@Serializable
enum class RepositoryTier {
    OFFICIAL,
    EXTERNAL
}

@Serializable
enum class RepositoryHealth {
    UNKNOWN,
    HEALTHY,
    DEGRADED,
    UNREACHABLE,
    SIGNATURE_MISMATCH,
    INCOMPATIBLE
}

@Serializable
enum class ExtensionRuntimeType {
    QUICKJS_SANDBOX,
    DECLARATIVE_PIPELINE
}

@Serializable
enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED
}

@Serializable
enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    EN("en"),
    AR("ar")
}

@Serializable
enum class SortOrder {
    RECENT,
    TITLE_ASC,
    TITLE_DESC,
    UPDATED
}

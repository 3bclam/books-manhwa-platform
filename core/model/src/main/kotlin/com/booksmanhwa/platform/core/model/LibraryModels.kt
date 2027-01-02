package com.booksmanhwa.platform.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class BookAvailability {
    FULL_READABLE,
    PREVIEW_ONLY,
    LEGAL_LENDING,
    PURCHASE_REQUIRED,
    USER_IMPORTED
}

@Serializable
enum class LibraryCategory(
    val olSubject: String,
    val labelEn: String,
    val labelAr: String
) {
    SELF_DEVELOPMENT("self-help", "Self-development", "تطوير الذات"),
    PSYCHOLOGY("psychology", "Psychology", "علم النفس"),
    PHILOSOPHY("philosophy", "Philosophy", "الفلسفة"),
    HISTORY("history", "History", "التاريخ"),
    LITERATURE("literature", "Literature", "الأدب"),
    RELIGION("religion", "Religion", "الدين"),
    SCIENCE("science", "Science", "العلوم"),
    BUSINESS_ECONOMICS("business", "Business & Economics", "الأعمال والاقتصاد"),
    EDUCATION("education", "Education", "التعليم"),
    FICTION("fiction", "Fiction", "الخيال"),
    ARABIC_NOVELS("arabic_fiction", "Arabic Novels", "روايات عربية"),
    ENGLISH_NOVELS("classic_literature", "English Novels", "روايات إنجليزية"),
    BIOGRAPHY("biography", "Biography", "السير والتراجم"),
    POETRY("poetry", "Poetry", "الشعر")
}

@Serializable
data class PurchaseLink(
    val label: String,
    val url: String,
    val kind: String = "buy" // "buy", "preview", "lending", "library"
)

@Serializable
data class LibraryEdition(
    val editionId: String,
    val formatLabel: String,
    val bookFormat: BookFormat? = null,
    val label: String,
    val languageTag: String,
    val availability: BookAvailability,
    val publisher: String? = null,
    val publicationDate: String? = null,
    val isbn: String? = null,
    val pageCount: Int? = null,
    val fileSizeBytes: Long? = null,
    val sha256: String? = null,
    val downloadUrl: String? = null,
    val readableUrl: String? = null,
    val previewUrl: String? = null,
    val lendingUrl: String? = null,
    val purchaseUrl: String? = null,
    val sourceProvider: String,
    val license: String,
    val attribution: String? = null
)

@Serializable
data class CatalogBook(
    val bookId: String,
    val title: String,
    val alternativeTitles: List<String> = emptyList(),
    val authors: List<String> = emptyList(),
    val description: String? = null,
    val coverUrl: String? = null,
    val languageTag: String = "en",
    val availableLanguages: List<String> = emptyList(),
    val categories: List<LibraryCategory> = emptyList(),
    val genres: List<String> = emptyList(),
    val isbn: String? = null,
    val publisher: String? = null,
    val publicationDate: String? = null,
    val edition: String? = null,
    val editionCount: Int = 1,
    val primaryFormat: BookFormat? = null,
    val availability: BookAvailability,
    val license: String,
    val rightsNote: String? = null,
    val sourceProvider: String,
    val sourceUrl: String,
    val downloadUrl: String? = null,
    val previewUrl: String? = null,
    val lendingUrl: String? = null,
    val purchaseLinks: List<PurchaseLink> = emptyList(),
    val fileSizeBytes: Long? = null,
    val sha256: String? = null,
    val editions: List<LibraryEdition> = emptyList()
)

@Serializable
enum class ProviderStatusState {
    OK,
    RATE_LIMITED,
    UNREACHABLE,
    DISABLED,
    ERROR
}

@Serializable
data class ProviderQueryStatus(
    val providerId: String,
    val displayName: String,
    val state: ProviderStatusState,
    val resultCount: Int = 0,
    val message: String? = null
)

@Serializable
data class LibrarySearchPage(
    val items: List<CatalogBook>,
    val page: Int,
    val pageSize: Int,
    val totalEstimate: Int,
    val hasMore: Boolean,
    val providerStatuses: List<ProviderQueryStatus> = emptyList()
)

@Serializable
data class OpenKnowledgeCatalogManifest(
    val schemaVersion: Int = 1,
    val repositoryId: String,
    val name: String,
    val description: String,
    val updatedAt: String,
    val books: List<CatalogBook> = emptyList()
)

@Serializable
data class ReaderTextAnchor(
    val chapterIndex: Int = 0,
    val startOffset: Int = 0,
    val endOffset: Int = 0,
    val pageIndex: Int = 0,
    val snippet: String = ""
)

@Serializable
data class SavedQuote(
    val quoteId: String,
    val contentType: ContentType = ContentType.BOOK,
    val itemId: String,
    val bookTitle: String,
    val author: String? = null,
    val chapterIndex: Int = 0,
    val chapterTitle: String? = null,
    val locatorJson: String,
    val selectedText: String,
    val normalizedHash: String,
    val isRtl: Boolean = false,
    val createdAtEpochMs: Long
)

@Serializable
data class SavedNote(
    val noteId: String,
    val contentType: ContentType = ContentType.BOOK,
    val itemId: String,
    val bookTitle: String,
    val author: String? = null,
    val chapterIndex: Int = 0,
    val chapterTitle: String? = null,
    val locatorJson: String,
    val selectedText: String,
    val noteText: String,
    val isRtl: Boolean = false,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
enum class HighlightSortOrder {
    NEWEST,
    OLDEST
}

@Serializable
data class ReadingHistoryEntry(
    val progressId: String,
    val contentType: ContentType,
    val itemId: String,
    val title: String,
    val creator: String?,
    val percentComplete: Float,
    val isCompleted: Boolean,
    val locatorJson: String,
    val updatedAtEpochMs: Long
)

@Serializable
data class TranslationResult(
    val sourceText: String,
    val translatedText: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val providerLabel: String,
    val isOffline: Boolean
)

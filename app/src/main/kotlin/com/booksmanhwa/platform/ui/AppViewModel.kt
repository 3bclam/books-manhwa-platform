package com.booksmanhwa.platform.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.booksmanhwa.platform.AppContainer
import com.booksmanhwa.platform.DiscoveredExtensionItem
import com.booksmanhwa.platform.ExtensionInstallResult
import com.booksmanhwa.platform.ExtensionManager
import com.booksmanhwa.platform.StorageSnapshot
import com.booksmanhwa.platform.StorageStatsProvider
import com.booksmanhwa.platform.core.common.ArabicNormalizer
import com.booksmanhwa.platform.core.common.DispatcherProvider
import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppLanguage
import com.booksmanhwa.platform.core.model.AppResult
import com.booksmanhwa.platform.core.model.AppSettings
import com.booksmanhwa.platform.core.model.Book
import com.booksmanhwa.platform.core.model.BookAvailability
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.CatalogBook
import com.booksmanhwa.platform.core.model.ContentIdentity
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.LibraryCategory
import com.booksmanhwa.platform.core.model.LibraryEdition
import com.booksmanhwa.platform.core.model.LibraryReadingStatus
import com.booksmanhwa.platform.core.model.ReaderTextAnchor
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.ReadingHistoryEntry
import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.model.SavedNote
import com.booksmanhwa.platform.core.model.SavedQuote
import com.booksmanhwa.platform.core.model.SearchHistoryItem
import com.booksmanhwa.platform.core.model.SortOrder
import com.booksmanhwa.platform.core.model.ThemeMode
import com.booksmanhwa.platform.core.model.UnifiedLibraryItem
import com.booksmanhwa.platform.core.model.UserCollection
import com.booksmanhwa.platform.database.preferences.SettingsRepository
import com.booksmanhwa.platform.database.repository.LibraryRepository
import com.booksmanhwa.platform.database.repository.SaveQuoteResult
import com.booksmanhwa.platform.downloads.DownloadScheduler
import com.booksmanhwa.platform.extensions.api.ChapterPayload
import com.booksmanhwa.platform.extensions.api.ChapterSummary
import com.booksmanhwa.platform.extensions.api.ExtensionPlugin
import com.booksmanhwa.platform.extensions.api.ExtensionResult
import com.booksmanhwa.platform.extensions.api.SearchQuery
import com.booksmanhwa.platform.extensions.api.SearchResultItem
import com.booksmanhwa.platform.extensions.api.WorkDetails
import com.booksmanhwa.platform.extensions.runtime.BuiltInCatalog
import com.booksmanhwa.platform.reader.epub.ReaderHighlightRange
import com.booksmanhwa.platform.reader.epub.ReaderSelectionAction
import com.booksmanhwa.platform.reader.epub.ReaderTranslationController
import com.booksmanhwa.platform.repository.OfficialRepositoryConfig
import com.booksmanhwa.platform.repository.RepositorySyncResult
import com.booksmanhwa.platform.repository.RepositorySyncService
import com.booksmanhwa.platform.repository.RepositoryTrustState
import com.booksmanhwa.platform.repository.catalog.DigitalLibraryConfig
import com.booksmanhwa.platform.repository.catalog.DigitalLibraryService
import com.booksmanhwa.platform.ui.screens.CatalogBookDetailsState
import com.booksmanhwa.platform.ui.screens.DetailsUiState
import com.booksmanhwa.platform.ui.screens.OpenLibraryUiState
import kotlinx.serialization.json.Json
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class LibraryFilter {
    ALL,
    BOOKS,
    MANGA,
    MANHWA,
    FAVORITES,
    READING,
    COMPLETED,
    HISTORY,
    COLLECTIONS
}

enum class DownloadFilter {
    ACTIVE,
    QUEUED,
    COMPLETED,
    FAILED
}

data class DiscoverFilterState(
    val query: String = "",
    val category: ContentType? = null,
    val languageFilter: String? = null,
    val sortOrder: SortOrder = SortOrder.RECENT,
    val lastSubmittedQuery: String? = null
)

data class PendingTrustPrompt(
    val repoId: String,
    val manifestName: String,
    val publisherName: String,
    val signingKeyId: String,
    val publicKeyBase64: String,
    val fingerprintSha256: String,
    val extensionCount: Int
)

sealed interface ReaderLaunchSpec {
    val itemId: String
    val contentType: ContentType
    val title: String
    val author: String?

    data class Pdf(
        override val itemId: String,
        override val contentType: ContentType,
        override val title: String,
        val sourcePathOrUri: String,
        val initialPageIndex: Int = 0,
        override val author: String? = null
    ) : ReaderLaunchSpec

    data class Epub(
        override val itemId: String,
        override val contentType: ContentType,
        override val title: String,
        val sourcePathOrUri: String? = null,
        val inlinePlainText: String? = null,
        val inlineIsRtl: Boolean = false,
        val initialChapterIndex: Int = 0,
        val initialAnchorOffset: Int = 0,
        override val author: String? = null
    ) : ReaderLaunchSpec

    data class Comic(
        override val itemId: String,
        override val contentType: ContentType,
        override val title: String,
        val sourcePathOrUri: String? = null,
        val remotePageUrls: List<String> = emptyList(),
        val defaultDirection: ReadingDirection = ReadingDirection.VERTICAL_STRIP,
        val initialPageIndex: Int = 0,
        override val author: String? = null
    ) : ReaderLaunchSpec
}

data class AppUiState(
    val settings: AppSettings = AppSettings(),
    val isSettingsLoaded: Boolean = false,
    val libraryItems: List<UnifiedLibraryItem> = emptyList(),
    val collections: List<UserCollection> = emptyList(),
    val searchHistory: List<SearchHistoryItem> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
    val repositories: List<RepositoryRecord> = emptyList(),
    val extensions: List<ExtensionRecord> = emptyList(),
    val discoveredExtensions: List<DiscoveredExtensionItem> = emptyList(),
    val installingExtensionId: String? = null,
    val extensionActionError: String? = null,
    val discoverFilter: DiscoverFilterState = DiscoverFilterState(),
    val libraryFilter: LibraryFilter = LibraryFilter.ALL,
    val downloadFilter: DownloadFilter = DownloadFilter.ACTIVE,
    val storage: StorageSnapshot = StorageSnapshot(0L, 0L),
    val transientMessage: UiMessage? = null,
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val searchResults: List<SearchResultItem> = emptyList(),
    val builtInGutendexEnabled: Boolean = true,
    val detailsState: DetailsUiState = DetailsUiState(),
    val pendingTrustPrompt: PendingTrustPrompt? = null,
    val syncingRepoId: String? = null,
    val activeReader: ReaderLaunchSpec? = null,
    val discoverTabIndex: Int = 0,
    val openLibraryState: OpenLibraryUiState = OpenLibraryUiState(),
    val catalogDetailsState: CatalogBookDetailsState = CatalogBookDetailsState(),
    val quotes: List<SavedQuote> = emptyList(),
    val notes: List<SavedNote> = emptyList(),
    val readingHistory: List<ReadingHistoryEntry> = emptyList()
) {
    val continueReadingItems: List<UnifiedLibraryItem>
        get() = libraryItems.filter { it.progressPercent > 0f && it.progressPercent < 100f }

    val recentlyAddedItems: List<UnifiedLibraryItem>
        get() = libraryItems.take(12)

    val filteredSearchResults: List<SearchResultItem>
        get() {
            val base = searchResults.filter { item ->
                (discoverFilter.category == null || item.contentType == discoverFilter.category) &&
                    (discoverFilter.languageFilter == null || item.languageTag.startsWith(discoverFilter.languageFilter, ignoreCase = true))
            }
            return when (discoverFilter.sortOrder) {
                SortOrder.TITLE_ASC -> base.sortedBy { it.title.lowercase(Locale.ROOT) }
                SortOrder.TITLE_DESC -> base.sortedByDescending { it.title.lowercase(Locale.ROOT) }
                SortOrder.RECENT, SortOrder.UPDATED -> base
            }
        }

    val filteredLibraryItems: List<UnifiedLibraryItem>
        get() = when (libraryFilter) {
            LibraryFilter.ALL -> libraryItems
            LibraryFilter.BOOKS -> libraryItems.filter { it.contentType == ContentType.BOOK }
            LibraryFilter.MANGA -> libraryItems.filter { it.contentType == ContentType.MANGA }
            LibraryFilter.MANHWA -> libraryItems.filter { it.contentType == ContentType.MANHWA }
            LibraryFilter.FAVORITES -> libraryItems.filter { it.isFavorite }
            LibraryFilter.READING -> libraryItems.filter { it.readingStatus == LibraryReadingStatus.READING }
            LibraryFilter.COMPLETED -> libraryItems.filter { it.readingStatus == LibraryReadingStatus.COMPLETED }
            LibraryFilter.HISTORY -> emptyList()
            LibraryFilter.COLLECTIONS -> emptyList()
        }

    val filteredDownloads: List<DownloadItem>
        get() = when (downloadFilter) {
            DownloadFilter.ACTIVE -> downloads.filter { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PAUSED }
            DownloadFilter.QUEUED -> downloads.filter { it.status == DownloadStatus.QUEUED }
            DownloadFilter.COMPLETED -> downloads.filter { it.status == DownloadStatus.COMPLETED }
            DownloadFilter.FAILED -> downloads.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED }
        }
}

private data class LocalUiState(
    val discoverFilter: DiscoverFilterState = DiscoverFilterState(),
    val libraryFilter: LibraryFilter = LibraryFilter.ALL,
    val downloadFilter: DownloadFilter = DownloadFilter.ACTIVE,
    val storage: StorageSnapshot = StorageSnapshot(0L, 0L),
    val transientMessage: UiMessage? = null,
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val searchResults: List<SearchResultItem> = emptyList(),
    val builtInGutendexEnabled: Boolean = true,
    val detailsState: DetailsUiState = DetailsUiState(),
    val pendingTrustPrompt: PendingTrustPrompt? = null,
    val syncingRepoId: String? = null,
    val activeReader: ReaderLaunchSpec? = null,
    val discoveredExtensions: List<DiscoveredExtensionItem> = emptyList(),
    val installingExtensionId: String? = null,
    val extensionActionError: String? = null,
    val discoverTabIndex: Int = 0,
    val openLibraryState: OpenLibraryUiState = OpenLibraryUiState(),
    val catalogDetailsState: CatalogBookDetailsState = CatalogBookDetailsState()
)

class AppViewModel(
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val storageStatsProvider: StorageStatsProvider,
    private val dispatchers: DispatcherProvider,
    private val catalogPlugin: ExtensionPlugin? = null,
    private val repositorySyncService: RepositorySyncService? = null,
    private val downloadScheduler: DownloadScheduler? = null,
    private val extensionManager: ExtensionManager? = null,
    private val digitalLibraryService: DigitalLibraryService? = null,
    val translationController: ReaderTranslationController? = null
) : ViewModel() {

    private val jsonCodec = Json { ignoreUnknownKeys = true }
    private val localState = MutableStateFlow(LocalUiState())
    private val installedPlugins = ConcurrentHashMap<String, ExtensionPlugin>()
    private val pendingVerifiedManifests = ConcurrentHashMap<String, RepositorySyncResult.PendingTrustConfirmation>()

    val uiState: StateFlow<AppUiState> = combine(
        combine(
            settingsRepository.settings
                .map { it to true }
                .onStart { emit(AppSettings() to false) },
            libraryRepository.observeLibraryItems(),
            libraryRepository.observeCollections(),
            libraryRepository.observeSearchHistory(20)
        ) { settingsPair, library, collections, history ->
            Quad(settingsPair, library, collections, history)
        },
        combine(
            libraryRepository.observeDownloads(),
            libraryRepository.observeRepositories(),
            libraryRepository.observeExtensions(),
            localState
        ) { downloads, repos, extensions, local ->
            Quad(downloads, repos, extensions, local)
        },
        combine(
            libraryRepository.observeQuotes(),
            libraryRepository.observeNotes(),
            libraryRepository.observeReadingHistory()
        ) { quotes, notes, history ->
            Triple(quotes, notes, history)
        }
    ) { first, second, third ->
        val local = second.d
        AppUiState(
            settings = first.a.first,
            isSettingsLoaded = first.a.second,
            libraryItems = first.b,
            collections = first.c,
            searchHistory = first.d,
            downloads = second.a,
            repositories = second.b,
            extensions = second.c,
            discoveredExtensions = local.discoveredExtensions,
            installingExtensionId = local.installingExtensionId,
            extensionActionError = local.extensionActionError,
            discoverFilter = local.discoverFilter,
            libraryFilter = local.libraryFilter,
            downloadFilter = local.downloadFilter,
            storage = local.storage,
            transientMessage = local.transientMessage,
            isSearching = local.isSearching,
            searchError = local.searchError,
            searchResults = local.searchResults,
            builtInGutendexEnabled = local.builtInGutendexEnabled,
            detailsState = local.detailsState,
            pendingTrustPrompt = local.pendingTrustPrompt,
            syncingRepoId = local.syncingRepoId,
            activeReader = local.activeReader,
            discoverTabIndex = local.discoverTabIndex,
            openLibraryState = local.openLibraryState,
            catalogDetailsState = local.catalogDetailsState,
            quotes = third.first,
            notes = third.second,
            readingHistory = third.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState()
    )

    init {
        refreshStorageSnapshot()
        hydrateExtensionsAndCatalogs()
        if (digitalLibraryService != null) {
            searchOpenLibrary(explicitQuery = "")
        }
    }

    private fun hydrateExtensionsAndCatalogs() {
        val mgr = extensionManager ?: return
        viewModelScope.launch(dispatchers.io) {
            val installed = runCatching { libraryRepository.observeExtensions().first() }.getOrDefault(emptyList())
            installed.forEach { rec ->
                if (!installedPlugins.containsKey(rec.extensionId)) {
                    mgr.loadPluginForInstalled(rec)?.let { plugin ->
                        installedPlugins[rec.extensionId] = plugin
                    }
                }
            }
            val stateMap = mgr.getInstalledStateMap(installed)
            val discovered = mgr.loadAllDiscoveredExtensions(stateMap, repositorySyncService)
            localState.update { it.copy(discoveredExtensions = discovered) }
        }
    }

    fun refreshStorageSnapshot() {
        viewModelScope.launch(dispatchers.io) {
            val snap = storageStatsProvider.readSnapshot()
            localState.update { it.copy(storage = snap) }
        }
    }

    fun consumeTransientMessage() {
        localState.update { it.copy(transientMessage = null) }
    }

    fun clearExtensionActionError() {
        localState.update { it.copy(extensionActionError = null) }
    }

    // Open Knowledge Library
    fun onDiscoverTabSelected(index: Int) {
        localState.update { it.copy(discoverTabIndex = index.coerceIn(0, 1)) }
    }

    fun onOpenLibraryQueryChanged(query: String) {
        localState.update { it.copy(openLibraryState = it.openLibraryState.copy(query = query)) }
    }

    fun onOpenLibraryLanguageSelected(language: String?) {
        localState.update { it.copy(openLibraryState = it.openLibraryState.copy(selectedLanguage = language)) }
        searchOpenLibrary(explicitQuery = localState.value.openLibraryState.query)
    }

    fun onOpenLibraryCategorySelected(category: LibraryCategory?) {
        localState.update { it.copy(openLibraryState = it.openLibraryState.copy(selectedCategory = category)) }
        val service = digitalLibraryService ?: return
        if (category == null) {
            searchOpenLibrary(explicitQuery = localState.value.openLibraryState.query)
            return
        }
        localState.update { it.copy(openLibraryState = it.openLibraryState.copy(isLoading = true, errorMessage = null, page = 1)) }
        viewModelScope.launch(dispatchers.io) {
            runCatching { service.browseCategory(category, page = 1, pageSize = 20) }
                .fold(
                    onSuccess = { page ->
                        localState.update {
                            it.copy(
                                openLibraryState = it.openLibraryState.copy(
                                    isLoading = false,
                                    books = page.items,
                                    page = 1,
                                    hasMore = page.hasMore,
                                    providerStatuses = page.providerStatuses
                                )
                            )
                        }
                    },
                    onFailure = { e ->
                        localState.update {
                            it.copy(openLibraryState = it.openLibraryState.copy(isLoading = false, errorMessage = e.message))
                        }
                    }
                )
        }
    }

    fun searchOpenLibrary(explicitQuery: String? = null) {
        val service = digitalLibraryService ?: return
        val cur = localState.value.openLibraryState
        val q = (explicitQuery ?: cur.query).trim()
        localState.update {
            it.copy(
                openLibraryState = it.openLibraryState.copy(
                    query = q,
                    lastSubmittedQuery = q.ifEmpty { null },
                    isLoading = true,
                    errorMessage = null,
                    page = 1
                )
            )
        }
        viewModelScope.launch(dispatchers.io) {
            if (q.isNotEmpty()) libraryRepository.recordSearch(q, ContentType.BOOK)
            runCatching {
                service.searchBooks(
                    query = q,
                    category = cur.selectedCategory,
                    languageFilter = cur.selectedLanguage,
                    page = 1,
                    pageSize = 20
                )
            }.fold(
                onSuccess = { page ->
                    localState.update {
                        it.copy(
                            openLibraryState = it.openLibraryState.copy(
                                isLoading = false,
                                books = page.items,
                                page = 1,
                                hasMore = page.hasMore,
                                providerStatuses = page.providerStatuses,
                                errorMessage = if (page.items.isEmpty()) "No books found. Try another title, author, or category." else null
                            )
                        )
                    }
                },
                onFailure = { e ->
                    localState.update {
                        it.copy(
                            openLibraryState = it.openLibraryState.copy(
                                isLoading = false,
                                errorMessage = e.message ?: "Library search failed"
                            )
                        )
                    }
                }
            )
        }
    }

    fun loadMoreOpenLibrary() {
        val service = digitalLibraryService ?: return
        val cur = localState.value.openLibraryState
        if (cur.isLoadingMore || !cur.hasMore) return
        val nextPage = cur.page + 1
        localState.update { it.copy(openLibraryState = it.openLibraryState.copy(isLoadingMore = true)) }
        viewModelScope.launch(dispatchers.io) {
            val res = runCatching {
                if (cur.selectedCategory != null && cur.lastSubmittedQuery.isNullOrBlank()) {
                    service.browseCategory(cur.selectedCategory, page = nextPage, pageSize = 20)
                } else {
                    service.searchBooks(
                        query = cur.lastSubmittedQuery.orEmpty(),
                        category = cur.selectedCategory,
                        languageFilter = cur.selectedLanguage,
                        page = nextPage,
                        pageSize = 20
                    )
                }
            }
            res.fold(
                onSuccess = { page ->
                    localState.update {
                        val combined = (it.openLibraryState.books + page.items).distinctBy { b -> b.bookId }
                        it.copy(
                            openLibraryState = it.openLibraryState.copy(
                                isLoadingMore = false,
                                books = combined,
                                page = nextPage,
                                hasMore = page.hasMore,
                                providerStatuses = page.providerStatuses
                            )
                        )
                    }
                },
                onFailure = {
                    localState.update { it.copy(openLibraryState = it.openLibraryState.copy(isLoadingMore = false)) }
                }
            )
        }
    }

    fun openCatalogBookDetails(book: CatalogBook) {
        val dbId = stableItemId(ContentType.BOOK, DigitalLibraryConfig.REPOSITORY_ID, book.bookId)
        val dl = uiState.value.downloads.firstOrNull { it.itemId == dbId }
        localState.update {
            it.copy(
                catalogDetailsState = CatalogBookDetailsState(
                    isLoading = true,
                    book = book,
                    localDownload = dl
                )
            )
        }
        viewModelScope.launch(dispatchers.io) {
            val existing = libraryRepository.getBookById(dbId)
            val enriched = digitalLibraryService?.enrichBookDetails(book) ?: book
            localState.update {
                it.copy(
                    catalogDetailsState = it.catalogDetailsState.copy(
                        isLoading = false,
                        book = enriched,
                        isInLibrary = existing?.isInLibrary == true
                    )
                )
            }
        }
    }

    fun toggleCatalogBookInLibrary(book: CatalogBook) {
        viewModelScope.launch(dispatchers.io) {
            val dbId = stableItemId(ContentType.BOOK, DigitalLibraryConfig.REPOSITORY_ID, book.bookId)
            val existing = libraryRepository.getBookById(dbId)
            val now = System.currentTimeMillis()
            val newInLib = !(existing?.isInLibrary ?: false)
            libraryRepository.upsertBook(
                Book(
                    id = dbId,
                    sourceId = DigitalLibraryConfig.REPOSITORY_ID,
                    extensionId = null,
                    externalId = book.bookId,
                    title = book.title,
                    normalizedTitle = ArabicNormalizer.normalize(book.title),
                    author = book.authors.joinToString(", ").ifBlank { null },
                    description = book.description,
                    coverUrl = book.coverUrl,
                    localCoverPath = null,
                    languageTag = book.languageTag,
                    genres = book.genres,
                    publisher = book.publisher,
                    publicationDate = book.publicationDate,
                    isbn = book.isbn,
                    availableFormats = listOfNotNull(book.primaryFormat),
                    isInLibrary = newInLib,
                    isFavorite = existing?.isFavorite ?: false,
                    readingStatus = LibraryReadingStatus.PLAN_TO_READ,
                    addedAtEpochMs = existing?.addedAtEpochMs ?: now,
                    updatedAtEpochMs = now
                )
            )
            localState.update {
                it.copy(catalogDetailsState = it.catalogDetailsState.copy(isInLibrary = newInLib))
            }
        }
    }

    fun openCatalogBookOnline(book: CatalogBook, edition: LibraryEdition?, onReady: () -> Unit) {
        if (book.availability != BookAvailability.FULL_READABLE) return
        val dbId = stableItemId(ContentType.BOOK, DigitalLibraryConfig.REPOSITORY_ID, book.bookId)
        val service = digitalLibraryService ?: return
        if (book.bookId.startsWith("ws:") || edition?.sourceProvider?.contains("Wikisource", ignoreCase = true) == true) {
            localState.update { it.copy(catalogDetailsState = it.catalogDetailsState.copy(isOpeningReader = true)) }
            viewModelScope.launch(dispatchers.io) {
                val pageTitle = book.bookId.removePrefix("ws:")
                service.fetchWikisourcePlainText(pageTitle).fold(
                    onSuccess = { text ->
                        val existing = libraryRepository.getBookById(dbId)
                        val now = System.currentTimeMillis()
                        libraryRepository.upsertBook(
                            Book(
                                id = dbId,
                                sourceId = DigitalLibraryConfig.REPOSITORY_ID,
                                extensionId = null,
                                externalId = book.bookId,
                                title = book.title,
                                normalizedTitle = ArabicNormalizer.normalize(book.title),
                                author = book.authors.joinToString(", ").ifBlank { null },
                                description = book.description,
                                coverUrl = book.coverUrl,
                                localCoverPath = null,
                                languageTag = book.languageTag,
                                genres = book.genres,
                                publisher = book.publisher,
                                publicationDate = book.publicationDate,
                                isbn = book.isbn,
                                availableFormats = listOfNotNull(edition?.bookFormat ?: book.primaryFormat),
                                isInLibrary = existing?.isInLibrary ?: false,
                                isFavorite = existing?.isFavorite ?: false,
                                readingStatus = existing?.readingStatus ?: LibraryReadingStatus.READING,
                                addedAtEpochMs = existing?.addedAtEpochMs ?: now,
                                updatedAtEpochMs = now
                            )
                        )
                        localState.update {
                            it.copy(
                                catalogDetailsState = it.catalogDetailsState.copy(isOpeningReader = false),
                                activeReader = ReaderLaunchSpec.Epub(
                                    itemId = dbId,
                                    contentType = ContentType.BOOK,
                                    title = book.title,
                                    author = book.authors.joinToString(", ").ifBlank { null },
                                    inlinePlainText = text,
                                    inlineIsRtl = true
                                )
                            )
                        }
                        withContext(dispatchers.main) { onReady() }
                    },
                    onFailure = { e ->
                        localState.update {
                            it.copy(
                                catalogDetailsState = it.catalogDetailsState.copy(isOpeningReader = false),
                                transientMessage = UiMessage.Dynamic(e.message ?: "Unable to fetch online text")
                            )
                        }
                    }
                )
            }
        }
    }

    fun downloadCatalogEdition(book: CatalogBook, edition: LibraryEdition, queuedMessage: String) {
        if (book.availability != BookAvailability.FULL_READABLE) return
        val scheduler = downloadScheduler ?: return
        val url = edition.downloadUrl ?: return
        viewModelScope.launch(dispatchers.io) {
            val dbId = stableItemId(ContentType.BOOK, DigitalLibraryConfig.REPOSITORY_ID, book.bookId)
            val now = System.currentTimeMillis()
            val existing = libraryRepository.getBookById(dbId)
            libraryRepository.upsertBook(
                Book(
                    id = dbId,
                    sourceId = DigitalLibraryConfig.REPOSITORY_ID,
                    extensionId = null,
                    externalId = book.bookId,
                    title = book.title,
                    normalizedTitle = ArabicNormalizer.normalize(book.title),
                    author = book.authors.joinToString(", ").ifBlank { null },
                    description = book.description,
                    coverUrl = book.coverUrl,
                    localCoverPath = null,
                    languageTag = book.languageTag,
                    genres = book.genres,
                    publisher = book.publisher,
                    publicationDate = book.publicationDate,
                    isbn = book.isbn,
                    availableFormats = listOfNotNull(edition.bookFormat ?: book.primaryFormat),
                    isInLibrary = true,
                    isFavorite = existing?.isFavorite ?: false,
                    readingStatus = LibraryReadingStatus.PLAN_TO_READ,
                    addedAtEpochMs = existing?.addedAtEpochMs ?: now,
                    updatedAtEpochMs = now
                )
            )
            val ext = when (edition.bookFormat) {
                BookFormat.PDF -> "pdf"
                BookFormat.EPUB -> "epub"
                else -> "txt"
            }
            val fileName = "${InputValidators.sanitizeFileName(book.title)}_${InputValidators.sanitizeFileName(book.bookId)}.$ext"
            scheduler.enqueueDownload(
                contentType = ContentType.BOOK,
                itemId = dbId,
                itemTitle = book.title,
                chapterId = edition.editionId,
                chapterTitle = edition.label,
                sourceUrl = url,
                expectedSha256 = edition.sha256,
                suggestedFileName = fileName,
                mimeType = when (ext) {
                    "pdf" -> "application/pdf"
                    "epub" -> "application/epub+zip"
                    else -> "text/plain"
                },
                allowedDomains = DigitalLibraryConfig.DOWNLOAD_ALLOWED_DOMAINS,
                wifiOnly = uiState.value.settings.downloadWifiOnly
            )
            localState.update {
                it.copy(
                    catalogDetailsState = it.catalogDetailsState.copy(isInLibrary = true),
                    transientMessage = UiMessage.Dynamic(queuedMessage)
                )
            }
        }
    }

    // Quotes & Notes (My Highlights)
    fun saveReaderQuote(spec: ReaderLaunchSpec, selection: ReaderSelectionAction) {
        viewModelScope.launch(dispatchers.io) {
            val res = libraryRepository.addQuote(
                contentType = spec.contentType,
                itemId = spec.itemId,
                bookTitle = spec.title,
                author = spec.author,
                chapterIndex = selection.chapterIndex,
                chapterTitle = selection.chapterTitle,
                locatorJson = jsonCodec.encodeToString(selection.anchor),
                selectedText = selection.selectedText,
                isRtl = selection.isRtl
            )
            val msg = when (res) {
                is SaveQuoteResult.Saved -> "Quote saved to My Highlights"
                is SaveQuoteResult.Duplicate -> "Quote already saved"
            }
            localState.update { it.copy(transientMessage = UiMessage.Dynamic(msg)) }
        }
    }

    fun saveReaderNote(spec: ReaderLaunchSpec, selection: ReaderSelectionAction, noteText: String) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.addNote(
                contentType = spec.contentType,
                itemId = spec.itemId,
                bookTitle = spec.title,
                author = spec.author,
                chapterIndex = selection.chapterIndex,
                chapterTitle = selection.chapterTitle,
                locatorJson = jsonCodec.encodeToString(selection.anchor),
                selectedText = selection.selectedText,
                noteText = noteText,
                isRtl = selection.isRtl
            )
            localState.update { it.copy(transientMessage = UiMessage.Dynamic("Note saved to My Highlights")) }
        }
    }

    fun savePdfPageQuote(spec: ReaderLaunchSpec.Pdf, pageIndex: Int, text: String) {
        viewModelScope.launch(dispatchers.io) {
            val anchor = ReaderTextAnchor(chapterIndex = 0, startOffset = 0, endOffset = 0, pageIndex = pageIndex, snippet = text.take(120))
            val res = libraryRepository.addQuote(
                contentType = spec.contentType,
                itemId = spec.itemId,
                bookTitle = spec.title,
                author = spec.author,
                chapterIndex = pageIndex,
                chapterTitle = "Page ${pageIndex + 1}",
                locatorJson = jsonCodec.encodeToString(anchor),
                selectedText = text,
                isRtl = com.booksmanhwa.platform.repository.catalog.LanguageDetector.detect(text) == "ar"
            )
            val msg = if (res is SaveQuoteResult.Saved) "Quote saved (Page ${pageIndex + 1})" else "Quote already saved"
            localState.update { it.copy(transientMessage = UiMessage.Dynamic(msg)) }
        }
    }

    fun savePdfPageNote(spec: ReaderLaunchSpec.Pdf, pageIndex: Int, passage: String, noteText: String) {
        viewModelScope.launch(dispatchers.io) {
            val anchor = ReaderTextAnchor(chapterIndex = 0, startOffset = 0, endOffset = 0, pageIndex = pageIndex, snippet = passage.take(120))
            libraryRepository.addNote(
                contentType = spec.contentType,
                itemId = spec.itemId,
                bookTitle = spec.title,
                author = spec.author,
                chapterIndex = pageIndex,
                chapterTitle = "Page ${pageIndex + 1}",
                locatorJson = jsonCodec.encodeToString(anchor),
                selectedText = passage,
                noteText = noteText,
                isRtl = com.booksmanhwa.platform.repository.catalog.LanguageDetector.detect(passage.ifBlank { noteText }) == "ar"
            )
            localState.update { it.copy(transientMessage = UiMessage.Dynamic("Note saved (Page ${pageIndex + 1})")) }
        }
    }

    fun deleteQuote(quoteId: String) {
        viewModelScope.launch(dispatchers.io) { libraryRepository.deleteQuote(quoteId) }
    }

    fun updateNote(noteId: String, noteText: String) {
        viewModelScope.launch(dispatchers.io) { libraryRepository.updateNote(noteId, noteText) }
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch(dispatchers.io) { libraryRepository.deleteNote(noteId) }
    }

    fun highlightsForItem(itemId: String): List<ReaderHighlightRange> {
        val state = uiState.value
        val qs = state.quotes.filter { it.itemId == itemId }.mapNotNull { q ->
            val anchor = runCatching { jsonCodec.decodeFromString<ReaderTextAnchor>(q.locatorJson) }.getOrNull() ?: return@mapNotNull null
            if (anchor.endOffset > anchor.startOffset) ReaderHighlightRange(anchor.chapterIndex, anchor.startOffset, anchor.endOffset, isNote = false) else null
        }
        val ns = state.notes.filter { it.itemId == itemId }.mapNotNull { n ->
            val anchor = runCatching { jsonCodec.decodeFromString<ReaderTextAnchor>(n.locatorJson) }.getOrNull() ?: return@mapNotNull null
            if (anchor.endOffset > anchor.startOffset) ReaderHighlightRange(anchor.chapterIndex, anchor.startOffset, anchor.endOffset, isNote = true) else null
        }
        return qs + ns
    }

    fun openHighlightAnchor(
        itemId: String,
        locatorJson: String,
        fallbackTitle: String,
        fallbackAuthor: String?,
        onOpenReader: () -> Unit
    ) {
        val anchor = runCatching { jsonCodec.decodeFromString<ReaderTextAnchor>(locatorJson) }.getOrNull() ?: ReaderTextAnchor()
        viewModelScope.launch(dispatchers.io) {
            val dl = uiState.value.downloads.firstOrNull {
                it.itemId == itemId && it.status == DownloadStatus.COMPLETED && it.localRelativePath != null
            }
            if (dl != null) {
                val file = downloadScheduler?.resolveLocalFile(dl.localRelativePath)
                if (file != null) {
                    val spec = if (file.extension.equals("pdf", true)) {
                        ReaderLaunchSpec.Pdf(itemId, dl.contentType, fallbackTitle, file.absolutePath, initialPageIndex = anchor.pageIndex, author = fallbackAuthor)
                    } else {
                        ReaderLaunchSpec.Epub(itemId, dl.contentType, fallbackTitle, sourcePathOrUri = file.absolutePath, initialChapterIndex = anchor.chapterIndex, initialAnchorOffset = anchor.startOffset, author = fallbackAuthor)
                    }
                    localState.update { it.copy(activeReader = spec) }
                    withContext(dispatchers.main) { onOpenReader() }
                    return@launch
                }
            }
            val book = libraryRepository.getBookById(itemId)
            if (book != null && book.sourceId.startsWith("local.import.")) {
                val format = book.sourceId.removePrefix("local.import.")
                val spec = if (format == "pdf") {
                    ReaderLaunchSpec.Pdf(book.id, ContentType.BOOK, book.title, book.externalId, initialPageIndex = anchor.pageIndex, author = book.author)
                } else {
                    ReaderLaunchSpec.Epub(book.id, ContentType.BOOK, book.title, sourcePathOrUri = book.externalId, initialChapterIndex = anchor.chapterIndex, initialAnchorOffset = anchor.startOffset, author = book.author)
                }
                localState.update { it.copy(activeReader = spec) }
                withContext(dispatchers.main) { onOpenReader() }
                return@launch
            }
            if (book != null && book.externalId.startsWith("ws:") && digitalLibraryService != null) {
                val pageTitle = book.externalId.removePrefix("ws:")
                digitalLibraryService.fetchWikisourcePlainText(pageTitle).onSuccess { text ->
                    localState.update {
                        it.copy(
                            activeReader = ReaderLaunchSpec.Epub(
                                itemId = book.id,
                                contentType = ContentType.BOOK,
                                title = book.title,
                                author = book.author,
                                inlinePlainText = text,
                                inlineIsRtl = true,
                                initialChapterIndex = 0,
                                initialAnchorOffset = anchor.startOffset
                            )
                        )
                    }
                    withContext(dispatchers.main) { onOpenReader() }
                    return@launch
                }
            }
            localState.update {
                it.copy(transientMessage = UiMessage.Dynamic("Original book file is not stored locally. Download or re-import it to jump directly to this anchor."))
            }
        }
    }

    // Discover & live multi-extension search
    fun onSearchQueryChanged(query: String) {
        localState.update { it.copy(discoverFilter = it.discoverFilter.copy(query = query)) }
    }

    fun onDiscoverCategorySelected(category: ContentType?) {
        localState.update { it.copy(discoverFilter = it.discoverFilter.copy(category = category)) }
    }

    fun onDiscoverLanguageSelected(languageTag: String?) {
        localState.update { it.copy(discoverFilter = it.discoverFilter.copy(languageFilter = languageTag)) }
    }

    fun onDiscoverSortSelected(sortOrder: SortOrder) {
        localState.update { it.copy(discoverFilter = it.discoverFilter.copy(sortOrder = sortOrder)) }
    }

    fun setBuiltInGutendexEnabled(enabled: Boolean) {
        localState.update { it.copy(builtInGutendexEnabled = enabled) }
    }

    fun submitSearch(explicitQuery: String? = null) {
        var submittedQuery: String? = null
        var submittedCategory: ContentType? = null
        var submittedLang: String? = null
        var gutendexEnabled = true
        localState.update { current ->
            val effectiveQuery = (explicitQuery ?: current.discoverFilter.query).trim()
            if (effectiveQuery.isEmpty()) {
                submittedQuery = null
                current
            } else {
                submittedQuery = effectiveQuery
                submittedCategory = current.discoverFilter.category
                submittedLang = current.discoverFilter.languageFilter
                gutendexEnabled = current.builtInGutendexEnabled
                current.copy(
                    discoverFilter = current.discoverFilter.copy(
                        query = effectiveQuery,
                        lastSubmittedQuery = effectiveQuery
                    ),
                    isSearching = true,
                    searchError = null,
                    searchResults = emptyList()
                )
            }
        }
        val effectiveQuery = submittedQuery ?: return
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.recordSearch(effectiveQuery, submittedCategory)
            val installedRecords = runCatching { libraryRepository.observeExtensions().first() }.getOrDefault(emptyList())
            val enabledPlugins = buildList {
                installedRecords.filter { it.isEnabled }.forEach { rec ->
                    val plugin = installedPlugins[rec.extensionId] ?: extensionManager?.loadPluginForInstalled(rec)?.also {
                        installedPlugins[rec.extensionId] = it
                    }
                    if (plugin != null && (submittedCategory == null || submittedCategory in plugin.descriptor.supportedTypes)) {
                        add(plugin)
                    }
                }
                val hasOfficialEnglish = installedRecords.any {
                    it.isEnabled && it.extensionId == "org.booksmanhwa.ext.english_gutenberg"
                }
                if (gutendexEnabled && catalogPlugin != null && !hasOfficialEnglish &&
                    (submittedCategory == null || submittedCategory == ContentType.BOOK)
                ) {
                    add(catalogPlugin)
                }
            }

            if (enabledPlugins.isEmpty()) {
                localState.update {
                    it.copy(
                        isSearching = false,
                        searchError = "No enabled extensions match this category. Install sources in Extension Manager."
                    )
                }
                return@launch
            }

            val outcomes = coroutineScope {
                enabledPlugins.map { plugin ->
                    async {
                        val res = runCatching {
                            plugin.search(
                                SearchQuery(
                                    query = effectiveQuery,
                                    contentType = submittedCategory,
                                    languageTag = submittedLang
                                )
                            )
                        }.getOrElse { e ->
                            ExtensionResult.Failure(
                                com.booksmanhwa.platform.extensions.api.ExtensionError(
                                    com.booksmanhwa.platform.extensions.api.ExtensionErrorCode.NETWORK_ERROR,
                                    e.message ?: "Source request failed",
                                    e
                                )
                            )
                        }
                        plugin.descriptor.name to res
                    }
                }.awaitAll()
            }

            val merged = mutableListOf<SearchResultItem>()
            val errors = mutableListOf<String>()
            outcomes.forEach { (name, res) ->
                when (res) {
                    is ExtensionResult.Success -> merged.addAll(res.data.items)
                    is ExtensionResult.Failure -> errors.add("$name: ${res.error.message}")
                }
            }

            localState.update {
                it.copy(
                    isSearching = false,
                    searchResults = merged,
                    searchError = if (merged.isEmpty() && errors.isNotEmpty()) errors.joinToString("\n") else null,
                    transientMessage = if (merged.isNotEmpty() && errors.isNotEmpty()) {
                        UiMessage.Dynamic("Partial results: ${errors.first()}")
                    } else it.transientMessage
                )
            }
        }
    }

    fun deleteSearchHistoryItem(id: Long) {
        viewModelScope.launch(dispatchers.io) { libraryRepository.deleteSearchEntry(id) }
    }

    fun clearSearchHistory(confirmationMessage: String? = null) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.clearSearchHistory()
            if (confirmationMessage != null) {
                localState.update { it.copy(transientMessage = UiMessage.Dynamic(confirmationMessage)) }
            }
        }
    }

    private fun resolvePlugin(extensionId: String): ExtensionPlugin? {
        if (extensionId == BuiltInCatalog.GUTENDEX_EXTENSION_ID && catalogPlugin != null) {
            return catalogPlugin
        }
        installedPlugins[extensionId]?.let { return it }
        val rec = uiState.value.extensions.firstOrNull { it.extensionId == extensionId } ?: return catalogPlugin
        return extensionManager?.loadPluginForInstalled(rec)?.also {
            installedPlugins[extensionId] = it
        } ?: catalogPlugin
    }

    // Details
    fun loadWorkDetails(extensionId: String, externalId: String) {
        val cached = localState.value.searchResults.firstOrNull {
            it.extensionId == extensionId && it.externalId == externalId
        }
        val canOpenInstantly = cached != null &&
            cached.contentType == ContentType.BOOK &&
            (cached.downloadUrl != null || cached.readableHtmlUrl != null || cached.readableTextUrl != null)

        if (canOpenInstantly && cached != null) {
            val instantWork = cached.toInstantWorkDetails()
            val bookId = stableItemId(ContentType.BOOK, extensionId, externalId)
            val dl = uiState.value.downloads.firstOrNull { it.itemId == bookId }
            localState.update {
                it.copy(
                    detailsState = DetailsUiState(
                        isLoading = false,
                        work = instantWork,
                        localDownload = dl
                    )
                )
            }
            viewModelScope.launch(dispatchers.io) {
                val existing = libraryRepository.getBookById(bookId)
                localState.update {
                    it.copy(
                        detailsState = it.detailsState.copy(
                            isInLibrary = existing?.isInLibrary == true,
                            isFavorite = existing?.isFavorite == true
                        )
                    )
                }
            }
            return
        }

        localState.update {
            it.copy(detailsState = DetailsUiState(isLoading = true))
        }
        viewModelScope.launch(dispatchers.io) {
            val plugin = resolvePlugin(extensionId)
            if (plugin == null) {
                localState.update {
                    it.copy(detailsState = DetailsUiState(errorMessage = "Source runtime unavailable for $extensionId"))
                }
                return@launch
            }
            when (val res = plugin.getDetails(externalId)) {
                is ExtensionResult.Success -> {
                    val work = res.data
                    val itemId = stableItemId(work.contentType, extensionId, work.externalId)
                    val existing = if (work.contentType == ContentType.BOOK) libraryRepository.getBookById(itemId) else null
                    val dl = uiState.value.downloads.firstOrNull { it.itemId == itemId }
                    localState.update {
                        it.copy(
                            detailsState = DetailsUiState(
                                isLoading = false,
                                work = work,
                                isInLibrary = existing?.isInLibrary == true,
                                isFavorite = existing?.isFavorite == true,
                                localDownload = dl
                            )
                        )
                    }
                }
                is ExtensionResult.Failure -> {
                    localState.update {
                        it.copy(detailsState = DetailsUiState(errorMessage = res.error.message))
                    }
                }
            }
        }
    }

    fun toggleWorkInLibrary() {
        val work = localState.value.detailsState.work ?: return
        viewModelScope.launch(dispatchers.io) {
            val bookId = stableItemId(ContentType.BOOK, work.extensionId, work.externalId)
            val existing = libraryRepository.getBookById(bookId)
            val now = System.currentTimeMillis()
            val newInLib = !(existing?.isInLibrary ?: false)
            libraryRepository.upsertBook(work.toBookEntityModel(bookId, newInLib, existing?.isFavorite ?: false, now))
            localState.update {
                it.copy(detailsState = it.detailsState.copy(isInLibrary = newInLib))
            }
        }
    }

    fun toggleWorkFavorite() {
        val work = localState.value.detailsState.work ?: return
        viewModelScope.launch(dispatchers.io) {
            val bookId = stableItemId(ContentType.BOOK, work.extensionId, work.externalId)
            val existing = libraryRepository.getBookById(bookId)
            val now = System.currentTimeMillis()
            val newFav = !(existing?.isFavorite ?: false)
            libraryRepository.upsertBook(work.toBookEntityModel(bookId, existing?.isInLibrary ?: true, newFav, now))
            localState.update {
                it.copy(detailsState = it.detailsState.copy(isInLibrary = existing?.isInLibrary ?: true, isFavorite = newFav))
            }
        }
    }

    fun openOnlineChapter(
        work: WorkDetails,
        chapter: ChapterSummary,
        onReady: () -> Unit
    ) {
        val plugin = resolvePlugin(work.extensionId) ?: return
        localState.update { it.copy(detailsState = it.detailsState.copy(isOpeningChapter = true)) }
        viewModelScope.launch(dispatchers.io) {
            val itemId = stableItemId(work.contentType, work.extensionId, work.externalId)
            when (val res = plugin.getChapterPayload(work.externalId, chapter.externalId)) {
                is ExtensionResult.Success -> {
                    when (val payload = res.data) {
                        is ChapterPayload.TextDocument -> {
                            val isRtl = payload.languageTag.startsWith("ar", ignoreCase = true)
                            localState.update {
                                it.copy(
                                    detailsState = it.detailsState.copy(isOpeningChapter = false),
                                    activeReader = ReaderLaunchSpec.Epub(
                                        itemId = itemId,
                                        contentType = ContentType.BOOK,
                                        title = payload.title,
                                        author = work.creator,
                                        inlinePlainText = payload.plainText,
                                        inlineIsRtl = isRtl
                                    )
                                )
                            }
                            withContext(dispatchers.main) { onReady() }
                        }
                        is ChapterPayload.ImagePageList -> {
                            localState.update {
                                it.copy(
                                    detailsState = it.detailsState.copy(isOpeningChapter = false),
                                    activeReader = ReaderLaunchSpec.Comic(
                                        itemId = itemId,
                                        contentType = work.contentType,
                                        title = "${work.title} · ${chapter.title}",
                                        sourcePathOrUri = null,
                                        remotePageUrls = payload.pageUrls,
                                        defaultDirection = payload.defaultDirection
                                    )
                                )
                            }
                            withContext(dispatchers.main) { onReady() }
                        }
                        is ChapterPayload.BinaryAssetDescriptor -> {
                            localState.update {
                                it.copy(
                                    detailsState = it.detailsState.copy(isOpeningChapter = false),
                                    transientMessage = UiMessage.Dynamic("Download this edition to read offline.")
                                )
                            }
                        }
                    }
                }
                is ExtensionResult.Failure -> {
                    localState.update {
                        it.copy(
                            detailsState = it.detailsState.copy(isOpeningChapter = false),
                            transientMessage = UiMessage.Dynamic(res.error.message)
                        )
                    }
                }
            }
        }
    }

    fun downloadChapter(work: WorkDetails, chapter: ChapterSummary, queuedMessage: String) {
        val scheduler = downloadScheduler ?: return
        val url = chapter.sourceUrl ?: return
        viewModelScope.launch(dispatchers.io) {
            val bookId = stableItemId(ContentType.BOOK, work.extensionId, work.externalId)
            val now = System.currentTimeMillis()
            val existing = libraryRepository.getBookById(bookId)
            libraryRepository.upsertBook(work.toBookEntityModel(bookId, true, existing?.isFavorite ?: false, now))
            val ext = when (chapter.format) {
                BookFormat.PDF -> "pdf"
                BookFormat.EPUB -> "epub"
                else -> "txt"
            }
            val fileName = "${InputValidators.sanitizeFileName(work.title)}_${InputValidators.sanitizeFileName(work.externalId)}.$ext"
            val allowedDomains = extensionManager
                ?.getAllowedDomainsForExtension(work.extensionId, uiState.value.extensions)
                ?.takeIf { it.isNotEmpty() }
                ?: setOf("gutendex.com", "gutenberg.org", "*.gutenberg.org")
            scheduler.enqueueDownload(
                contentType = ContentType.BOOK,
                itemId = bookId,
                itemTitle = work.title,
                chapterId = chapter.externalId,
                chapterTitle = chapter.title,
                sourceUrl = url,
                suggestedFileName = fileName,
                mimeType = when (ext) {
                    "epub" -> "application/epub+zip"
                    "pdf" -> "application/pdf"
                    else -> "text/plain"
                },
                allowedDomains = allowedDomains,
                wifiOnly = uiState.value.settings.downloadWifiOnly
            )
            localState.update {
                it.copy(
                    detailsState = it.detailsState.copy(isInLibrary = true),
                    transientMessage = UiMessage.Dynamic(queuedMessage)
                )
            }
        }
    }

    // Local import & opening items/downloads
    fun importLocalDocument(
        context: Context,
        uriString: String,
        unsupportedMessage: String,
        onOpenReader: () -> Unit
    ) {
        val uri = Uri.parse(uriString)
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        viewModelScope.launch(dispatchers.io) {
            val displayName = queryDisplayName(context, uri) ?: "Imported File"
            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val mime = context.contentResolver.getType(uri)?.lowercase(Locale.ROOT).orEmpty()
            val format = when {
                ext == "pdf" || mime.contains("pdf") -> "pdf"
                ext == "epub" || mime.contains("epub") -> "epub"
                ext == "cbz" || ext == "zip" || mime.contains("cbz") || mime.contains("zip") -> "cbz"
                else -> null
            }
            if (format == null) {
                localState.update { it.copy(transientMessage = UiMessage.Dynamic(unsupportedMessage)) }
                return@launch
            }
            val now = System.currentTimeMillis()
            val bookId = ContentIdentity.computeStableItemId(ContentType.BOOK, "local.import.$format", uriString)
            val cleanTitle = displayName.substringBeforeLast('.').ifBlank { displayName }
            val bookFormat = when (format) {
                "pdf" -> BookFormat.PDF
                "epub" -> BookFormat.EPUB
                else -> BookFormat.ONLINE_TEXT
            }
            libraryRepository.upsertBook(
                Book(
                    id = bookId,
                    sourceId = "local.import.$format",
                    extensionId = null,
                    externalId = uriString,
                    title = cleanTitle,
                    normalizedTitle = ArabicNormalizer.normalize(cleanTitle),
                    author = null,
                    description = null,
                    coverUrl = null,
                    localCoverPath = null,
                    languageTag = "und",
                    genres = emptyList(),
                    publisher = null,
                    publicationDate = null,
                    isbn = null,
                    availableFormats = listOf(bookFormat),
                    isInLibrary = true,
                    isFavorite = false,
                    readingStatus = LibraryReadingStatus.READING,
                    addedAtEpochMs = now,
                    updatedAtEpochMs = now
                )
            )
            val spec = when (format) {
                "pdf" -> ReaderLaunchSpec.Pdf(bookId, ContentType.BOOK, cleanTitle, uriString)
                "epub" -> ReaderLaunchSpec.Epub(bookId, ContentType.BOOK, cleanTitle, sourcePathOrUri = uriString)
                else -> ReaderLaunchSpec.Comic(bookId, ContentType.BOOK, cleanTitle, sourcePathOrUri = uriString)
            }
            localState.update { it.copy(activeReader = spec) }
            withContext(dispatchers.main) { onOpenReader() }
        }
    }

    fun openLibraryItem(
        item: UnifiedLibraryItem,
        onOpenReader: () -> Unit,
        onOpenDetails: (extensionId: String, externalId: String) -> Unit
    ) {
        viewModelScope.launch(dispatchers.io) {
            val completedDownload = uiState.value.downloads.firstOrNull {
                it.itemId == item.itemId && it.status == DownloadStatus.COMPLETED && it.localRelativePath != null
            }
            if (completedDownload != null) {
                val opened = openOfflineDownloadInternal(completedDownload)
                if (opened) {
                    withContext(dispatchers.main) { onOpenReader() }
                    return@launch
                }
            }
            val book = libraryRepository.getBookById(item.itemId)
            if (book != null && book.sourceId.startsWith("local.import.")) {
                val format = book.sourceId.removePrefix("local.import.")
                val spec = when (format) {
                    "pdf" -> ReaderLaunchSpec.Pdf(book.id, ContentType.BOOK, book.title, book.externalId)
                    "epub" -> ReaderLaunchSpec.Epub(book.id, ContentType.BOOK, book.title, sourcePathOrUri = book.externalId)
                    else -> ReaderLaunchSpec.Comic(book.id, ContentType.BOOK, book.title, sourcePathOrUri = book.externalId)
                }
                localState.update { it.copy(activeReader = spec) }
                withContext(dispatchers.main) { onOpenReader() }
                return@launch
            }
            val extId = book?.extensionId ?: item.sourceId
            val externalId = book?.externalId ?: item.itemId
            withContext(dispatchers.main) { onOpenDetails(extId, externalId) }
        }
    }

    fun openOfflineDownload(download: DownloadItem, onReady: () -> Unit) {
        viewModelScope.launch(dispatchers.io) {
            if (openOfflineDownloadInternal(download)) {
                withContext(dispatchers.main) { onReady() }
            }
        }
    }

    private fun openOfflineDownloadInternal(download: DownloadItem): Boolean {
        val scheduler = downloadScheduler ?: return false
        val file = scheduler.resolveLocalFile(download.localRelativePath) ?: return false
        val ext = file.extension.lowercase(Locale.ROOT)
        val spec = when (ext) {
            "pdf" -> ReaderLaunchSpec.Pdf(download.itemId, download.contentType, download.itemTitle, file.absolutePath)
            "cbz", "zip" -> ReaderLaunchSpec.Comic(download.itemId, download.contentType, download.itemTitle, sourcePathOrUri = file.absolutePath)
            else -> ReaderLaunchSpec.Epub(download.itemId, download.contentType, download.itemTitle, sourcePathOrUri = file.absolutePath)
        }
        localState.update { it.copy(activeReader = spec) }
        return true
    }

    fun recordReaderProgress(spec: ReaderLaunchSpec, currentIndex: Int, totalCount: Int) {
        if (totalCount <= 0) return
        val pct = (((currentIndex + 1).toFloat() / totalCount.toFloat()) * 100f).coerceIn(0f, 100f)
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.recordReadingProgress(
                contentType = spec.contentType,
                itemId = spec.itemId,
                chapterId = null,
                locatorJson = """{"index":$currentIndex,"total":$totalCount}""",
                percentComplete = pct
            )
        }
    }

    // Library & Collections
    fun onLibraryFilterSelected(filter: LibraryFilter) {
        localState.update { it.copy(libraryFilter = filter) }
    }

    fun createCollection(name: String, onError: (AppError) -> Unit, onSuccess: () -> Unit) {
        viewModelScope.launch(dispatchers.io) {
            val res = libraryRepository.createCollection(name)
            withContext(dispatchers.main) {
                when (res) {
                    is AppResult.Success -> onSuccess()
                    is AppResult.Failure -> onError(res.error)
                }
            }
        }
    }

    fun deleteCollection(collectionId: String) {
        viewModelScope.launch(dispatchers.io) { libraryRepository.deleteCollection(collectionId) }
    }

    // Downloads
    fun onDownloadFilterSelected(filter: DownloadFilter) {
        localState.update { it.copy(downloadFilter = filter) }
    }

    fun cancelDownload(downloadId: String) {
        viewModelScope.launch(dispatchers.io) {
            val scheduler = downloadScheduler
            if (scheduler != null) scheduler.cancelDownload(downloadId)
            else libraryRepository.cancelDownload(downloadId)
            refreshStorageSnapshot()
        }
    }

    fun retryDownload(downloadId: String) {
        viewModelScope.launch(dispatchers.io) {
            val scheduler = downloadScheduler
            if (scheduler != null) scheduler.retryDownload(downloadId, uiState.value.settings.downloadWifiOnly)
            else libraryRepository.retryDownload(downloadId)
        }
    }

    fun deleteDownload(downloadId: String) {
        viewModelScope.launch(dispatchers.io) {
            downloadScheduler?.deleteDownloadAndFile(downloadId)
            refreshStorageSnapshot()
        }
    }

    // Repositories & Extensions
    fun addOfficialRepository() {
        viewModelScope.launch(dispatchers.io) {
            val existing = libraryRepository.observeRepositories().first().firstOrNull {
                it.repoId == OfficialRepositoryConfig.REPOSITORY_ID ||
                    OfficialRepositoryConfig.isOfficialManifestUrl(it.manifestUrl)
            }
            if (existing != null) {
                syncRepository(existing)
                return@launch
            }
            when (
                val res = libraryRepository.addExternalRepository(
                    name = OfficialRepositoryConfig.DISPLAY_NAME,
                    rawUrl = OfficialRepositoryConfig.MANIFEST_URL,
                    tier = RepositoryTier.OFFICIAL,
                    fixedRepoId = OfficialRepositoryConfig.REPOSITORY_ID
                )
            ) {
                is AppResult.Success -> syncRepository(res.value)
                is AppResult.Failure -> localState.update {
                    it.copy(transientMessage = UiMessage.Error(res.error))
                }
            }
        }
    }

    fun addExternalRepository(
        name: String,
        url: String,
        onError: (AppError) -> Unit,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch(dispatchers.io) {
            val isOfficial = OfficialRepositoryConfig.isOfficialManifestUrl(url)
            val res = libraryRepository.addExternalRepository(
                name = name,
                rawUrl = url,
                tier = if (isOfficial) RepositoryTier.OFFICIAL else RepositoryTier.EXTERNAL,
                fixedRepoId = if (isOfficial) OfficialRepositoryConfig.REPOSITORY_ID else null
            )
            withContext(dispatchers.main) {
                when (res) {
                    is AppResult.Success -> {
                        onSuccess()
                    }
                    is AppResult.Failure -> onError(res.error)
                }
            }
        }
    }

    fun syncRepository(repo: RepositoryRecord) {
        val syncService = repositorySyncService ?: return
        localState.update { it.copy(syncingRepoId = repo.repoId) }
        viewModelScope.launch(dispatchers.io) {
            val installedRecords = runCatching { libraryRepository.observeExtensions().first() }.getOrDefault(emptyList())
            val installedMap = extensionManager?.getInstalledStateMap(installedRecords).orEmpty()
            val effectiveTier = if (OfficialRepositoryConfig.isOfficialManifestUrl(repo.manifestUrl)) {
                RepositoryTier.OFFICIAL
            } else {
                repo.tier
            }
            val res = syncService.syncRepository(
                RepositoryTrustState(
                    manifestUrl = repo.manifestUrl,
                    tier = effectiveTier,
                    pinnedKeyId = repo.signingKeyId,
                    pinnedPublicKeyBase64 = repo.signingPublicKeyBase64
                ),
                installedExtensions = installedMap
            )
            when (res) {
                is RepositorySyncResult.PendingTrustConfirmation -> {
                    pendingVerifiedManifests[repo.repoId] = res
                    localState.update {
                        it.copy(
                            syncingRepoId = null,
                            pendingTrustPrompt = PendingTrustPrompt(
                                repoId = repo.repoId,
                                manifestName = res.manifest.name,
                                publisherName = res.manifest.publisher.name,
                                signingKeyId = res.manifest.signing.keyId,
                                publicKeyBase64 = res.manifest.signing.publicKeyBase64,
                                fingerprintSha256 = res.keyFingerprintSha256,
                                extensionCount = res.manifest.extensions.size
                            )
                        )
                    }
                }
                is RepositorySyncResult.Verified -> {
                    val health = if (res.health == RepositoryHealth.HEALTHY && !res.manifest.healthEndpoint.isNullOrBlank()) {
                        val endpointHealth = syncService.checkHealthEndpoint(res.manifest.healthEndpoint!!)
                        if (endpointHealth == RepositoryHealth.HEALTHY) RepositoryHealth.HEALTHY else endpointHealth
                    } else res.health
                    extensionManager?.saveVerifiedCatalog(
                        repoId = repo.repoId,
                        repoName = res.manifest.name,
                        repoTier = effectiveTier,
                        manifest = res.manifest,
                        keyFingerprintSha256 = res.keyFingerprintSha256
                    )
                    val discovered = extensionManager?.loadAllDiscoveredExtensions(installedMap, syncService).orEmpty()
                    libraryRepository.updateRepositoryHealth(
                        repoId = repo.repoId,
                        health = health,
                        lastError = if (health == RepositoryHealth.HEALTHY) null else "Health endpoint check returned $health",
                        signingKeyId = res.manifest.signing.keyId,
                        signingPublicKeyBase64 = res.manifest.signing.publicKeyBase64
                    )
                    localState.update {
                        it.copy(
                            syncingRepoId = null,
                            discoveredExtensions = discovered,
                            transientMessage = UiMessage.Dynamic(
                                "Verified ${res.manifest.name} (${res.manifest.extensions.size} extensions)"
                            )
                        )
                    }
                }
                is RepositorySyncResult.NotModified -> {
                    val discovered = extensionManager?.loadAllDiscoveredExtensions(installedMap, syncService).orEmpty()
                    libraryRepository.updateRepositoryHealth(repo.repoId, RepositoryHealth.HEALTHY, null)
                    localState.update { it.copy(syncingRepoId = null, discoveredExtensions = discovered) }
                }
                is RepositorySyncResult.Failed -> {
                    libraryRepository.updateRepositoryHealth(repo.repoId, res.health, res.reason)
                    localState.update {
                        it.copy(
                            syncingRepoId = null,
                            transientMessage = UiMessage.Dynamic(res.reason)
                        )
                    }
                }
            }
        }
    }

    fun confirmTrustPendingRepository() {
        val prompt = localState.value.pendingTrustPrompt ?: return
        viewModelScope.launch(dispatchers.io) {
            val pending = pendingVerifiedManifests.remove(prompt.repoId)
            if (pending != null && extensionManager != null) {
                extensionManager.saveVerifiedCatalog(
                    repoId = prompt.repoId,
                    repoName = pending.manifest.name,
                    repoTier = RepositoryTier.EXTERNAL,
                    manifest = pending.manifest,
                    keyFingerprintSha256 = pending.keyFingerprintSha256
                )
            }
            val installedRecords = runCatching { libraryRepository.observeExtensions().first() }.getOrDefault(emptyList())
            val installedMap = extensionManager?.getInstalledStateMap(installedRecords).orEmpty()
            val discovered = extensionManager?.loadAllDiscoveredExtensions(installedMap, repositorySyncService).orEmpty()
            libraryRepository.updateRepositoryHealth(
                repoId = prompt.repoId,
                health = RepositoryHealth.HEALTHY,
                lastError = null,
                signingKeyId = prompt.signingKeyId,
                signingPublicKeyBase64 = prompt.publicKeyBase64
            )
            localState.update {
                it.copy(
                    pendingTrustPrompt = null,
                    discoveredExtensions = discovered
                )
            }
        }
    }

    fun dismissTrustPendingRepository() {
        val prompt = localState.value.pendingTrustPrompt
        if (prompt != null) pendingVerifiedManifests.remove(prompt.repoId)
        localState.update { it.copy(pendingTrustPrompt = null) }
    }

    fun installExtension(item: DiscoveredExtensionItem) {
        val mgr = extensionManager ?: return
        val syncService = repositorySyncService ?: return
        localState.update {
            it.copy(
                installingExtensionId = item.entry.id,
                extensionActionError = null
            )
        }
        viewModelScope.launch(dispatchers.io) {
            when (val res = mgr.installExtension(item, syncService, libraryRepository)) {
                is ExtensionInstallResult.Installed -> {
                    installedPlugins[res.record.extensionId] = res.plugin
                    val installedRecords = runCatching { libraryRepository.observeExtensions().first() }.getOrDefault(emptyList())
                    val stateMap = mgr.getInstalledStateMap(installedRecords)
                    val discovered = mgr.loadAllDiscoveredExtensions(stateMap, syncService)
                    localState.update {
                        it.copy(
                            installingExtensionId = null,
                            extensionActionError = null,
                            discoveredExtensions = discovered,
                            transientMessage = UiMessage.Dynamic("Installed ${res.record.name} v${res.record.versionName}")
                        )
                    }
                }
                is ExtensionInstallResult.Failed -> {
                    localState.update {
                        it.copy(
                            installingExtensionId = null,
                            extensionActionError = "${item.entry.name}: ${res.reason}"
                        )
                    }
                }
            }
        }
    }

    fun uninstallExtension(extensionId: String) {
        val mgr = extensionManager ?: return
        viewModelScope.launch(dispatchers.io) {
            installedPlugins.remove(extensionId)
            mgr.uninstallExtension(extensionId, libraryRepository)
            val installedRecords = runCatching { libraryRepository.observeExtensions().first() }.getOrDefault(emptyList())
            val stateMap = mgr.getInstalledStateMap(installedRecords)
            val discovered = mgr.loadAllDiscoveredExtensions(stateMap, repositorySyncService)
            localState.update {
                it.copy(
                    discoveredExtensions = discovered,
                    transientMessage = UiMessage.Dynamic("Extension removed")
                )
            }
        }
    }

    fun setRepositoryEnabled(repoId: String, enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) { libraryRepository.setRepositoryEnabled(repoId, enabled) }
    }

    fun removeRepository(repoId: String) {
        viewModelScope.launch(dispatchers.io) {
            when (val res = libraryRepository.removeRepository(repoId)) {
                is AppResult.Success -> {
                    extensionManager?.removeCatalog(repoId)
                    val installedRecords = runCatching { libraryRepository.observeExtensions().first() }.getOrDefault(emptyList())
                    val stateMap = extensionManager?.getInstalledStateMap(installedRecords).orEmpty()
                    val discovered = extensionManager?.loadAllDiscoveredExtensions(stateMap, repositorySyncService).orEmpty()
                    localState.update { it.copy(discoveredExtensions = discovered) }
                }
                is AppResult.Failure -> {
                    localState.update { it.copy(transientMessage = UiMessage.Error(res.error)) }
                }
            }
        }
    }

    fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) { libraryRepository.setExtensionEnabled(extensionId, enabled) }
    }

    // Settings
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch(dispatchers.io) { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) { settingsRepository.setDynamicColor(enabled) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch(dispatchers.io) { settingsRepository.setLanguage(language) }
    }

    fun setDownloadWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch(dispatchers.io) { settingsRepository.setDownloadWifiOnly(wifiOnly) }
    }

    fun setAutoUpdateExtensions(enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) { settingsRepository.setAutoUpdateExtensions(enabled) }
    }

    fun setDefaultComicDirection(direction: ReadingDirection) {
        viewModelScope.launch(dispatchers.io) { settingsRepository.setDefaultComicDirection(direction) }
    }

    fun setEpubFontSizeSp(sizeSp: Float) {
        viewModelScope.launch(dispatchers.io) { settingsRepository.setEpubFontSizeSp(sizeSp) }
    }

    fun setEpubLineHeight(lineHeight: Float) {
        viewModelScope.launch(dispatchers.io) { settingsRepository.setEpubLineHeight(lineHeight) }
    }

    private fun stableItemId(contentType: ContentType, extensionId: String, externalId: String): String =
        ContentIdentity.computeStableItemId(contentType, extensionId, externalId)

    private fun SearchResultItem.toInstantWorkDetails(): WorkDetails {
        val chapters = buildList {
            if (downloadUrl != null && BookFormat.EPUB in availableFormats) {
                add(
                    ChapterSummary(
                        externalId = "epub",
                        title = "EPUB Edition",
                        chapterNumber = 1f,
                        languageTag = languageTag,
                        sourceUrl = downloadUrl,
                        format = BookFormat.EPUB,
                        downloadPermitted = true
                    )
                )
            }
            if (downloadUrl != null && BookFormat.PDF in availableFormats && BookFormat.EPUB !in availableFormats) {
                add(
                    ChapterSummary(
                        externalId = "pdf",
                        title = "PDF Edition",
                        chapterNumber = 1f,
                        languageTag = languageTag,
                        sourceUrl = downloadUrl,
                        format = BookFormat.PDF,
                        downloadPermitted = true
                    )
                )
            }
            if (readableHtmlUrl != null) {
                add(
                    ChapterSummary(
                        externalId = "html",
                        title = "Online Reading (HTML)",
                        chapterNumber = 2f,
                        languageTag = languageTag,
                        sourceUrl = readableHtmlUrl,
                        format = BookFormat.ONLINE_TEXT,
                        downloadPermitted = false
                    )
                )
            }
            if (readableTextUrl != null) {
                add(
                    ChapterSummary(
                        externalId = "text",
                        title = "Plain Text Edition",
                        chapterNumber = 3f,
                        languageTag = languageTag,
                        sourceUrl = readableTextUrl,
                        format = BookFormat.ONLINE_TEXT,
                        downloadPermitted = true
                    )
                )
            }
        }
        return WorkDetails(
            extensionId = extensionId,
            externalId = externalId,
            contentType = contentType,
            title = title,
            creator = creator,
            description = summary,
            coverUrl = coverUrl,
            languageTag = languageTag,
            genres = genres,
            availableFormats = availableFormats,
            chapters = chapters,
            sourcePageUrl = sourcePageUrl
        )
    }

    private fun WorkDetails.toBookEntityModel(
        bookId: String,
        inLibrary: Boolean,
        favorite: Boolean,
        nowMs: Long
    ): Book = Book(
        id = bookId,
        sourceId = extensionId,
        extensionId = null,
        externalId = externalId,
        title = title,
        normalizedTitle = ArabicNormalizer.normalize(title),
        author = creator,
        description = description,
        coverUrl = coverUrl,
        localCoverPath = null,
        languageTag = languageTag,
        genres = genres,
        publisher = null,
        publicationDate = null,
        isbn = null,
        availableFormats = availableFormats,
        isInLibrary = inLibrary,
        isFavorite = favorite,
        readingStatus = LibraryReadingStatus.PLAN_TO_READ,
        addedAtEpochMs = nowMs,
        updatedAtEpochMs = nowMs
    )

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        fun provideFactory(container: AppContainer): ViewModelProvider.Factory =
            provideFactory(
                libraryRepository = container.libraryRepository,
                settingsRepository = container.settingsRepository,
                storageStatsProvider = container.storageStatsProvider,
                dispatchers = container.dispatchers,
                catalogPlugin = container.gutendexRuntime,
                repositorySyncService = container.repositorySyncService,
                downloadScheduler = container.downloadScheduler,
                extensionManager = container.extensionManager,
                digitalLibraryService = container.digitalLibraryService,
                translationController = container.translationController
            )

        internal fun provideFactory(
            libraryRepository: LibraryRepository,
            settingsRepository: SettingsRepository,
            storageStatsProvider: StorageStatsProvider,
            dispatchers: DispatcherProvider,
            catalogPlugin: ExtensionPlugin? = null,
            repositorySyncService: RepositorySyncService? = null,
            downloadScheduler: DownloadScheduler? = null,
            extensionManager: ExtensionManager? = null,
            digitalLibraryService: DigitalLibraryService? = null,
            translationController: ReaderTranslationController? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (!modelClass.isAssignableFrom(AppViewModel::class.java)) {
                        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                    }
                    return AppViewModel(
                        libraryRepository = libraryRepository,
                        settingsRepository = settingsRepository,
                        storageStatsProvider = storageStatsProvider,
                        dispatchers = dispatchers,
                        catalogPlugin = catalogPlugin,
                        repositorySyncService = repositorySyncService,
                        downloadScheduler = downloadScheduler,
                        extensionManager = extensionManager,
                        digitalLibraryService = digitalLibraryService,
                        translationController = translationController
                    ) as T
                }
            }
    }
}

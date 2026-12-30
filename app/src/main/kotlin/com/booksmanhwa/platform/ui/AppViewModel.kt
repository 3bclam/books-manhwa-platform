package com.booksmanhwa.platform.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.booksmanhwa.platform.AppContainer
import com.booksmanhwa.platform.StorageSnapshot
import com.booksmanhwa.platform.StorageStatsProvider
import com.booksmanhwa.platform.core.common.DispatcherProvider
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppLanguage
import com.booksmanhwa.platform.core.model.AppResult
import com.booksmanhwa.platform.core.model.AppSettings
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.LibraryReadingStatus
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.SearchHistoryItem
import com.booksmanhwa.platform.core.model.SortOrder
import com.booksmanhwa.platform.core.model.ThemeMode
import com.booksmanhwa.platform.core.model.UnifiedLibraryItem
import com.booksmanhwa.platform.core.model.UserCollection
import com.booksmanhwa.platform.database.preferences.SettingsRepository
import com.booksmanhwa.platform.database.repository.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryFilter {
    ALL,
    BOOKS,
    MANGA,
    MANHWA,
    FAVORITES,
    READING,
    COMPLETED,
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

data class AppUiState(
    val settings: AppSettings = AppSettings(),
    val libraryItems: List<UnifiedLibraryItem> = emptyList(),
    val collections: List<UserCollection> = emptyList(),
    val searchHistory: List<SearchHistoryItem> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
    val repositories: List<RepositoryRecord> = emptyList(),
    val extensions: List<ExtensionRecord> = emptyList(),
    val discoverFilter: DiscoverFilterState = DiscoverFilterState(),
    val libraryFilter: LibraryFilter = LibraryFilter.ALL,
    val downloadFilter: DownloadFilter = DownloadFilter.ACTIVE,
    val storage: StorageSnapshot = StorageSnapshot(0L, 0L),
    val transientMessage: String? = null
) {
    val continueReadingItems: List<UnifiedLibraryItem>
        get() = libraryItems.filter { it.progressPercent > 0f && it.progressPercent < 100f }

    val recentlyAddedItems: List<UnifiedLibraryItem>
        get() = libraryItems.take(12)

    val filteredLibraryItems: List<UnifiedLibraryItem>
        get() = when (libraryFilter) {
            LibraryFilter.ALL -> libraryItems
            LibraryFilter.BOOKS -> libraryItems.filter { it.contentType == ContentType.BOOK }
            LibraryFilter.MANGA -> libraryItems.filter { it.contentType == ContentType.MANGA }
            LibraryFilter.MANHWA -> libraryItems.filter { it.contentType == ContentType.MANHWA }
            LibraryFilter.FAVORITES -> libraryItems.filter { it.isFavorite }
            LibraryFilter.READING -> libraryItems.filter { it.readingStatus == LibraryReadingStatus.READING }
            LibraryFilter.COMPLETED -> libraryItems.filter { it.readingStatus == LibraryReadingStatus.COMPLETED }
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
    val transientMessage: String? = null
)

class AppViewModel(
    private val libraryRepository: LibraryRepository,
    private val settingsRepository: SettingsRepository,
    private val storageStatsProvider: StorageStatsProvider,
    private val dispatchers: DispatcherProvider
) : ViewModel() {

    private val localState = MutableStateFlow(LocalUiState())

    val uiState: StateFlow<AppUiState> = combine(
        combine(
            settingsRepository.settings,
            libraryRepository.observeLibraryItems(),
            libraryRepository.observeCollections(),
            libraryRepository.observeSearchHistory(20)
        ) { settings, library, collections, history ->
            Quad(settings, library, collections, history)
        },
        combine(
            libraryRepository.observeDownloads(),
            libraryRepository.observeRepositories(),
            libraryRepository.observeExtensions(),
            localState
        ) { downloads, repos, extensions, local ->
            Quad(downloads, repos, extensions, local)
        }
    ) { first, second ->
        AppUiState(
            settings = first.a,
            libraryItems = first.b,
            collections = first.c,
            searchHistory = first.d,
            downloads = second.a,
            repositories = second.b,
            extensions = second.c,
            discoverFilter = second.d.discoverFilter,
            libraryFilter = second.d.libraryFilter,
            downloadFilter = second.d.downloadFilter,
            storage = second.d.storage,
            transientMessage = second.d.transientMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppUiState()
    )

    init {
        refreshStorageSnapshot()
    }

    fun refreshStorageSnapshot() {
        viewModelScope.launch(dispatchers.io) {
            val snap = storageStatsProvider.readSnapshot()
            localState.value = localState.value.copy(storage = snap)
        }
    }

    fun consumeTransientMessage() {
        localState.value = localState.value.copy(transientMessage = null)
    }

    // Discover & Search
    fun onSearchQueryChanged(query: String) {
        val current = localState.value.discoverFilter
        localState.value = localState.value.copy(discoverFilter = current.copy(query = query))
    }

    fun onDiscoverCategorySelected(category: ContentType?) {
        val current = localState.value.discoverFilter
        localState.value = localState.value.copy(discoverFilter = current.copy(category = category))
    }

    fun onDiscoverLanguageSelected(languageTag: String?) {
        val current = localState.value.discoverFilter
        localState.value = localState.value.copy(discoverFilter = current.copy(languageFilter = languageTag))
    }

    fun onDiscoverSortSelected(sortOrder: SortOrder) {
        val current = localState.value.discoverFilter
        localState.value = localState.value.copy(discoverFilter = current.copy(sortOrder = sortOrder))
    }

    fun submitSearch(explicitQuery: String? = null) {
        val currentFilter = localState.value.discoverFilter
        val effectiveQuery = (explicitQuery ?: currentFilter.query).trim()
        if (effectiveQuery.isEmpty()) return
        localState.value = localState.value.copy(
            discoverFilter = currentFilter.copy(
                query = effectiveQuery,
                lastSubmittedQuery = effectiveQuery
            )
        )
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.recordSearch(effectiveQuery, currentFilter.category)
        }
    }

    fun deleteSearchHistoryItem(id: Long) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.deleteSearchEntry(id)
        }
    }

    fun clearSearchHistory(confirmationMessage: String? = null) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.clearSearchHistory()
            if (confirmationMessage != null) {
                localState.value = localState.value.copy(transientMessage = confirmationMessage)
            }
        }
    }

    // Library & Collections
    fun onLibraryFilterSelected(filter: LibraryFilter) {
        localState.value = localState.value.copy(libraryFilter = filter)
    }

    fun createCollection(name: String, onError: (String) -> Unit, onSuccess: () -> Unit) {
        viewModelScope.launch(dispatchers.io) {
            when (val res = libraryRepository.createCollection(name)) {
                is AppResult.Success -> onSuccess()
                is AppResult.Failure -> onError(res.error.readableMessage())
            }
        }
    }

    fun deleteCollection(collectionId: String) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.deleteCollection(collectionId)
        }
    }

    // Downloads
    fun onDownloadFilterSelected(filter: DownloadFilter) {
        localState.value = localState.value.copy(downloadFilter = filter)
    }

    fun cancelDownload(downloadId: String) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.cancelDownload(downloadId)
        }
    }

    fun retryDownload(downloadId: String) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.retryDownload(downloadId)
        }
    }

    // Repositories & Extensions
    fun addExternalRepository(
        name: String,
        url: String,
        onError: (String) -> Unit,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch(dispatchers.io) {
            when (val res = libraryRepository.addExternalRepository(name, url)) {
                is AppResult.Success -> onSuccess()
                is AppResult.Failure -> onError(res.error.readableMessage())
            }
        }
    }

    fun setRepositoryEnabled(repoId: String, enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.setRepositoryEnabled(repoId, enabled)
        }
    }

    fun removeRepository(repoId: String) {
        viewModelScope.launch(dispatchers.io) {
            when (val res = libraryRepository.removeRepository(repoId)) {
                is AppResult.Success -> Unit
                is AppResult.Failure -> {
                    localState.value = localState.value.copy(transientMessage = res.error.readableMessage())
                }
            }
        }
    }

    fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
        viewModelScope.launch(dispatchers.io) {
            libraryRepository.setExtensionEnabled(extensionId, enabled)
        }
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

    private fun AppError.readableMessage(): String = when (this) {
        is AppError.Validation -> reason
        is AppError.Conflict -> reason
        is AppError.Security -> reason
        is AppError.Storage -> reason
        is AppError.NotFound -> "Not found: $entity"
        is AppError.Network -> message
        is AppError.Unknown -> message
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        fun provideFactory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AppViewModel(
                        libraryRepository = container.libraryRepository,
                        settingsRepository = container.settingsRepository,
                        storageStatsProvider = container.storageStatsProvider,
                        dispatchers = container.dispatchers
                    ) as T
                }
            }
    }
}

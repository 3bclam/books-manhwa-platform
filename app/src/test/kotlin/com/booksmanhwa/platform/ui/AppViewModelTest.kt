package com.booksmanhwa.platform.ui

import androidx.lifecycle.ViewModel
import com.booksmanhwa.platform.StorageSnapshot
import com.booksmanhwa.platform.StorageStatsProvider
import com.booksmanhwa.platform.core.common.ArabicNormalizer
import com.booksmanhwa.platform.core.common.DispatcherProvider
import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.common.UrlValidationResult
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppErrorCode
import com.booksmanhwa.platform.core.model.AppLanguage
import com.booksmanhwa.platform.core.model.AppResult
import com.booksmanhwa.platform.core.model.AppSettings
import com.booksmanhwa.platform.core.model.Book
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.ContentIdentity
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.ExtensionRuntimeType
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.ReadingHistoryEntry
import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.model.SavedNote
import com.booksmanhwa.platform.core.model.SavedQuote
import com.booksmanhwa.platform.core.model.SearchHistoryItem
import com.booksmanhwa.platform.core.model.Series
import com.booksmanhwa.platform.core.model.ThemeMode
import com.booksmanhwa.platform.core.model.UnifiedLibraryItem
import com.booksmanhwa.platform.core.model.UserCollection
import com.booksmanhwa.platform.database.preferences.SettingsRepository
import com.booksmanhwa.platform.database.repository.LibraryRepository
import com.booksmanhwa.platform.database.repository.SaveQuoteResult
import com.booksmanhwa.platform.reader.epub.ReaderSelectionAction
import com.booksmanhwa.platform.core.model.ReaderTextAnchor
import com.booksmanhwa.platform.extensions.api.ChapterPayload
import com.booksmanhwa.platform.extensions.api.ExtensionDescriptor
import com.booksmanhwa.platform.extensions.api.ExtensionPermissions
import com.booksmanhwa.platform.extensions.api.ExtensionPlugin
import com.booksmanhwa.platform.extensions.api.ExtensionResult
import com.booksmanhwa.platform.extensions.api.SearchPage
import com.booksmanhwa.platform.extensions.api.SearchQuery
import com.booksmanhwa.platform.extensions.api.SearchResultItem
import com.booksmanhwa.platform.extensions.api.WorkDetails
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {

    private lateinit var mainThread: Thread
    private lateinit var mainTestDispatcher: TestDispatcher
    private lateinit var ioExecutor: ExecutorService
    private lateinit var ioDispatcher: CoroutineDispatcher
    private lateinit var libraryRepo: FakeLibraryRepository
    private lateinit var settingsRepo: FakeSettingsRepository
    private lateinit var viewModel: AppViewModel

    @Before
    fun setUp() {
        mainThread = Thread.currentThread()
        mainTestDispatcher = StandardTestDispatcher()
        ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "app-vm-test-io").apply { isDaemon = true }
        }
        ioDispatcher = ioExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(mainTestDispatcher)

        libraryRepo = FakeLibraryRepository()
        settingsRepo = FakeSettingsRepository()
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = mainTestDispatcher
            override val io: CoroutineDispatcher = ioDispatcher
            override val default: CoroutineDispatcher = ioDispatcher
        }
        val storage = object : StorageStatsProvider {
            override fun readSnapshot(): StorageSnapshot = StorageSnapshot(1024L, 4096L)
        }
        viewModel = AppViewModel(libraryRepo, settingsRepo, storage, dispatchers, catalogPlugin = FakeCatalogPlugin())
    }

    @After
    fun tearDown() {
        ioExecutor.shutdownNow()
        Dispatchers.resetMain()
    }

    private fun drainAll() {
        repeat(5) {
            ioExecutor.submit {}.get()
            mainTestDispatcher.scheduler.advanceUntilIdle()
        }
    }

    private fun TestScope.startCollecting() = backgroundScope.launch {
        viewModel.uiState.collect {}
    }

    @Test
    fun settingsLoadedFlagTransitionsOnlyAfterFirstEmission() = runTest(mainTestDispatcher) {
        val deferredSettingsRepo = DeferredSettingsRepository()
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = mainTestDispatcher
            override val io: CoroutineDispatcher = ioDispatcher
            override val default: CoroutineDispatcher = ioDispatcher
        }
        val storage = object : StorageStatsProvider {
            override fun readSnapshot(): StorageSnapshot = StorageSnapshot(0L, 0L)
        }
        val vm = AppViewModel(libraryRepo, deferredSettingsRepo, storage, dispatchers)
        val collectJob = backgroundScope.launch { vm.uiState.collect {} }

        drainAll()
        assertFalse(vm.uiState.value.isSettingsLoaded)

        deferredSettingsRepo.emit(AppSettings(language = AppLanguage.AR))
        drainAll()
        assertTrue(vm.uiState.value.isSettingsLoaded)
        assertEquals(AppLanguage.AR, vm.uiState.value.settings.language)
        collectJob.cancel()
    }

    @Test
    fun submitSearchPersistsNormalizedHistoryFetchesResultsAndHandlesDisable() = runTest(mainTestDispatcher) {
        startCollecting()
        drainAll()

        viewModel.submitSearch("   ")
        drainAll()
        assertTrue(viewModel.uiState.value.searchHistory.isEmpty())

        viewModel.onDiscoverCategorySelected(ContentType.BOOK)
        viewModel.submitSearch("  اَلْكُتُبُ  ")
        drainAll()
        assertEquals("اَلْكُتُبُ", viewModel.uiState.value.discoverFilter.lastSubmittedQuery)
        assertEquals(1, viewModel.uiState.value.searchHistory.size)
        assertEquals(1, viewModel.uiState.value.searchResults.size)
        assertFalse(viewModel.uiState.value.isSearching)

        viewModel.setBuiltInGutendexEnabled(false)
        viewModel.submitSearch("الكتب")
        drainAll()
        assertEquals(1, viewModel.uiState.value.searchHistory.size)
        assertNotNull(viewModel.uiState.value.searchError)

        viewModel.clearSearchHistory("Cleared!")
        drainAll()
        assertTrue(viewModel.uiState.value.searchHistory.isEmpty())
        assertEquals(UiMessage.Dynamic("Cleared!"), viewModel.uiState.value.transientMessage)

        viewModel.consumeTransientMessage()
        drainAll()
        assertNull(viewModel.uiState.value.transientMessage)
    }

    @Test
    fun createCollectionInvokesCallbacksOnMainAndValidatesErrors() = runTest(mainTestDispatcher) {
        startCollecting()
        drainAll()

        var error: AppError? = null
        var errorThread: Thread? = null
        var succeeded = false
        var successThread: Thread? = null

        viewModel.createCollection(
            "A",
            onError = {
                errorThread = Thread.currentThread()
                error = it
            },
            onSuccess = { succeeded = true }
        )
        drainAll()
        assertSame(mainThread, errorThread)
        assertNotEquals("app-vm-test-io", errorThread?.name?.substringBefore(" @"))
        assertEquals(AppErrorCode.COLLECTION_NAME_TOO_SHORT, error?.code)
        assertFalse(succeeded)

        error = null
        viewModel.createCollection(
            "Reading List",
            onError = { error = it },
            onSuccess = {
                successThread = Thread.currentThread()
                succeeded = true
            }
        )
        drainAll()
        assertNull(error)
        assertTrue(succeeded)
        assertSame(mainThread, successThread)
        assertEquals(1, viewModel.uiState.value.collections.size)

        var duplicateError: AppError? = null
        var duplicateThread: Thread? = null
        viewModel.createCollection(
            "Reading List",
            onError = {
                duplicateThread = Thread.currentThread()
                duplicateError = it
            },
            onSuccess = {}
        )
        drainAll()
        assertSame(mainThread, duplicateThread)
        assertEquals(AppErrorCode.COLLECTION_DUPLICATE, duplicateError?.code)

        val colId = viewModel.uiState.value.collections.first().collectionId
        viewModel.deleteCollection(colId)
        drainAll()
        assertTrue(viewModel.uiState.value.collections.isEmpty())
    }

    @Test
    fun repositoryLifecycleDispatchesCallbacksOnMainAndBlocksRemovalWithExtensions() = runTest(mainTestDispatcher) {
        startCollecting()
        drainAll()

        var httpError: AppError? = null
        var httpErrorThread: Thread? = null
        viewModel.addExternalRepository(
            "Bad",
            "http://example.org/repo.json",
            onError = {
                httpErrorThread = Thread.currentThread()
                httpError = it
            },
            onSuccess = {}
        )
        drainAll()
        assertSame(mainThread, httpErrorThread)
        assertNotEquals("app-vm-test-io", httpErrorThread?.name?.substringBefore(" @"))
        assertNotNull(httpError)
        assertTrue(viewModel.uiState.value.repositories.isEmpty())

        var success = false
        var successThread: Thread? = null
        viewModel.addExternalRepository(
            "Community",
            "https://repo.example.org/index.json",
            onError = {},
            onSuccess = {
                successThread = Thread.currentThread()
                success = true
            }
        )
        drainAll()
        assertTrue(success)
        assertSame(mainThread, successThread)
        val repo = viewModel.uiState.value.repositories.first()

        viewModel.setRepositoryEnabled(repo.repoId, false)
        drainAll()
        assertEquals(false, viewModel.uiState.value.repositories.first().isEnabled)

        libraryRepo.extensionsFlow.value = listOf(
            ExtensionRecord(
                extensionId = "org.test.ext",
                repoId = repo.repoId,
                name = "Test",
                description = null,
                author = "A",
                versionName = "1.0.0",
                versionCode = 1,
                apiVersion = 1,
                runtimeType = ExtensionRuntimeType.DECLARATIVE_PIPELINE,
                supportedTypes = listOf(ContentType.BOOK),
                supportedLanguages = listOf("en"),
                requiredPermissions = emptyList(),
                isEnabled = true,
                autoUpdate = false,
                consecutiveFailures = 0,
                lastError = null,
                installedAtEpochMs = 1L
            )
        )
        drainAll()
        viewModel.removeRepository(repo.repoId)
        drainAll()
        assertEquals(1, viewModel.uiState.value.repositories.size)
        val msg = viewModel.uiState.value.transientMessage as? UiMessage.Error
        assertEquals(AppErrorCode.REPO_HAS_EXTENSIONS, msg?.error?.code)

        libraryRepo.extensionsFlow.value = emptyList()
        viewModel.consumeTransientMessage()
        viewModel.removeRepository(repo.repoId)
        drainAll()
        assertTrue(viewModel.uiState.value.repositories.isEmpty())

        // Entering the official manifest URL manually must promote to OFFICIAL tier & fixed ID.
        var officialAdded = false
        viewModel.addExternalRepository(
            "Books & Manhwa Official",
            com.booksmanhwa.platform.repository.OfficialRepositoryConfig.MANIFEST_URL,
            onError = {},
            onSuccess = { officialAdded = true }
        )
        drainAll()
        assertTrue(officialAdded)
        val official = viewModel.uiState.value.repositories.first()
        assertEquals(RepositoryTier.OFFICIAL, official.tier)
        assertEquals(com.booksmanhwa.platform.repository.OfficialRepositoryConfig.REPOSITORY_ID, official.repoId)
    }

    @Test
    fun downloadActionsAndSettingsUpdatesPropagateReactively() = runTest(mainTestDispatcher) {
        libraryRepo.downloadsFlow.value = listOf(
            DownloadItem(
                downloadId = "dl1",
                contentType = ContentType.BOOK,
                itemId = "b1",
                itemTitle = "Book 1",
                chapterId = null,
                chapterTitle = null,
                status = DownloadStatus.DOWNLOADING,
                bytesDownloaded = 100,
                totalBytes = 200,
                progressPercent = 50,
                localRelativePath = null,
                errorMessage = null,
                retryCount = 0,
                createdAtEpochMs = 1L,
                updatedAtEpochMs = 1L
            )
        )
        startCollecting()
        drainAll()

        viewModel.cancelDownload("dl1")
        drainAll()
        assertEquals(DownloadStatus.CANCELLED, viewModel.uiState.value.downloads.first().status)

        viewModel.retryDownload("dl1")
        drainAll()
        val retried = viewModel.uiState.value.downloads.first()
        assertEquals(DownloadStatus.QUEUED, retried.status)
        assertEquals(0L, retried.bytesDownloaded)
        assertEquals(0, retried.progressPercent)
        assertEquals(1, retried.retryCount)

        viewModel.setThemeMode(ThemeMode.AMOLED)
        viewModel.setLanguage(AppLanguage.AR)
        viewModel.setDownloadWifiOnly(false)
        viewModel.setDefaultComicDirection(ReadingDirection.RTL)
        viewModel.setEpubFontSizeSp(40f)
        viewModel.setEpubLineHeight(0.5f)
        drainAll()

        val settings = viewModel.uiState.value.settings
        assertEquals(ThemeMode.AMOLED, settings.themeMode)
        assertEquals(AppLanguage.AR, settings.language)
        assertEquals(false, settings.downloadWifiOnly)
        assertEquals(ReadingDirection.RTL, settings.defaultComicDirection)
        assertEquals(32f, settings.epubFontSizeSp, 0.001f)
        assertEquals(1.2f, settings.epubLineHeight, 0.001f)
        assertEquals(StorageSnapshot(1024L, 4096L), viewModel.uiState.value.storage)
    }

    @Test
    fun quotesAndNotesPersistDeduplicateEditAndDeleteThroughViewModel() = runTest(mainTestDispatcher) {
        startCollecting()
        drainAll()

        val spec = ReaderLaunchSpec.Epub("book_1", ContentType.BOOK, "Meditations", inlinePlainText = "Waste no more time arguing.", author = "Marcus Aurelius")
        val sel = ReaderSelectionAction(
            selectedText = "Waste no more time arguing.",
            chapterIndex = 0,
            chapterTitle = "Book X",
            anchor = ReaderTextAnchor(0, 0, 26, 0, "Waste no more time arguing."),
            isRtl = false
        )
        viewModel.saveReaderQuote(spec, sel)
        drainAll()
        assertEquals(1, viewModel.uiState.value.quotes.size)

        // Duplicate quote is rejected cleanly
        viewModel.saveReaderQuote(spec, sel)
        drainAll()
        assertEquals(1, viewModel.uiState.value.quotes.size)

        viewModel.saveReaderNote(spec, sel, "Apply daily.")
        drainAll()
        val note = viewModel.uiState.value.notes.single()
        assertEquals("Apply daily.", note.noteText)

        viewModel.updateNote(note.noteId, "Apply every morning.")
        drainAll()
        assertEquals("Apply every morning.", viewModel.uiState.value.notes.single().noteText)

        val highlights = viewModel.highlightsForItem("book_1")
        assertEquals(2, highlights.size)

        viewModel.deleteQuote(viewModel.uiState.value.quotes.single().quoteId)
        viewModel.deleteNote(note.noteId)
        drainAll()
        assertTrue(viewModel.uiState.value.quotes.isEmpty())
        assertTrue(viewModel.uiState.value.notes.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun viewModelFactoryRejectsUnknownViewModelClass() {
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = mainTestDispatcher
            override val io: CoroutineDispatcher = ioDispatcher
            override val default: CoroutineDispatcher = ioDispatcher
        }
        val storage = object : StorageStatsProvider {
            override fun readSnapshot(): StorageSnapshot = StorageSnapshot(0L, 0L)
        }
        val factory = AppViewModel.provideFactory(libraryRepo, settingsRepo, storage, dispatchers)
        factory.create(UnrelatedViewModel::class.java)
    }

    private class UnrelatedViewModel : ViewModel()

    private class FakeCatalogPlugin : ExtensionPlugin {
        override val descriptor = ExtensionDescriptor(
            id = "org.test.catalog",
            name = "Fake Test Catalog",
            author = "Tester",
            versionName = "1.0.0",
            versionCode = 1,
            supportedTypes = setOf(ContentType.BOOK),
            supportedLanguages = setOf("en"),
            permissions = ExtensionPermissions(emptySet(), emptySet())
        )

        override suspend fun search(query: SearchQuery): ExtensionResult<SearchPage> =
            ExtensionResult.Success(
                SearchPage(
                    items = listOf(
                        SearchResultItem(
                            extensionId = descriptor.id,
                            externalId = "42",
                            contentType = ContentType.BOOK,
                            title = "Result for ${query.query}",
                            availableFormats = listOf(BookFormat.EPUB)
                        )
                    )
                )
            )

        override suspend fun getDetails(externalId: String): ExtensionResult<WorkDetails> =
            ExtensionResult.Success(
                WorkDetails(descriptor.id, externalId, ContentType.BOOK, "Work $externalId")
            )

        override suspend fun getChapterPayload(externalId: String, chapterId: String): ExtensionResult<ChapterPayload> =
            ExtensionResult.Success(ChapterPayload.TextDocument("Ch", "<p>Hi</p>", "Hi"))
    }

    private class DeferredSettingsRepository : SettingsRepository {
        private val flow = MutableSharedFlow<AppSettings>(replay = 0)
        suspend fun emit(value: AppSettings) = flow.emit(value)
        override val settings: Flow<AppSettings> = flow
        override suspend fun setThemeMode(mode: ThemeMode) {}
        override suspend fun setDynamicColor(enabled: Boolean) {}
        override suspend fun setLanguage(language: AppLanguage) {}
        override suspend fun setDownloadWifiOnly(wifiOnly: Boolean) {}
        override suspend fun setAutoUpdateExtensions(enabled: Boolean) {}
        override suspend fun setDefaultComicDirection(direction: ReadingDirection) {}
        override suspend fun setEpubFontSizeSp(sizeSp: Float) {}
        override suspend fun setEpubLineHeight(lineHeight: Float) {}
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val state = MutableStateFlow(AppSettings())
        override val settings: Flow<AppSettings> = state
        override suspend fun setThemeMode(mode: ThemeMode) { state.value = state.value.copy(themeMode = mode) }
        override suspend fun setDynamicColor(enabled: Boolean) { state.value = state.value.copy(dynamicColor = enabled) }
        override suspend fun setLanguage(language: AppLanguage) { state.value = state.value.copy(language = language) }
        override suspend fun setDownloadWifiOnly(wifiOnly: Boolean) { state.value = state.value.copy(downloadWifiOnly = wifiOnly) }
        override suspend fun setAutoUpdateExtensions(enabled: Boolean) { state.value = state.value.copy(autoUpdateExtensions = enabled) }
        override suspend fun setDefaultComicDirection(direction: ReadingDirection) { state.value = state.value.copy(defaultComicDirection = direction) }
        override suspend fun setEpubFontSizeSp(sizeSp: Float) { state.value = state.value.copy(epubFontSizeSp = sizeSp.coerceIn(12f, 32f)) }
        override suspend fun setEpubLineHeight(lineHeight: Float) { state.value = state.value.copy(epubLineHeight = lineHeight.coerceIn(1.2f, 2.2f)) }
    }

    private class FakeLibraryRepository : LibraryRepository {
        val libraryFlow = MutableStateFlow<List<UnifiedLibraryItem>>(emptyList())
        val collectionsFlow = MutableStateFlow<List<UserCollection>>(emptyList())
        val historyFlow = MutableStateFlow<List<SearchHistoryItem>>(emptyList())
        val downloadsFlow = MutableStateFlow<List<DownloadItem>>(emptyList())
        val reposFlow = MutableStateFlow<List<RepositoryRecord>>(emptyList())
        val extensionsFlow = MutableStateFlow<List<ExtensionRecord>>(emptyList())
        val quotesFlow = MutableStateFlow<List<SavedQuote>>(emptyList())
        val notesFlow = MutableStateFlow<List<SavedNote>>(emptyList())
        val readingHistoryFlow = MutableStateFlow<List<ReadingHistoryEntry>>(emptyList())
        val books = HashMap<String, Book>()
        private var nextHistoryId = 1L

        override fun observeLibraryItems(): Flow<List<UnifiedLibraryItem>> = libraryFlow
        override fun observeReadingHistory(): Flow<List<ReadingHistoryEntry>> = readingHistoryFlow
        override fun observeCollections(): Flow<List<UserCollection>> = collectionsFlow

        override suspend fun createCollection(name: String): AppResult<Unit> {
            val trimmed = name.trim()
            if (trimmed.length < 2) {
                return AppResult.Failure(AppError.Validation("Too short", AppErrorCode.COLLECTION_NAME_TOO_SHORT))
            }
            if (collectionsFlow.value.any { it.name == trimmed }) {
                return AppResult.Failure(AppError.Conflict("Duplicate", AppErrorCode.COLLECTION_DUPLICATE))
            }
            collectionsFlow.value = collectionsFlow.value + UserCollection("col_${collectionsFlow.value.size + 1}", trimmed, 0, 0, 1L)
            return AppResult.Success(Unit)
        }

        override suspend fun deleteCollection(collectionId: String) {
            collectionsFlow.value = collectionsFlow.value.filterNot { it.collectionId == collectionId }
        }

        override suspend fun getBookById(bookId: String): Book? = books[bookId]
        override suspend fun upsertBook(book: Book) { books[book.id] = book }
        override suspend fun setBookFavorite(bookId: String, favorite: Boolean) {
            books[bookId]?.let { books[bookId] = it.copy(isFavorite = favorite) }
        }
        override suspend fun getSeriesById(seriesId: String): Series? = null
        override suspend fun recordReadingProgress(
            contentType: ContentType, itemId: String, chapterId: String?, locatorJson: String, percentComplete: Float
        ) {}
        override suspend fun getLatestProgressPercent(contentType: ContentType, itemId: String): Float = 0f

        override fun observeQuotes(): Flow<List<SavedQuote>> = quotesFlow
        override fun observeQuotesForItem(itemId: String): Flow<List<SavedQuote>> = MutableStateFlow(quotesFlow.value.filter { it.itemId == itemId })
        override suspend fun addQuote(
            contentType: ContentType, itemId: String, bookTitle: String, author: String?,
            chapterIndex: Int, chapterTitle: String?, locatorJson: String, selectedText: String, isRtl: Boolean
        ): SaveQuoteResult {
            val hash = "${itemId}|${chapterIndex}|${ArabicNormalizer.normalize(selectedText).lowercase()}"
            val existing = quotesFlow.value.firstOrNull { it.normalizedHash == hash }
            if (existing != null) return SaveQuoteResult.Duplicate(existing)
            val q = SavedQuote("qt_${quotesFlow.value.size + 1}", contentType, itemId, bookTitle, author, chapterIndex, chapterTitle, locatorJson, selectedText.trim(), hash, isRtl, 100L)
            quotesFlow.value = listOf(q) + quotesFlow.value
            return SaveQuoteResult.Saved(q)
        }
        override suspend fun deleteQuote(quoteId: String) {
            quotesFlow.value = quotesFlow.value.filterNot { it.quoteId == quoteId }
        }

        override fun observeNotes(): Flow<List<SavedNote>> = notesFlow
        override fun observeNotesForItem(itemId: String): Flow<List<SavedNote>> = MutableStateFlow(notesFlow.value.filter { it.itemId == itemId })
        override suspend fun addNote(
            contentType: ContentType, itemId: String, bookTitle: String, author: String?,
            chapterIndex: Int, chapterTitle: String?, locatorJson: String, selectedText: String, noteText: String, isRtl: Boolean
        ): SavedNote {
            val n = SavedNote("nt_${notesFlow.value.size + 1}", contentType, itemId, bookTitle, author, chapterIndex, chapterTitle, locatorJson, selectedText.trim(), noteText.trim(), isRtl, 100L, 100L)
            notesFlow.value = listOf(n) + notesFlow.value
            return n
        }
        override suspend fun updateNote(noteId: String, noteText: String) {
            notesFlow.value = notesFlow.value.map { if (it.noteId == noteId) it.copy(noteText = noteText.trim(), updatedAtEpochMs = 200L) else it }
        }
        override suspend fun deleteNote(noteId: String) {
            notesFlow.value = notesFlow.value.filterNot { it.noteId == noteId }
        }

        override fun observeSearchHistory(limit: Int): Flow<List<SearchHistoryItem>> = historyFlow

        override suspend fun recordSearch(query: String, category: ContentType?) {
            val trimmed = query.trim()
            val normalized = ArabicNormalizer.normalize(trimmed)
            if (normalized.isEmpty()) return
            val existing = historyFlow.value.find { ArabicNormalizer.normalize(it.query) == normalized }
            val updated = SearchHistoryItem(existing?.id ?: nextHistoryId++, trimmed, category, 100L)
            historyFlow.value = listOf(updated) + historyFlow.value.filterNot { it.id == updated.id }
        }

        override suspend fun deleteSearchEntry(id: Long) {
            historyFlow.value = historyFlow.value.filterNot { it.id == id }
        }

        override suspend fun clearSearchHistory() {
            historyFlow.value = emptyList()
        }

        override fun observeDownloads(): Flow<List<DownloadItem>> = downloadsFlow

        override suspend fun cancelDownload(downloadId: String) {
            downloadsFlow.value = downloadsFlow.value.map {
                if (it.downloadId == downloadId && it.status in setOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED)) {
                    it.copy(status = DownloadStatus.CANCELLED)
                } else it
            }
        }

        override suspend fun retryDownload(downloadId: String) {
            downloadsFlow.value = downloadsFlow.value.map {
                if (it.downloadId == downloadId && it.status in setOf(DownloadStatus.FAILED, DownloadStatus.CANCELLED)) {
                    it.copy(
                        status = DownloadStatus.QUEUED,
                        bytesDownloaded = 0L,
                        progressPercent = 0,
                        errorMessage = null,
                        retryCount = it.retryCount + 1
                    )
                } else it
            }
        }

        override fun observeRepositories(): Flow<List<RepositoryRecord>> = reposFlow

        override suspend fun addExternalRepository(
            name: String,
            rawUrl: String,
            tier: RepositoryTier,
            fixedRepoId: String?
        ): AppResult<RepositoryRecord> {
            val valid = when (val res = InputValidators.validateRepositoryUrl(rawUrl)) {
                is UrlValidationResult.Invalid -> return AppResult.Failure(AppError.Validation(res.reason, AppErrorCode.URL_MALFORMED))
                is UrlValidationResult.Valid -> res.normalizedUrl
            }
            val repoId = fixedRepoId?.takeIf { it.isNotBlank() } ?: ContentIdentity.computeStableRepoId(valid)
            if (reposFlow.value.any { it.repoId == repoId }) {
                return AppResult.Failure(AppError.Conflict("Already exists", AppErrorCode.REPO_DUPLICATE))
            }
            val rec = RepositoryRecord(repoId, name.trim(), valid, tier, null, null, true, RepositoryHealth.UNKNOWN, null, null, 1L)
            reposFlow.value = reposFlow.value + rec
            return AppResult.Success(rec)
        }

        override suspend fun upsertVerifiedRepository(record: RepositoryRecord) {
            reposFlow.value = reposFlow.value.filterNot { it.repoId == record.repoId } + record
        }

        override suspend fun updateRepositoryHealth(
            repoId: String, health: RepositoryHealth, lastError: String?, signingKeyId: String?, signingPublicKeyBase64: String?
        ) {
            reposFlow.value = reposFlow.value.map {
                if (it.repoId == repoId) it.copy(
                    health = health, lastError = lastError,
                    signingKeyId = signingKeyId ?: it.signingKeyId,
                    signingPublicKeyBase64 = signingPublicKeyBase64 ?: it.signingPublicKeyBase64
                ) else it
            }
        }

        override suspend fun setRepositoryEnabled(repoId: String, enabled: Boolean) {
            reposFlow.value = reposFlow.value.map { if (it.repoId == repoId) it.copy(isEnabled = enabled) else it }
        }

        override suspend fun removeRepository(repoId: String): AppResult<Unit> {
            if (extensionsFlow.value.any { it.repoId == repoId }) {
                return AppResult.Failure(AppError.Conflict("Has installed extensions", AppErrorCode.REPO_HAS_EXTENSIONS))
            }
            reposFlow.value = reposFlow.value.filterNot { it.repoId == repoId }
            return AppResult.Success(Unit)
        }

        override fun observeExtensions(): Flow<List<ExtensionRecord>> = extensionsFlow

        override suspend fun upsertExtension(record: ExtensionRecord, sha256: String?, localBundlePath: String?) {
            extensionsFlow.value = extensionsFlow.value.filterNot { it.extensionId == record.extensionId } + record
        }

        override suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
            extensionsFlow.value = extensionsFlow.value.map { if (it.extensionId == extensionId) it.copy(isEnabled = enabled) else it }
        }

        override suspend fun deleteExtension(extensionId: String) {
            extensionsFlow.value = extensionsFlow.value.filterNot { it.extensionId == extensionId }
        }
    }
}

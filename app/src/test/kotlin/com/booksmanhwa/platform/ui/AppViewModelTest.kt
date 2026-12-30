package com.booksmanhwa.platform.ui

import com.booksmanhwa.platform.StorageSnapshot
import com.booksmanhwa.platform.StorageStatsProvider
import com.booksmanhwa.platform.core.common.ArabicNormalizer
import com.booksmanhwa.platform.core.common.DispatcherProvider
import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.common.UrlValidationResult
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppLanguage
import com.booksmanhwa.platform.core.model.AppResult
import com.booksmanhwa.platform.core.model.AppSettings
import com.booksmanhwa.platform.core.model.ContentIdentity
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.ExtensionRuntimeType
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.model.SearchHistoryItem
import com.booksmanhwa.platform.core.model.ThemeMode
import com.booksmanhwa.platform.core.model.UnifiedLibraryItem
import com.booksmanhwa.platform.core.model.UserCollection
import com.booksmanhwa.platform.database.preferences.SettingsRepository
import com.booksmanhwa.platform.database.repository.LibraryRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var libraryRepo: FakeLibraryRepository
    private lateinit var settingsRepo: FakeSettingsRepository
    private lateinit var viewModel: AppViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        libraryRepo = FakeLibraryRepository()
        settingsRepo = FakeSettingsRepository()
        val dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = testDispatcher
            override val io: CoroutineDispatcher = testDispatcher
            override val default: CoroutineDispatcher = testDispatcher
        }
        val storage = object : StorageStatsProvider {
            override fun readSnapshot(): StorageSnapshot = StorageSnapshot(1024L, 4096L)
        }
        viewModel = AppViewModel(libraryRepo, settingsRepo, storage, dispatchers)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.startCollecting() = backgroundScope.launch {
        viewModel.uiState.collect {}
    }

    @Test
    fun submitSearchPersistsNormalizedHistoryAndIgnoresBlankQueries() = runTest(testDispatcher) {
        startCollecting()
        advanceUntilIdle()

        viewModel.submitSearch("   ")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.searchHistory.isEmpty())

        viewModel.onDiscoverCategorySelected(ContentType.MANHWA)
        viewModel.submitSearch("  اَلْكُتُبُ  ")
        advanceUntilIdle()
        assertEquals("اَلْكُتُبُ", viewModel.uiState.value.discoverFilter.lastSubmittedQuery)
        assertEquals(1, viewModel.uiState.value.searchHistory.size)
        assertEquals(ContentType.MANHWA, viewModel.uiState.value.searchHistory.first().categoryFilter)

        // Same normalized Arabic query updates rather than duplicating.
        viewModel.submitSearch("الكتب")
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.searchHistory.size)

        viewModel.clearSearchHistory("Cleared!")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.searchHistory.isEmpty())
        assertEquals("Cleared!", viewModel.uiState.value.transientMessage)

        viewModel.consumeTransientMessage()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.transientMessage)
    }

    @Test
    fun createCollectionValidatesLengthRejectsDuplicatesAndDeletesCleanly() = runTest(testDispatcher) {
        startCollecting()
        advanceUntilIdle()

        var error: String? = null
        var succeeded = false

        viewModel.createCollection("A", { error = it }, { succeeded = true })
        advanceUntilIdle()
        assertNotNull(error)
        assertEquals(false, succeeded)

        error = null
        viewModel.createCollection("Reading List", { error = it }, { succeeded = true })
        advanceUntilIdle()
        assertNull(error)
        assertTrue(succeeded)
        assertEquals(1, viewModel.uiState.value.collections.size)

        var duplicateError: String? = null
        viewModel.createCollection("Reading List", { duplicateError = it }, {})
        advanceUntilIdle()
        assertNotNull(duplicateError)

        val colId = viewModel.uiState.value.collections.first().collectionId
        viewModel.deleteCollection(colId)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.collections.isEmpty())
    }

    @Test
    fun repositoryLifecycleValidatesHttpsAndBlocksDeletionWithInstalledExtensions() = runTest(testDispatcher) {
        startCollecting()
        advanceUntilIdle()

        var httpError: String? = null
        viewModel.addExternalRepository("Bad", "http://example.org/repo.json", { httpError = it }, {})
        advanceUntilIdle()
        assertNotNull(httpError)
        assertTrue(viewModel.uiState.value.repositories.isEmpty())

        var success = false
        viewModel.addExternalRepository("Community", "https://repo.example.org/index.json", {}, { success = true })
        advanceUntilIdle()
        assertTrue(success)
        val repo = viewModel.uiState.value.repositories.first()

        // Toggle enabled persists.
        viewModel.setRepositoryEnabled(repo.repoId, false)
        advanceUntilIdle()
        assertEquals(false, viewModel.uiState.value.repositories.first().isEnabled)

        // Attach an extension and confirm removal is blocked with an error message.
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
        advanceUntilIdle()
        viewModel.removeRepository(repo.repoId)
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.repositories.size)
        assertNotNull(viewModel.uiState.value.transientMessage)

        // Once extension is uninstalled, removal succeeds.
        libraryRepo.extensionsFlow.value = emptyList()
        viewModel.consumeTransientMessage()
        viewModel.removeRepository(repo.repoId)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.repositories.isEmpty())
    }

    @Test
    fun downloadActionsAndSettingsUpdatesPropagateReactively() = runTest(testDispatcher) {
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
        advanceUntilIdle()

        viewModel.cancelDownload("dl1")
        advanceUntilIdle()
        assertEquals(DownloadStatus.CANCELLED, viewModel.uiState.value.downloads.first().status)

        viewModel.retryDownload("dl1")
        advanceUntilIdle()
        assertEquals(DownloadStatus.QUEUED, viewModel.uiState.value.downloads.first().status)

        viewModel.setThemeMode(ThemeMode.AMOLED)
        viewModel.setLanguage(AppLanguage.AR)
        viewModel.setDownloadWifiOnly(false)
        viewModel.setDefaultComicDirection(ReadingDirection.RTL)
        viewModel.setEpubFontSizeSp(40f) // must clamp to 32f
        viewModel.setEpubLineHeight(0.5f) // must clamp to 1.2f
        advanceUntilIdle()

        val settings = viewModel.uiState.value.settings
        assertEquals(ThemeMode.AMOLED, settings.themeMode)
        assertEquals(AppLanguage.AR, settings.language)
        assertEquals(false, settings.downloadWifiOnly)
        assertEquals(ReadingDirection.RTL, settings.defaultComicDirection)
        assertEquals(32f, settings.epubFontSizeSp, 0.001f)
        assertEquals(1.2f, settings.epubLineHeight, 0.001f)
        assertEquals(StorageSnapshot(1024L, 4096L), viewModel.uiState.value.storage)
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
        private var nextHistoryId = 1L

        override fun observeLibraryItems(): Flow<List<UnifiedLibraryItem>> = libraryFlow
        override fun observeCollections(): Flow<List<UserCollection>> = collectionsFlow

        override suspend fun createCollection(name: String): AppResult<Unit> {
            val trimmed = name.trim()
            if (trimmed.length < 2) return AppResult.Failure(AppError.Validation("Too short"))
            if (collectionsFlow.value.any { it.name == trimmed }) {
                return AppResult.Failure(AppError.Conflict("Duplicate"))
            }
            collectionsFlow.value = collectionsFlow.value + UserCollection("col_${collectionsFlow.value.size + 1}", trimmed, 0, 0, 1L)
            return AppResult.Success(Unit)
        }

        override suspend fun deleteCollection(collectionId: String) {
            collectionsFlow.value = collectionsFlow.value.filterNot { it.collectionId == collectionId }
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
                if (it.downloadId == downloadId) it.copy(status = DownloadStatus.CANCELLED) else it
            }
        }

        override suspend fun retryDownload(downloadId: String) {
            downloadsFlow.value = downloadsFlow.value.map {
                if (it.downloadId == downloadId) it.copy(status = DownloadStatus.QUEUED) else it
            }
        }

        override fun observeRepositories(): Flow<List<RepositoryRecord>> = reposFlow

        override suspend fun addExternalRepository(name: String, rawUrl: String): AppResult<RepositoryRecord> {
            val valid = when (val res = InputValidators.validateRepositoryUrl(rawUrl)) {
                is UrlValidationResult.Invalid -> return AppResult.Failure(AppError.Validation(res.reason))
                is UrlValidationResult.Valid -> res.normalizedUrl
            }
            val repoId = ContentIdentity.computeStableRepoId(valid)
            if (reposFlow.value.any { it.repoId == repoId }) {
                return AppResult.Failure(AppError.Conflict("Already exists"))
            }
            val rec = RepositoryRecord(repoId, name.trim(), valid, RepositoryTier.EXTERNAL, null, null, true, RepositoryHealth.UNKNOWN, null, null, 1L)
            reposFlow.value = reposFlow.value + rec
            return AppResult.Success(rec)
        }

        override suspend fun setRepositoryEnabled(repoId: String, enabled: Boolean) {
            reposFlow.value = reposFlow.value.map { if (it.repoId == repoId) it.copy(isEnabled = enabled) else it }
        }

        override suspend fun removeRepository(repoId: String): AppResult<Unit> {
            if (extensionsFlow.value.any { it.repoId == repoId }) {
                return AppResult.Failure(AppError.Conflict("Has installed extensions"))
            }
            reposFlow.value = reposFlow.value.filterNot { it.repoId == repoId }
            return AppResult.Success(Unit)
        }

        override fun observeExtensions(): Flow<List<ExtensionRecord>> = extensionsFlow

        override suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean) {
            extensionsFlow.value = extensionsFlow.value.map { if (it.extensionId == extensionId) it.copy(isEnabled = enabled) else it }
        }
    }
}

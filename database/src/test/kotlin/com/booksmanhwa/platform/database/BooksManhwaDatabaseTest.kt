package com.booksmanhwa.platform.database

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import com.booksmanhwa.platform.core.model.AppError
import com.booksmanhwa.platform.core.model.AppErrorCode
import com.booksmanhwa.platform.core.model.AppResult
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.database.entity.DownloadEntity
import com.booksmanhwa.platform.database.entity.ExtensionEntity
import com.booksmanhwa.platform.database.entity.ReadingProgressEntity
import com.booksmanhwa.platform.database.repository.RoomLibraryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// SDK 34 runs under the project's JDK 17 toolchain (Robolectric SDK 36 requires Java 21).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BooksManhwaDatabaseTest {

    private lateinit var db: BooksManhwaDatabase
    private var nowMs: Long = 1_000L
    private lateinit var repository: RoomLibraryRepository

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, BooksManhwaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        nowMs = 1_000L
        repository = RoomLibraryRepository(db = db, clockMs = { nowMs })
    }

    @After
    fun tearDown() {
        db.close()
    }

    // --- A. Latest Reading Progress Query ---

    @Test
    fun observeLatestPerItemEmitsEmptyListWhenDatabaseIsEmpty() = runTest {
        val latest = db.readingProgressDao().observeLatestPerItem().first()
        assertTrue(latest.isEmpty())
    }

    @Test
    fun observeLatestPerItemReturnsOnlyMostRecentTimestampForSingleItem() = runTest {
        db.readingProgressDao().upsert(progress("p_old", "BOOK", "b1", "ch1", 15f, 100L))
        db.readingProgressDao().upsert(progress("p_mid", "BOOK", "b1", "ch2", 45f, 200L))
        db.readingProgressDao().upsert(progress("p_new", "BOOK", "b1", "ch3", 80f, 300L))

        val latest = db.readingProgressDao().observeLatestPerItem().first()
        assertEquals(1, latest.size)
        assertEquals("p_new", latest.first().progressId)
        assertEquals(80f, latest.first().percentComplete, 0.001f)
    }

    @Test
    fun observeLatestPerItemBreaksTimestampTiesDeterministicallyByProgressIdDesc() = runTest {
        db.readingProgressDao().upsert(progress("p_a", "MANHWA", "s1", "ch1", 10f, 500L))
        db.readingProgressDao().upsert(progress("p_c", "MANHWA", "s1", "ch3", 30f, 500L))
        db.readingProgressDao().upsert(progress("p_b", "MANHWA", "s1", "ch2", 20f, 500L))

        val latest = db.readingProgressDao().observeLatestPerItem().first()
        assertEquals(1, latest.size)
        assertEquals("p_c", latest.first().progressId)
    }

    @Test
    fun observeLatestForItemBreaksTimestampTiesDeterministicallyByProgressIdDesc() = runTest {
        db.readingProgressDao().upsert(progress("p_a", "MANHWA", "s1", "ch1", 10f, 500L))
        db.readingProgressDao().upsert(progress("p_c", "MANHWA", "s1", "ch3", 30f, 500L))
        db.readingProgressDao().upsert(progress("p_b", "MANHWA", "s1", "ch2", 20f, 500L))

        val latest = db.readingProgressDao().observeLatestForItem("MANHWA", "s1").first()
        assertEquals("p_c", latest?.progressId)
        assertEquals(30f, latest?.percentComplete ?: -1f, 0.001f)
    }

    @Test
    fun observeLatestPerItemIsolatesDistinctItemsAndContentTypes() = runTest {
        // Same itemId across different contentTypes must remain independent.
        db.readingProgressDao().upsert(progress("p_book_1", "BOOK", "shared", "ch1", 10f, 100L))
        db.readingProgressDao().upsert(progress("p_book_2", "BOOK", "shared", "ch2", 25f, 250L))
        db.readingProgressDao().upsert(progress("p_manhwa_1", "MANHWA", "shared", "ch1", 50f, 150L))
        db.readingProgressDao().upsert(progress("p_manhwa_2", "MANHWA", "shared", "ch2", 75f, 150L))
        db.readingProgressDao().upsert(progress("p_manga_1", "MANGA", "other", "ch1", 90f, 400L))

        val latest = db.readingProgressDao().observeLatestPerItem().first()
        assertEquals(3, latest.size)
        assertEquals(
            listOf("p_manga_1", "p_book_2", "p_manhwa_2"),
            latest.map { it.progressId }
        )
    }

    // --- B. Download Status Transitions ---

    @Test
    fun cancelDownloadAllowsOnlyActiveOrQueuedOrPausedStatuses() = runTest {
        val allowed = listOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED)
        for (status in allowed) {
            val id = "dl_allow_${status.name}"
            db.downloadDao().upsert(download(id, status, bytes = 50L, percent = 50, error = null, retryCount = 0))
            nowMs += 10L
            repository.cancelDownload(id)
            val updated = db.downloadDao().observeAll().first().first { it.downloadId == id }
            assertEquals("Expected CANCELLED from $status", DownloadStatus.CANCELLED.name, updated.status)
        }

        val disallowed = listOf(DownloadStatus.COMPLETED, DownloadStatus.FAILED)
        for (status in disallowed) {
            val id = "dl_deny_${status.name}"
            val originalErr = if (status == DownloadStatus.FAILED) "network error" else null
            db.downloadDao().upsert(download(id, status, bytes = 100L, percent = 100, error = originalErr, retryCount = 2))
            nowMs += 10L
            repository.cancelDownload(id)
            val unchanged = db.downloadDao().observeAll().first().first { it.downloadId == id }
            assertEquals("Expected $status to stay unchanged", status.name, unchanged.status)
            assertEquals(originalErr, unchanged.errorMessage)
            assertEquals(2, unchanged.retryCount)
        }
    }

    @Test
    fun retryDownloadResetsProgressClearsErrorAndIncrementsRetryCountOnlyWhenAllowed() = runTest {
        val allowed = listOf(DownloadStatus.FAILED, DownloadStatus.CANCELLED)
        for (status in allowed) {
            val id = "dl_retry_${status.name}"
            db.downloadDao().upsert(
                download(id, status, bytes = 512L, percent = 64, error = "timeout", retryCount = 1)
            )
            nowMs += 10L
            repository.retryDownload(id)
            val retried = db.downloadDao().observeAll().first().first { it.downloadId == id }
            assertEquals(DownloadStatus.QUEUED.name, retried.status)
            assertEquals(0L, retried.bytesDownloaded)
            assertEquals(0, retried.progressPercent)
            assertNull(retried.errorMessage)
            assertEquals(2, retried.retryCount)
            assertEquals(nowMs, retried.updatedAtEpochMs)
        }

        val disallowed = listOf(
            DownloadStatus.QUEUED,
            DownloadStatus.DOWNLOADING,
            DownloadStatus.PAUSED,
            DownloadStatus.COMPLETED
        )
        for (status in disallowed) {
            val id = "dl_noretry_${status.name}"
            db.downloadDao().upsert(
                download(id, status, bytes = 256L, percent = 32, error = "prev", retryCount = 3)
            )
            nowMs += 10L
            repository.retryDownload(id)
            val unchanged = db.downloadDao().observeAll().first().first { it.downloadId == id }
            assertEquals("Expected $status to reject retry", status.name, unchanged.status)
            assertEquals(256L, unchanged.bytesDownloaded)
            assertEquals(32, unchanged.progressPercent)
            assertEquals("prev", unchanged.errorMessage)
            assertEquals(3, unchanged.retryCount)
        }
    }

    // --- C. Repository Transactions & Constraint Handling ---

    @Test
    fun addExternalRepositoryRejectsDuplicateUrlEvenAfterNormalization() = runTest {
        val first = repository.addExternalRepository("Official Mirror", "https://repo.example.org/index.json")
        assertTrue(first is AppResult.Success)

        val duplicateExact = repository.addExternalRepository("Dup 1", "https://repo.example.org/index.json")
        assertTrue(duplicateExact is AppResult.Failure)
        assertEquals(AppErrorCode.REPO_DUPLICATE, ((duplicateExact as AppResult.Failure).error as AppError.Conflict).code)

        val duplicateNormalized = repository.addExternalRepository("Dup 2", "HTTPS://Repo.Example.Org:443/index.json/")
        assertTrue(duplicateNormalized is AppResult.Failure)
        assertEquals(AppErrorCode.REPO_DUPLICATE, ((duplicateNormalized as AppResult.Failure).error as AppError.Conflict).code)

        assertEquals(1, db.repositoryDao().observeAll().first().size)
    }

    @Test
    fun removeRepositoryBlocksWhenExtensionsExistEnforcesFkAndSucceedsAfterUninstall() = runTest {
        val added = repository.addExternalRepository("Community", "https://community.example.org/index.json")
        val repoRecord = (added as AppResult.Success).value

        db.extensionDao().upsert(
            ExtensionEntity(
                extensionId = "org.community.books",
                repoId = repoRecord.repoId,
                name = "Community Books",
                description = null,
                author = "Author",
                versionName = "1.0.0",
                versionCode = 1,
                apiVersion = 1,
                runtimeType = "DECLARATIVE_PIPELINE",
                supportedTypesJson = "[\"BOOK\"]",
                supportedLanguagesJson = "[\"en\"]",
                requiredPermissionsJson = "[\"NETWORK_HTTPS\"]",
                sha256 = "abc123",
                localBundlePath = null,
                isEnabled = true,
                autoUpdate = false,
                consecutiveFailures = 0,
                lastError = null,
                installedAtEpochMs = nowMs
            )
        )

        val blocked = repository.removeRepository(repoRecord.repoId)
        assertTrue(blocked is AppResult.Failure)
        assertEquals(AppErrorCode.REPO_HAS_EXTENSIONS, ((blocked as AppResult.Failure).error as AppError.Conflict).code)
        assertEquals(1, db.repositoryDao().observeAll().first().size)

        // Direct DAO deletion bypassing repository pre-check must also fail via FK ON DELETE RESTRICT.
        var fkThrown = false
        try {
            db.repositoryDao().deleteById(repoRecord.repoId)
        } catch (_: SQLiteConstraintException) {
            fkThrown = true
        }
        assertTrue("Expected SQLiteConstraintException from FK ON DELETE RESTRICT", fkThrown)

        db.extensionDao().deleteById("org.community.books")
        val removed = repository.removeRepository(repoRecord.repoId)
        assertTrue(removed is AppResult.Success)
        assertTrue(db.repositoryDao().observeAll().first().isEmpty())
    }

    @Test
    fun recordSearchDeduplicatesNormalizedArabicQueriesAndUpdatesLatestEntry() = runTest {
        nowMs = 1_000L
        repository.recordSearch("اَلْكُتُبُ", ContentType.BOOK)
        nowMs = 2_000L
        repository.recordSearch("الكتب", ContentType.MANHWA)

        val entries = db.searchHistoryDao().observeRecent(20).first()
        assertEquals(1, entries.size)
        assertEquals("الكتب", entries.first().query)
        assertEquals("MANHWA", entries.first().categoryFilter)
        assertEquals(2_000L, entries.first().searchedAtEpochMs)
    }

    @Test
    fun createReturnsSharedProcessSingletonInstance() {
        val context = RuntimeEnvironment.getApplication()
        val first = BooksManhwaDatabase.create(context)
        val second = BooksManhwaDatabase.create(context)
        assertSame(first, second)
    }

    private fun progress(
        progressId: String,
        contentType: String,
        itemId: String,
        chapterKey: String,
        percent: Float,
        updatedAt: Long
    ): ReadingProgressEntity = ReadingProgressEntity(
        progressId = progressId,
        contentType = contentType,
        itemId = itemId,
        chapterId = chapterKey,
        chapterKey = chapterKey,
        locatorJson = "{}",
        percentComplete = percent,
        isCompleted = percent >= 100f,
        updatedAtEpochMs = updatedAt
    )

    private fun download(
        id: String,
        status: DownloadStatus,
        bytes: Long,
        percent: Int,
        error: String?,
        retryCount: Int
    ): DownloadEntity = DownloadEntity(
        downloadId = id,
        contentType = ContentType.BOOK.name,
        itemId = "item_$id",
        itemTitle = "Title $id",
        chapterId = null,
        chapterKey = "__root__",
        chapterTitle = null,
        status = status.name,
        bytesDownloaded = bytes,
        totalBytes = 1024L,
        progressPercent = percent,
        localRelativePath = null,
        errorMessage = error,
        retryCount = retryCount,
        workManagerId = null,
        createdAtEpochMs = 500L,
        updatedAtEpochMs = 500L
    )
}

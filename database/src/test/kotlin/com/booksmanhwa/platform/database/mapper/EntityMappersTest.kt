package com.booksmanhwa.platform.database.mapper

import com.booksmanhwa.platform.core.model.Book
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.ExtensionRuntimeType
import com.booksmanhwa.platform.core.model.LibraryReadingStatus
import com.booksmanhwa.platform.core.model.PublicationStatus
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryRecord
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.database.dao.CollectionWithCount
import com.booksmanhwa.platform.database.entity.BookEntity
import com.booksmanhwa.platform.database.entity.DownloadEntity
import com.booksmanhwa.platform.database.entity.ExtensionEntity
import com.booksmanhwa.platform.database.entity.ReadingProgressEntity
import com.booksmanhwa.platform.database.entity.RepositoryEntity
import com.booksmanhwa.platform.database.entity.SearchHistoryEntity
import com.booksmanhwa.platform.database.entity.SeriesEntity
import com.booksmanhwa.platform.database.mapper.EntityMappers.toDomain
import com.booksmanhwa.platform.database.mapper.EntityMappers.toEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EntityMappersTest {

    @Test
    fun bookRoundTripsThroughRoomEntityWithoutLosingMetadata() {
        val original = Book(
            id = "book_1",
            sourceId = "org.booksmanhwa.sample",
            extensionId = null,
            externalId = "isbn-9780000000000",
            title = "مقدمة ابن خلدون",
            normalizedTitle = "مقدمه ابن خلدون",
            author = "Ibn Khaldun",
            description = "Classic historical work.",
            coverUrl = null,
            localCoverPath = null,
            languageTag = "ar",
            genres = listOf("History", "Sociology"),
            publisher = "Public Domain",
            publicationDate = "1377",
            isbn = "9780000000000",
            availableFormats = listOf(BookFormat.EPUB, BookFormat.PDF),
            isInLibrary = true,
            isFavorite = true,
            readingStatus = LibraryReadingStatus.READING,
            addedAtEpochMs = 1000L,
            updatedAtEpochMs = 2000L
        )
        val roundTripped = original.toEntity().toDomain()
        assertEquals(original, roundTripped)
    }

    @Test
    fun repositoryRoundTripsThroughRoomEntity() {
        val repo = RepositoryRecord(
            repoId = "repo_abc",
            name = "Official",
            manifestUrl = "https://repo.example.org/index.json",
            tier = RepositoryTier.OFFICIAL,
            signingKeyId = "key-2026",
            signingPublicKeyBase64 = "cHVibGljS2V5",
            isEnabled = true,
            health = RepositoryHealth.HEALTHY,
            lastError = null,
            lastCheckedAtEpochMs = 5000L,
            addedAtEpochMs = 1000L
        )
        assertEquals(repo, repo.toEntity().toDomain())
    }

    @Test
    fun corruptJsonAndUnknownFutureEnumsDegradeSafely() {
        val badBook = BookEntity(
            id = "b2",
            sourceId = "s",
            extensionId = null,
            externalId = "e",
            title = "T",
            normalizedTitle = "t",
            author = null,
            description = null,
            coverUrl = null,
            localCoverPath = null,
            languageTag = "en",
            genresJson = "{broken-json",
            publisher = null,
            publicationDate = null,
            isbn = null,
            availableFormatsJson = "[\"EPUB\",\"FUTURE_FORMAT\"]",
            isInLibrary = true,
            isFavorite = false,
            readingStatus = "FUTURE_STATUS",
            addedAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        ).toDomain()

        assertEquals(emptyList<String>(), badBook.genres)
        assertEquals(listOf(BookFormat.EPUB), badBook.availableFormats)
        assertEquals(LibraryReadingStatus.PLAN_TO_READ, badBook.readingStatus)

        val badRepo = RepositoryEntity(
            repoId = "r1",
            name = "R",
            manifestUrl = "https://example.org/r.json",
            tier = "UNKNOWN_TIER",
            signingKeyId = null,
            signingPublicKeyBase64 = null,
            isEnabled = false,
            health = "UNKNOWN_HEALTH",
            lastError = "err",
            lastCheckedAtEpochMs = null,
            addedAtEpochMs = 1L
        ).toDomain()
        assertEquals(RepositoryTier.EXTERNAL, badRepo.tier)
        assertEquals(RepositoryHealth.UNKNOWN, badRepo.health)
    }

    @Test
    fun seriesExtensionDownloadProgressCollectionAndHistoryMapAccurately() {
        val ext = ExtensionEntity(
            extensionId = "org.test.ext",
            repoId = "r1",
            name = "Test Ext",
            description = "Desc",
            author = "Author",
            versionName = "1.0.0",
            versionCode = 1,
            apiVersion = 1,
            runtimeType = "DECLARATIVE_PIPELINE",
            supportedTypesJson = "[\"BOOK\",\"MANHWA\",\"IGNORED\"]",
            supportedLanguagesJson = "[\"ar\",\"en\"]",
            requiredPermissionsJson = "[\"NETWORK_HTTPS\"]",
            sha256 = "abc",
            localBundlePath = "/tmp/ext.bmext",
            isEnabled = true,
            autoUpdate = false,
            consecutiveFailures = 2,
            lastError = "timeout",
            installedAtEpochMs = 10L
        ).toDomain()
        assertEquals(ExtensionRuntimeType.DECLARATIVE_PIPELINE, ext.runtimeType)
        assertEquals(listOf(ContentType.BOOK, ContentType.MANHWA), ext.supportedTypes)
        assertEquals(listOf("ar", "en"), ext.supportedLanguages)
        assertEquals(listOf("NETWORK_HTTPS"), ext.requiredPermissions)

        val series = SeriesEntity(
            id = "ser_1",
            contentType = "MANHWA",
            sourceId = "org.test.ext",
            extensionId = "org.test.ext",
            externalId = "s-1",
            title = "Series One",
            alternativeTitlesJson = "[\"Alt One\"]",
            normalizedTitle = "series one",
            description = null,
            coverUrl = null,
            localCoverPath = null,
            author = "Writer",
            artist = "Artist",
            genresJson = "[\"Action\"]",
            status = "ONGOING",
            languageTag = "en",
            defaultReadingDirection = "VERTICAL_STRIP",
            isInLibrary = true,
            isFavorite = true,
            readingStatus = "READING",
            addedAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        ).toDomain()
        assertEquals(PublicationStatus.ONGOING, series.status)
        assertEquals(ReadingDirection.VERTICAL_STRIP, series.defaultReadingDirection)
        assertEquals(listOf("Alt One"), series.alternativeTitles)

        val download = DownloadEntity(
            downloadId = "dl_1",
            contentType = "MANGA",
            itemId = "ser_1",
            itemTitle = "Series One",
            chapterId = "ch_1",
            chapterKey = "ch_1",
            chapterTitle = "Chapter 1",
            status = "DOWNLOADING",
            bytesDownloaded = 512L,
            totalBytes = 1024L,
            progressPercent = 50,
            localRelativePath = "offline/ser_1/ch_1",
            errorMessage = null,
            retryCount = 0,
            workManagerId = "wm-1",
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        ).toDomain()
        assertEquals(DownloadStatus.DOWNLOADING, download.status)
        assertEquals(50, download.progressPercent)

        val progress = ReadingProgressEntity(
            progressId = "p1",
            contentType = "BOOK",
            itemId = "book_1",
            chapterId = null,
            chapterKey = "__root__",
            locatorJson = "{\"page\":4}",
            percentComplete = 25.5f,
            isCompleted = false,
            updatedAtEpochMs = 9L
        ).toDomain()
        assertNull(progress.chapterId)
        assertEquals(25.5f, progress.percentComplete, 0.001f)

        val collection = CollectionWithCount("c1", "Favorites", 1, 100L, 4).toDomain()
        assertEquals(4, collection.itemCount)

        val history = SearchHistoryEntity(7L, "Dune", "dune", "UNKNOWN_CAT", 50L).toDomain()
        assertNull(history.categoryFilter)
        assertEquals("Dune", history.query)
    }

    @Test
    fun unknownRuntimeAndDownloadStatusAndCorruptPermissionsFailSafe() {
        val corruptExt = ExtensionEntity(
            extensionId = "org.test.corrupt",
            repoId = "r1",
            name = "Corrupt Ext",
            description = null,
            author = "Author",
            versionName = "1.0.0",
            versionCode = 1,
            apiVersion = 1,
            runtimeType = "FUTURE_UNKNOWN_RUNTIME",
            supportedTypesJson = "[\"BOOK\"]",
            supportedLanguagesJson = "[\"en\"]",
            requiredPermissionsJson = "{not-valid-json",
            sha256 = "def",
            localBundlePath = null,
            isEnabled = true,
            autoUpdate = true,
            consecutiveFailures = 0,
            lastError = null,
            installedAtEpochMs = 10L
        ).toDomain()

        // Unknown runtime must fall back to DECLARATIVE_PIPELINE (never QUICKJS_SANDBOX).
        assertEquals(ExtensionRuntimeType.DECLARATIVE_PIPELINE, corruptExt.runtimeType)
        // Corrupt permissions metadata must fail closed: disabled, non-empty sentinel, and error message set.
        assertEquals(false, corruptExt.isEnabled)
        assertEquals(false, corruptExt.autoUpdate)
        assertEquals(listOf(EntityMappers.CORRUPT_PERMISSIONS_SENTINEL), corruptExt.requiredPermissions)
        org.junit.Assert.assertNotNull(corruptExt.lastError)

        val corruptDownload = DownloadEntity(
            downloadId = "dl_bad",
            contentType = "BOOK",
            itemId = "b1",
            itemTitle = "Book",
            chapterId = null,
            chapterKey = "__root__",
            chapterTitle = null,
            status = "UNKNOWN_STATUS",
            bytesDownloaded = 10L,
            totalBytes = 100L,
            progressPercent = 10,
            localRelativePath = null,
            errorMessage = null,
            retryCount = 0,
            workManagerId = null,
            createdAtEpochMs = 1L,
            updatedAtEpochMs = 2L
        ).toDomain()
        // Unknown download status must fail to FAILED (never auto-requeue to QUEUED).
        assertEquals(DownloadStatus.FAILED, corruptDownload.status)
    }
}

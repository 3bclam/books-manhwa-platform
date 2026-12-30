package com.booksmanhwa.platform.ui

import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.DownloadItem
import com.booksmanhwa.platform.core.model.DownloadStatus
import com.booksmanhwa.platform.core.model.LibraryReadingStatus
import com.booksmanhwa.platform.core.model.UnifiedLibraryItem
import org.junit.Assert.assertEquals
import org.junit.Test

class AppUiStateTest {

    @Test
    fun libraryAndContinueReadingFiltersPartitionAccurately() {
        val items = listOf(
            UnifiedLibraryItem(
                itemId = "1",
                contentType = ContentType.BOOK,
                sourceId = "s",
                title = "Book A",
                creator = "Author",
                coverRef = null,
                languageTag = "ar",
                isFavorite = true,
                readingStatus = LibraryReadingStatus.READING,
                progressPercent = 42f,
                lastUpdatedEpochMs = 100L
            ),
            UnifiedLibraryItem(
                itemId = "2",
                contentType = ContentType.MANHWA,
                sourceId = "s",
                title = "Manhwa B",
                creator = "Artist",
                coverRef = null,
                languageTag = "en",
                isFavorite = false,
                readingStatus = LibraryReadingStatus.COMPLETED,
                progressPercent = 100f,
                lastUpdatedEpochMs = 200L
            )
        )

        val state = AppUiState(libraryItems = items, libraryFilter = LibraryFilter.FAVORITES)
        assertEquals(listOf("1"), state.continueReadingItems.map { it.itemId })
        assertEquals(listOf("1"), state.filteredLibraryItems.map { it.itemId })
        assertEquals(
            listOf("2"),
            state.copy(libraryFilter = LibraryFilter.MANHWA).filteredLibraryItems.map { it.itemId }
        )
        assertEquals(
            listOf("2"),
            state.copy(libraryFilter = LibraryFilter.COMPLETED).filteredLibraryItems.map { it.itemId }
        )
    }

    @Test
    fun downloadFiltersGroupStatusesCorrectly() {
        val downloads = listOf(
            DownloadItem("d1", ContentType.BOOK, "i1", "T1", null, null, DownloadStatus.DOWNLOADING, 5, 10, 50, null, null, 0, 1L, 1L),
            DownloadItem("d2", ContentType.MANHWA, "i2", "T2", "c1", "Ch 1", DownloadStatus.QUEUED, 0, 10, 0, null, null, 0, 2L, 2L),
            DownloadItem("d3", ContentType.MANGA, "i3", "T3", "c2", "Ch 2", DownloadStatus.COMPLETED, 10, 10, 100, "p", null, 0, 3L, 3L),
            DownloadItem("d4", ContentType.BOOK, "i4", "T4", null, null, DownloadStatus.FAILED, 1, 10, 10, null, "err", 1, 4L, 4L)
        )
        assertEquals(listOf("d1"), AppUiState(downloads = downloads, downloadFilter = DownloadFilter.ACTIVE).filteredDownloads.map { it.downloadId })
        assertEquals(listOf("d2"), AppUiState(downloads = downloads, downloadFilter = DownloadFilter.QUEUED).filteredDownloads.map { it.downloadId })
        assertEquals(listOf("d3"), AppUiState(downloads = downloads, downloadFilter = DownloadFilter.COMPLETED).filteredDownloads.map { it.downloadId })
        assertEquals(listOf("d4"), AppUiState(downloads = downloads, downloadFilter = DownloadFilter.FAILED).filteredDownloads.map { it.downloadId })
    }
}

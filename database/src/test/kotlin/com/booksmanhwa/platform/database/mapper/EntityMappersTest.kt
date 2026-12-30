package com.booksmanhwa.platform.database.mapper

import com.booksmanhwa.platform.core.model.Book
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.LibraryReadingStatus
import com.booksmanhwa.platform.database.mapper.EntityMappers.toDomain
import com.booksmanhwa.platform.database.mapper.EntityMappers.toEntity
import org.junit.Assert.assertEquals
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
}

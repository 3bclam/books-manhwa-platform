package com.booksmanhwa.platform.database

import androidx.room.Room
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.database.repository.HighlightsExporter
import com.booksmanhwa.platform.database.repository.RoomLibraryRepository
import com.booksmanhwa.platform.database.repository.SaveQuoteResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuotesAndNotesDatabaseTest {

    private lateinit var db: BooksManhwaDatabase
    private lateinit var repo: RoomLibraryRepository
    private var fakeNow = 10_000L

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            BooksManhwaDatabase::class.java
        ).allowMainThreadQueries().build()
        repo = RoomLibraryRepository(db, clockMs = { fakeNow++ })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun quotesPersistPreventDuplicatesAndSurviveBookDeletion() = runTest {
        val first = repo.addQuote(
            contentType = ContentType.BOOK,
            itemId = "book_ar_1",
            bookTitle = "حي بن يقظان",
            author = "ابن طفيل",
            chapterIndex = 1,
            chapterTitle = "الفصل الأول",
            locatorJson = """{"chapterIndex":1,"startOffset":12,"endOffset":45}""",
            selectedText = "الحكمةُ نورٌ يهدي العقلَ.",
            isRtl = true
        )
        assertTrue(first is SaveQuoteResult.Saved)

        val dup = repo.addQuote(
            contentType = ContentType.BOOK,
            itemId = "book_ar_1",
            bookTitle = "حي بن يقظان",
            author = "ابن طفيل",
            chapterIndex = 1,
            chapterTitle = "الفصل الأول",
            locatorJson = """{"chapterIndex":1,"startOffset":12,"endOffset":45}""",
            selectedText = "الحكمة نور يهدي العقل.",
            isRtl = true
        )
        assertTrue(dup is SaveQuoteResult.Duplicate)
        assertEquals(1, repo.observeQuotes().first().size)

        // Delete book row (none exists / simulated removal) -> quote remains intact
        db.bookDao().deleteById("book_ar_1")
        val remaining = repo.observeQuotesForItem("book_ar_1").first()
        assertEquals(1, remaining.size)
        assertEquals("حي بن يقظان", remaining.first().bookTitle)

        repo.deleteQuote(remaining.first().quoteId)
        assertEquals(0, repo.observeQuotes().first().size)
    }

    @Test
    fun notesSupportCreateEditDeleteAndExport() = runTest {
        val created = repo.addNote(
            contentType = ContentType.BOOK,
            itemId = "book_en_1",
            bookTitle = "Pride and Prejudice",
            author = "Jane Austen",
            chapterIndex = 0,
            chapterTitle = "Chapter 1",
            locatorJson = """{"chapterIndex":0,"startOffset":0,"endOffset":50}""",
            selectedText = "It is a truth universally acknowledged...",
            noteText = "Iconic opening line.",
            isRtl = false
        )
        repo.updateNote(created.noteId, "Iconic ironic opening line.")
        val updated = repo.observeNotes().first().single()
        assertEquals("Iconic ironic opening line.", updated.noteText)
        assertTrue(updated.updatedAtEpochMs >= created.createdAtEpochMs)

        val quote = (repo.addQuote(
            ContentType.BOOK, "book_en_1", "Pride and Prejudice", "Jane Austen",
            0, "Chapter 1", """{"chapterIndex":0,"startOffset":5,"endOffset":25}""",
            "a truth universally", false
        ) as SaveQuoteResult.Saved).quote

        val md = HighlightsExporter.toMarkdown(listOf(quote), listOf(updated))
        assertTrue(md.contains("## Quotes (1)"))
        assertTrue(md.contains("## Notes (1)"))
        assertTrue(md.contains("Iconic ironic opening line."))

        val json = HighlightsExporter.toJson(listOf(quote), listOf(updated), exportedAtEpochMs = 999L)
        assertTrue(json.contains("\"schemaVersion\": 1"))
        assertTrue(json.contains("a truth universally"))

        repo.deleteNote(updated.noteId)
        assertTrue(repo.observeNotes().first().isEmpty())
    }
}

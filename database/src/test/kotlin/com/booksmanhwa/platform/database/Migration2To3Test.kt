package com.booksmanhwa.platform.database

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Migration2To3Test {

    @Test
    fun migration2To3CreatesQuotesAndNotesTablesWithoutDeletingExistingRows() {
        val context = RuntimeEnvironment.getApplication()
        val dbName = "migration_test_v2.db"
        context.deleteDatabase(dbName)

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `collections` (
                                `collectionId` TEXT NOT NULL,
                                `name` TEXT NOT NULL,
                                `sortOrder` INTEGER NOT NULL,
                                `createdAtEpochMs` INTEGER NOT NULL,
                                PRIMARY KEY(`collectionId`)
                            )
                            """.trimIndent()
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val db = helper.writableDatabase
            db.execSQL("INSERT INTO `collections` VALUES ('c1', 'Favorites', 0, 1000)")

            BooksManhwaDatabase.MIGRATION_2_3.migrate(db)

            // Existing rows survive
            db.query("SELECT name FROM collections WHERE collectionId = 'c1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Favorites", c.getString(0))
            }
            // Both new tables are writable with expected columns
            db.execSQL(
                """
                INSERT INTO `quotes` VALUES (
                    'q1', 'BOOK', 'b1', 'Meditations', 'Marcus Aurelius', 0, 'Book 1',
                    '{"chapterIndex":0,"startOffset":10,"endOffset":40}', 'Waste no more time.',
                    'hash_abc', 0, 2000
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `reader_notes` VALUES (
                    'n1', 'BOOK', 'b1', 'Meditations', 'Marcus Aurelius', 0, 'Book 1',
                    '{"chapterIndex":0,"startOffset":10,"endOffset":40}', 'Waste no more time.',
                    'Great reminder!', 0, 2000, 2100
                )
                """.trimIndent()
            )
            db.query("SELECT selectedText FROM quotes WHERE quoteId = 'q1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Waste no more time.", c.getString(0))
            }
            db.query("SELECT noteText FROM reader_notes WHERE noteId = 'n1'").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Great reminder!", c.getString(0))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}

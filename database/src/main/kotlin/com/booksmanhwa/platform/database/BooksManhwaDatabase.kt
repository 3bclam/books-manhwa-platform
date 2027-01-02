package com.booksmanhwa.platform.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.booksmanhwa.platform.database.dao.BookDao
import com.booksmanhwa.platform.database.dao.BookmarkDao
import com.booksmanhwa.platform.database.dao.ChapterDao
import com.booksmanhwa.platform.database.dao.CollectionDao
import com.booksmanhwa.platform.database.dao.DownloadDao
import com.booksmanhwa.platform.database.dao.ExtensionDao
import com.booksmanhwa.platform.database.dao.NoteDao
import com.booksmanhwa.platform.database.dao.QuoteDao
import com.booksmanhwa.platform.database.dao.ReadingProgressDao
import com.booksmanhwa.platform.database.dao.RepositoryDao
import com.booksmanhwa.platform.database.dao.SearchHistoryDao
import com.booksmanhwa.platform.database.dao.SeriesDao
import com.booksmanhwa.platform.database.entity.BookEntity
import com.booksmanhwa.platform.database.entity.BookmarkEntity
import com.booksmanhwa.platform.database.entity.ChapterEntity
import com.booksmanhwa.platform.database.entity.CollectionEntity
import com.booksmanhwa.platform.database.entity.CollectionItemCrossRef
import com.booksmanhwa.platform.database.entity.DownloadEntity
import com.booksmanhwa.platform.database.entity.ExtensionEntity
import com.booksmanhwa.platform.database.entity.NoteEntity
import com.booksmanhwa.platform.database.entity.QuoteEntity
import com.booksmanhwa.platform.database.entity.ReadingProgressEntity
import com.booksmanhwa.platform.database.entity.RepositoryEntity
import com.booksmanhwa.platform.database.entity.SearchHistoryEntity
import com.booksmanhwa.platform.database.entity.SeriesEntity

@Database(
    entities = [
        RepositoryEntity::class,
        ExtensionEntity::class,
        BookEntity::class,
        SeriesEntity::class,
        ChapterEntity::class,
        ReadingProgressEntity::class,
        BookmarkEntity::class,
        DownloadEntity::class,
        CollectionEntity::class,
        CollectionItemCrossRef::class,
        SearchHistoryEntity::class,
        QuoteEntity::class,
        NoteEntity::class
    ],
    version = 3,
    exportSchema = true
)
abstract class BooksManhwaDatabase : RoomDatabase() {
    abstract fun repositoryDao(): RepositoryDao
    abstract fun extensionDao(): ExtensionDao
    abstract fun bookDao(): BookDao
    abstract fun seriesDao(): SeriesDao
    abstract fun chapterDao(): ChapterDao
    abstract fun readingProgressDao(): ReadingProgressDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun downloadDao(): DownloadDao
    abstract fun collectionDao(): CollectionDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun quoteDao(): QuoteDao
    abstract fun noteDao(): NoteDao

    companion object {
        private const val DB_NAME = "books_manhwa_platform.db"

        /**
         * Non-destructive migration adding download retry metadata columns so real WorkManager
         * downloads survive process death and retries while preserving all v1 rows intact.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `sourceUrl` TEXT")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `expectedSha256` TEXT")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `mimeType` TEXT")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `allowedDomainsCsv` TEXT")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `suggestedFileName` TEXT")
            }
        }

        /**
         * Non-destructive migration creating `quotes` and `reader_notes` tables for the
         * ReadEra-inspired contextual selection toolbar and My Highlights screen.
         * All existing v2 rows remain untouched.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `quotes` (
                        `quoteId` TEXT NOT NULL,
                        `contentType` TEXT NOT NULL,
                        `itemId` TEXT NOT NULL,
                        `bookTitle` TEXT NOT NULL,
                        `author` TEXT,
                        `chapterIndex` INTEGER NOT NULL,
                        `chapterTitle` TEXT,
                        `locatorJson` TEXT NOT NULL,
                        `selectedText` TEXT NOT NULL,
                        `normalizedHash` TEXT NOT NULL,
                        `isRtl` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`quoteId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_quotes_itemId_normalizedHash` ON `quotes` (`itemId`, `normalizedHash`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_quotes_itemId_createdAtEpochMs` ON `quotes` (`itemId`, `createdAtEpochMs`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_quotes_createdAtEpochMs` ON `quotes` (`createdAtEpochMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reader_notes` (
                        `noteId` TEXT NOT NULL,
                        `contentType` TEXT NOT NULL,
                        `itemId` TEXT NOT NULL,
                        `bookTitle` TEXT NOT NULL,
                        `author` TEXT,
                        `chapterIndex` INTEGER NOT NULL,
                        `chapterTitle` TEXT,
                        `locatorJson` TEXT NOT NULL,
                        `selectedText` TEXT NOT NULL,
                        `noteText` TEXT NOT NULL,
                        `isRtl` INTEGER NOT NULL,
                        `createdAtEpochMs` INTEGER NOT NULL,
                        `updatedAtEpochMs` INTEGER NOT NULL,
                        PRIMARY KEY(`noteId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reader_notes_itemId_createdAtEpochMs` ON `reader_notes` (`itemId`, `createdAtEpochMs`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_reader_notes_updatedAtEpochMs` ON `reader_notes` (`updatedAtEpochMs`)"
                )
            }
        }

        @Volatile
        private var instance: BooksManhwaDatabase? = null

        /**
         * Returns the process-wide Room database singleton so UI observers and background
         * WorkManager workers share a single Room invalidation tracker.
         */
        fun create(context: Context): BooksManhwaDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BooksManhwaDatabase::class.java,
                    DB_NAME
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
        }
    }
}

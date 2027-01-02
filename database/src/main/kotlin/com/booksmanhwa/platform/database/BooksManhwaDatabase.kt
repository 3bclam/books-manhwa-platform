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
        SearchHistoryEntity::class
    ],
    version = 2,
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
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
        }
    }
}

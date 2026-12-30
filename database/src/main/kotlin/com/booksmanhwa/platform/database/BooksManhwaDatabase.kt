package com.booksmanhwa.platform.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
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
    version = 1,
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

        fun create(context: Context): BooksManhwaDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                BooksManhwaDatabase::class.java,
                DB_NAME
            ).build()
        }
    }
}

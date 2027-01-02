package com.booksmanhwa.platform.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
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
import kotlinx.coroutines.flow.Flow

@Dao
interface RepositoryDao {
    @Query("SELECT * FROM repositories ORDER BY tier DESC, addedAtEpochMs DESC")
    fun observeAll(): Flow<List<RepositoryEntity>>

    @Query("SELECT * FROM repositories WHERE repoId = :repoId")
    suspend fun getById(repoId: String): RepositoryEntity?

    @Query("SELECT * FROM repositories WHERE manifestUrl = :manifestUrl LIMIT 1")
    suspend fun getByManifestUrl(manifestUrl: String): RepositoryEntity?

    @Upsert
    suspend fun upsert(entity: RepositoryEntity)

    @Query("UPDATE repositories SET isEnabled = :enabled WHERE repoId = :repoId")
    suspend fun setEnabled(repoId: String, enabled: Boolean)

    @Query("DELETE FROM repositories WHERE repoId = :repoId")
    suspend fun deleteById(repoId: String)
}

@Dao
interface ExtensionDao {
    @Query("SELECT * FROM extensions ORDER BY name ASC")
    fun observeAll(): Flow<List<ExtensionEntity>>

    @Query("SELECT * FROM extensions WHERE repoId = :repoId")
    suspend fun getByRepoId(repoId: String): List<ExtensionEntity>

    @Query("UPDATE extensions SET isEnabled = :enabled WHERE extensionId = :extensionId")
    suspend fun setEnabled(extensionId: String, enabled: Boolean)

    @Upsert
    suspend fun upsert(entity: ExtensionEntity)

    @Query("DELETE FROM extensions WHERE extensionId = :extensionId")
    suspend fun deleteById(extensionId: String)
}

@Dao
interface BookDao {
    @Query("SELECT * FROM books WHERE isInLibrary = 1 ORDER BY updatedAtEpochMs DESC")
    fun observeLibraryBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE isInLibrary = 1 AND isFavorite = 1 ORDER BY updatedAtEpochMs DESC")
    fun observeFavoriteBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: String): BookEntity?

    @Upsert
    suspend fun upsert(entity: BookEntity)

    @Query("UPDATE books SET isFavorite = :favorite, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean, updatedAt: Long)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface SeriesDao {
    @Query("SELECT * FROM series WHERE isInLibrary = 1 ORDER BY updatedAtEpochMs DESC")
    fun observeLibrarySeries(): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE isInLibrary = 1 AND contentType = :contentType ORDER BY updatedAtEpochMs DESC")
    fun observeLibrarySeriesByType(contentType: String): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE id = :id")
    suspend fun getById(id: String): SeriesEntity?

    @Upsert
    suspend fun upsert(entity: SeriesEntity)

    @Query("UPDATE series SET isFavorite = :favorite, updatedAtEpochMs = :updatedAt WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean, updatedAt: Long)

    @Query("DELETE FROM series WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE contentType = :contentType AND parentItemId = :parentId ORDER BY chapterNumber ASC")
    fun observeChapters(contentType: String, parentId: String): Flow<List<ChapterEntity>>

    @Upsert
    suspend fun upsertAll(chapters: List<ChapterEntity>)
}

@Dao
interface ReadingProgressDao {
    @Query("SELECT * FROM reading_progress ORDER BY updatedAtEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<ReadingProgressEntity>>

    @Query(
        """
        SELECT rp.*
        FROM reading_progress rp
        WHERE NOT EXISTS (
            SELECT 1
            FROM reading_progress newer
            WHERE newer.contentType = rp.contentType
              AND newer.itemId = rp.itemId
              AND (
                  newer.updatedAtEpochMs > rp.updatedAtEpochMs
                  OR (
                      newer.updatedAtEpochMs = rp.updatedAtEpochMs
                      AND newer.progressId > rp.progressId
                  )
              )
        )
        ORDER BY rp.updatedAtEpochMs DESC, rp.progressId DESC
        """
    )
    fun observeLatestPerItem(): Flow<List<ReadingProgressEntity>>

    @Query("SELECT * FROM reading_progress WHERE contentType = :contentType AND itemId = :itemId ORDER BY updatedAtEpochMs DESC, progressId DESC LIMIT 1")
    fun observeLatestForItem(contentType: String, itemId: String): Flow<ReadingProgressEntity?>

    @Upsert
    suspend fun upsert(entity: ReadingProgressEntity)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE contentType = :contentType AND itemId = :itemId ORDER BY createdAtEpochMs DESC")
    fun observeForItem(contentType: String, itemId: String): Flow<List<BookmarkEntity>>

    @Upsert
    suspend fun upsert(entity: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE bookmarkId = :bookmarkId")
    suspend fun deleteById(bookmarkId: String)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE downloadId = :downloadId LIMIT 1")
    suspend fun getById(downloadId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE contentType = :contentType AND itemId = :itemId AND chapterKey = :chapterKey LIMIT 1")
    suspend fun findByItemAndChapter(contentType: String, itemId: String, chapterKey: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY updatedAtEpochMs DESC")
    fun observeByStatuses(statuses: List<String>): Flow<List<DownloadEntity>>

    @Query(
        """
        UPDATE downloads
        SET status = :newStatus,
            errorMessage = :errorMessage,
            updatedAtEpochMs = :updatedAt
        WHERE downloadId = :downloadId
          AND status IN (:allowedFromStatuses)
        """
    )
    suspend fun updateStatusIfIn(
        downloadId: String,
        newStatus: String,
        allowedFromStatuses: List<String>,
        errorMessage: String?,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE downloads
        SET bytesDownloaded = :bytesDownloaded,
            totalBytes = :totalBytes,
            progressPercent = :progressPercent,
            updatedAtEpochMs = :updatedAt
        WHERE downloadId = :downloadId
          AND status = 'DOWNLOADING'
        """
    )
    suspend fun updateProgress(
        downloadId: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        progressPercent: Int,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE downloads
        SET status = :completedStatus,
            bytesDownloaded = :bytesDownloaded,
            totalBytes = :totalBytes,
            progressPercent = 100,
            localRelativePath = :localRelativePath,
            errorMessage = NULL,
            updatedAtEpochMs = :updatedAt
        WHERE downloadId = :downloadId
        """
    )
    suspend fun markCompleted(
        downloadId: String,
        completedStatus: String,
        bytesDownloaded: Long,
        totalBytes: Long,
        localRelativePath: String,
        updatedAt: Long
    ): Int

    @Query("UPDATE downloads SET workManagerId = :workManagerId, updatedAtEpochMs = :updatedAt WHERE downloadId = :downloadId")
    suspend fun updateWorkManagerId(downloadId: String, workManagerId: String, updatedAt: Long): Int

    @Query(
        """
        UPDATE downloads
        SET status = :queuedStatus,
            bytesDownloaded = 0,
            progressPercent = 0,
            errorMessage = NULL,
            retryCount = retryCount + 1,
            updatedAtEpochMs = :updatedAt
        WHERE downloadId = :downloadId
          AND status IN (:allowedFromStatuses)
        """
    )
    suspend fun retryDownloadIfIn(
        downloadId: String,
        queuedStatus: String,
        allowedFromStatuses: List<String>,
        updatedAt: Long
    ): Int

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE downloadId = :downloadId")
    suspend fun deleteById(downloadId: String)
}

@Dao
interface CollectionDao {
    @Query(
        """
        SELECT c.collectionId, c.name, c.sortOrder, c.createdAtEpochMs,
               COUNT(ci.itemId) AS itemCount
        FROM collections c
        LEFT JOIN collection_items ci ON c.collectionId = ci.collectionId
        GROUP BY c.collectionId
        ORDER BY c.sortOrder ASC, c.name ASC
        """
    )
    fun observeCollectionsWithCounts(): Flow<List<CollectionWithCount>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: CollectionEntity)

    @Query("DELETE FROM collections WHERE collectionId = :collectionId")
    suspend fun deleteById(collectionId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(crossRef: CollectionItemCrossRef)

    @Query("DELETE FROM collection_items WHERE collectionId = :collectionId AND contentType = :contentType AND itemId = :itemId")
    suspend fun removeItem(collectionId: String, contentType: String, itemId: String)
}

data class CollectionWithCount(
    val collectionId: String,
    val name: String,
    val sortOrder: Int,
    val createdAtEpochMs: Long,
    val itemCount: Int
)

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAtEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<SearchHistoryEntity>>

    @Upsert
    suspend fun upsert(entity: SearchHistoryEntity)

    @Query("SELECT * FROM search_history WHERE normalizedQuery = :normalizedQuery LIMIT 1")
    suspend fun findByNormalized(normalizedQuery: String): SearchHistoryEntity?

    @Query("DELETE FROM search_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}

@Dao
interface QuoteDao {
    @Query("SELECT * FROM quotes ORDER BY createdAtEpochMs DESC")
    fun observeAll(): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE itemId = :itemId ORDER BY chapterIndex ASC, createdAtEpochMs ASC")
    fun observeForItem(itemId: String): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE itemId = :itemId AND normalizedHash = :hash LIMIT 1")
    suspend fun findByHash(itemId: String, hash: String): QuoteEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: QuoteEntity): Long

    @Query("DELETE FROM quotes WHERE quoteId = :quoteId")
    suspend fun deleteById(quoteId: String)
}

@Dao
interface NoteDao {
    @Query("SELECT * FROM reader_notes ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM reader_notes WHERE itemId = :itemId ORDER BY chapterIndex ASC, createdAtEpochMs ASC")
    fun observeForItem(itemId: String): Flow<List<NoteEntity>>

    @Query("SELECT * FROM reader_notes WHERE noteId = :noteId LIMIT 1")
    suspend fun getById(noteId: String): NoteEntity?

    @Upsert
    suspend fun upsert(entity: NoteEntity)

    @Query("UPDATE reader_notes SET noteText = :noteText, updatedAtEpochMs = :updatedAt WHERE noteId = :noteId")
    suspend fun updateText(noteId: String, noteText: String, updatedAt: Long): Int

    @Query("DELETE FROM reader_notes WHERE noteId = :noteId")
    suspend fun deleteById(noteId: String)
}

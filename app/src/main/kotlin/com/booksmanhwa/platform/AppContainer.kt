package com.booksmanhwa.platform

import android.content.Context
import android.os.StatFs
import com.booksmanhwa.platform.core.common.DefaultDispatcherProvider
import com.booksmanhwa.platform.core.common.DispatcherProvider
import com.booksmanhwa.platform.database.BooksManhwaDatabase
import com.booksmanhwa.platform.database.preferences.DataStoreSettingsRepository
import com.booksmanhwa.platform.database.preferences.SettingsRepository
import com.booksmanhwa.platform.database.repository.LibraryRepository
import com.booksmanhwa.platform.database.repository.RoomLibraryRepository
import java.io.File

data class StorageSnapshot(
    val appOfflineBytes: Long,
    val deviceAvailableBytes: Long
)

interface StorageStatsProvider {
    fun readSnapshot(): StorageSnapshot
}

class AndroidStorageStatsProvider(context: Context) : StorageStatsProvider {
    private val appContext: Context = context.applicationContext

    override fun readSnapshot(): StorageSnapshot {
        val offlineDir = File(appContext.filesDir, "offline")
        val appBytes = if (offlineDir.exists()) directorySizeBytes(offlineDir) else 0L
        val availableBytes = runCatching {
            StatFs(appContext.filesDir.absolutePath).availableBytes
        }.getOrDefault(0L)
        return StorageSnapshot(
            appOfflineBytes = appBytes,
            deviceAvailableBytes = availableBytes
        )
    }

    private fun directorySizeBytes(root: File): Long {
        var total = 0L
        root.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }
}

/**
 * Manual constructor-injected dependency container (ADR-009 safe reversible default).
 * Easily replaceable with Hilt or Koin once the owner finalizes DI selection.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val dispatchers: DispatcherProvider = DefaultDispatcherProvider()
    val database: BooksManhwaDatabase = BooksManhwaDatabase.create(appContext)
    val libraryRepository: LibraryRepository = RoomLibraryRepository(database)
    val settingsRepository: SettingsRepository = DataStoreSettingsRepository(appContext)
    val storageStatsProvider: StorageStatsProvider = AndroidStorageStatsProvider(appContext)
}

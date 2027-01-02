package com.booksmanhwa.platform

import android.content.Context
import android.os.StatFs
import com.booksmanhwa.platform.core.common.DefaultDispatcherProvider
import com.booksmanhwa.platform.core.common.DispatcherProvider
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.IanaIpAddressPolicy
import com.booksmanhwa.platform.core.network.SafeHttpClientFactory
import com.booksmanhwa.platform.database.BooksManhwaDatabase
import com.booksmanhwa.platform.database.preferences.DataStoreSettingsRepository
import com.booksmanhwa.platform.database.preferences.SettingsRepository
import com.booksmanhwa.platform.database.repository.LibraryRepository
import com.booksmanhwa.platform.database.repository.RoomLibraryRepository
import com.booksmanhwa.platform.downloads.DownloadScheduler
import com.booksmanhwa.platform.downloads.WorkManagerDownloadScheduler
import com.booksmanhwa.platform.extensions.runtime.BuiltInCatalog
import com.booksmanhwa.platform.extensions.runtime.DeclarativePipelineRuntime
import com.booksmanhwa.platform.extensions.runtime.HostCapabilityBroker
import com.booksmanhwa.platform.reader.epub.ReaderTranslationController
import com.booksmanhwa.platform.repository.OfficialRepositoryConfig
import com.booksmanhwa.platform.repository.RepositorySyncService
import com.booksmanhwa.platform.repository.catalog.DigitalLibraryService
import com.booksmanhwa.platform.repository.catalog.MyMemoryOnlineTranslator
import com.booksmanhwa.platform.translation.AndroidTranslationManager
import okhttp3.OkHttpClient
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
 * Manual constructor-injected dependency container.
 * Wires Room v3 (incl. quotes & notes), DataStore, SSRF-safe OkHttp, Open Knowledge Library,
 * ML Kit offline-first translation controller, official Ed25519 extension repository,
 * dynamic `.bmext` runtime manager, built-in Gutendex fallback source, and WorkManager downloads.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val dispatchers: DispatcherProvider = DefaultDispatcherProvider()
    val database: BooksManhwaDatabase = BooksManhwaDatabase.create(appContext)
    val libraryRepository: LibraryRepository = RoomLibraryRepository(database)
    val settingsRepository: SettingsRepository = DataStoreSettingsRepository(appContext)
    val storageStatsProvider: StorageStatsProvider = AndroidStorageStatsProvider(appContext)

    val safeOkHttpClient: OkHttpClient = SafeHttpClientFactory.createUntrustedClient(
        addressPolicy = IanaIpAddressPolicy
    )
    val httpExecutor: BoundedRedirectExecutor = BoundedRedirectExecutor(
        client = safeOkHttpClient,
        addressPolicy = IanaIpAddressPolicy
    )
    val digitalLibraryService: DigitalLibraryService = DigitalLibraryService(
        httpExecutor = httpExecutor
    )
    val translationController: ReaderTranslationController = AndroidTranslationManager(
        onlineTranslator = MyMemoryOnlineTranslator(httpExecutor)
    )
    val repositorySyncService: RepositorySyncService = RepositorySyncService(
        httpExecutor = httpExecutor,
        officialPinnedPublicKeysBase64 = OfficialRepositoryConfig.PINNED_PUBLIC_KEYS,
        currentAppVersionCode = BuildConfig.VERSION_CODE
    )
    val extensionManager: ExtensionManager = ExtensionManager(
        context = appContext,
        httpExecutor = httpExecutor
    )
    val gutendexRuntime: DeclarativePipelineRuntime = DeclarativePipelineRuntime(
        descriptor = BuiltInCatalog.gutendexDescriptor,
        spec = BuiltInCatalog.gutendexSpec,
        host = HostCapabilityBroker(
            descriptor = BuiltInCatalog.gutendexDescriptor,
            httpExecutor = httpExecutor
        )
    )
    val downloadScheduler: DownloadScheduler = WorkManagerDownloadScheduler(
        context = appContext,
        database = database
    )
}

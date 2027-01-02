package com.booksmanhwa.platform

import android.content.Context
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.ExtensionRecord
import com.booksmanhwa.platform.core.model.ExtensionRuntimeType
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.security.ManifestSchemaValidator
import com.booksmanhwa.platform.core.security.RepositoryExtensionEntry
import com.booksmanhwa.platform.core.security.RepositoryManifest
import com.booksmanhwa.platform.core.security.ValidationResult
import com.booksmanhwa.platform.database.repository.LibraryRepository
import com.booksmanhwa.platform.extensions.api.CURRENT_EXTENSION_API_VERSION
import com.booksmanhwa.platform.extensions.api.ExtensionCapability
import com.booksmanhwa.platform.extensions.api.ExtensionDescriptor
import com.booksmanhwa.platform.extensions.api.ExtensionPermissions
import com.booksmanhwa.platform.extensions.api.ExtensionPlugin
import com.booksmanhwa.platform.extensions.api.RateLimitPolicy
import com.booksmanhwa.platform.extensions.runtime.BuiltInCatalog
import com.booksmanhwa.platform.extensions.runtime.DeclarativePipelineRuntime
import com.booksmanhwa.platform.extensions.runtime.HostCapabilityBroker
import com.booksmanhwa.platform.repository.BundleVerificationResult
import com.booksmanhwa.platform.repository.ExtensionUpdateEvaluation
import com.booksmanhwa.platform.repository.InstalledExtensionState
import com.booksmanhwa.platform.repository.RepositorySyncService
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.charset.StandardCharsets

@Serializable
data class CachedRepositoryCatalog(
    val repoId: String,
    val repoName: String,
    val repoTier: RepositoryTier,
    val publicKeyBase64: String,
    val keyFingerprintSha256: String,
    val extensions: List<RepositoryExtensionEntry>
)

data class DiscoveredExtensionItem(
    val repoId: String,
    val repoName: String,
    val repoTier: RepositoryTier,
    val repoPublicKeyBase64: String,
    val entry: RepositoryExtensionEntry,
    val isCompatible: Boolean = true,
    val isUpdateAvailable: Boolean = false,
    val isRollbackBlocked: Boolean = false,
    val requiresPermissionReview: Boolean = false
)

sealed interface ExtensionInstallResult {
    data class Installed(val record: ExtensionRecord, val plugin: ExtensionPlugin) : ExtensionInstallResult
    data class Failed(val reason: String) : ExtensionInstallResult
}

/**
 * Manages persisted verified repository catalogs, cryptographically verified `.bmext` bundle
 * installation/removal, and dynamic creation of sandboxed [DeclarativePipelineRuntime] plugins.
 *
 * Security invariants:
 * - Zero `.dex` / arbitrary native code loading.
 * - Every `.bmext` archive is verified for size, SHA-256, Ed25519 signature, zip-slip/symlinks,
 *   inner `extension.json` parity, and permission widening before touching `files/extensions/`.
 * - Every loaded plugin receives a [HostCapabilityBroker] restricted strictly to its declared domains.
 */
class ExtensionManager(
    context: Context,
    private val httpExecutor: BoundedRedirectExecutor
) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val catalogsDir = File(appContext.filesDir, "repo-catalogs")
    private val extensionsDir = File(appContext.filesDir, "extensions")

    fun saveVerifiedCatalog(
        repoId: String,
        repoName: String,
        repoTier: RepositoryTier,
        manifest: RepositoryManifest,
        keyFingerprintSha256: String
    ) {
        if (!catalogsDir.exists()) catalogsDir.mkdirs()
        val safeRepoFile = safeFileKey(repoId) + ".json"
        val target = File(catalogsDir, safeRepoFile)
        val temp = File(catalogsDir, "$safeRepoFile.tmp")
        val payload = CachedRepositoryCatalog(
            repoId = repoId,
            repoName = repoName,
            repoTier = repoTier,
            publicKeyBase64 = manifest.signing.publicKeyBase64.trim(),
            keyFingerprintSha256 = keyFingerprintSha256,
            extensions = manifest.extensions
        )
        temp.writeText(json.encodeToString(payload), StandardCharsets.UTF_8)
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    fun removeCatalog(repoId: String) {
        val target = File(catalogsDir, safeFileKey(repoId) + ".json")
        if (target.exists()) target.delete()
    }

    fun loadAllDiscoveredExtensions(
        installed: Map<String, InstalledExtensionState> = emptyMap(),
        syncService: RepositorySyncService? = null
    ): List<DiscoveredExtensionItem> {
        if (!catalogsDir.exists()) return emptyList()
        val out = mutableListOf<DiscoveredExtensionItem>()
        catalogsDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedBy { it.name }
            ?.forEach { file ->
                val cat = runCatching {
                    json.decodeFromString<CachedRepositoryCatalog>(file.readText(StandardCharsets.UTF_8))
                }.getOrNull() ?: return@forEach
                cat.extensions.forEach { entry ->
                    val eval: ExtensionUpdateEvaluation? = syncService?.evaluateExtensionEntry(entry, installed[entry.id])
                    out.add(
                        DiscoveredExtensionItem(
                            repoId = cat.repoId,
                            repoName = cat.repoName,
                            repoTier = cat.repoTier,
                            repoPublicKeyBase64 = cat.publicKeyBase64,
                            entry = entry,
                            isCompatible = eval?.isCompatible ?: (entry.apiVersion == CURRENT_EXTENSION_API_VERSION),
                            isUpdateAvailable = eval?.isUpdateAvailable ?: false,
                            isRollbackBlocked = eval?.isRollbackBlocked ?: false,
                            requiresPermissionReview = eval?.requiresPermissionReview ?: false
                        )
                    )
                }
            }
        return out
    }

    suspend fun installExtension(
        item: DiscoveredExtensionItem,
        syncService: RepositorySyncService,
        libraryRepository: LibraryRepository
    ): ExtensionInstallResult {
        val entry = item.entry
        if (!item.isCompatible) {
            return ExtensionInstallResult.Failed("Extension requires unsupported API v${entry.apiVersion}")
        }
        if (item.isRollbackBlocked) {
            return ExtensionInstallResult.Failed("Downgrade blocked (installed version is newer than v${entry.versionName})")
        }
        if (entry.runtimeType != ExtensionRuntimeType.DECLARATIVE_PIPELINE.name) {
            return ExtensionInstallResult.Failed("Runtime '${entry.runtimeType}' is not enabled in this build")
        }

        val verifyRes = syncService.downloadAndVerifyBundle(entry, item.repoPublicKeyBase64)
        if (verifyRes !is BundleVerificationResult.Verified) {
            return ExtensionInstallResult.Failed((verifyRes as BundleVerificationResult.Rejected).reason)
        }

        val extManifest = verifyRes.manifest
        val pipelineBytes = verifyRes.files[extManifest.entrypoint]
            ?: return ExtensionInstallResult.Failed("Missing pipeline entrypoint '${extManifest.entrypoint}'")
        val pipelineSpec = DeclarativePipelineRuntime.parseSpec(String(pipelineBytes, StandardCharsets.UTF_8))
            .getOrElse { e ->
                return ExtensionInstallResult.Failed("Invalid pipeline configuration: ${e.message}")
            }

        val safeDirName = safeFileKey(extManifest.id)
        val finalDir = File(extensionsDir, safeDirName).canonicalFile
        val stageDir = File(extensionsDir, "$safeDirName.staging").canonicalFile
        val rootCanonical = extensionsDir.canonicalFile
        if (!extensionsDir.exists()) extensionsDir.mkdirs()
        if (!finalDir.path.startsWith(rootCanonical.path + File.separator) ||
            !stageDir.path.startsWith(rootCanonical.path + File.separator)
        ) {
            return ExtensionInstallResult.Failed("Invalid extension install path")
        }

        stageDir.deleteRecursively()
        stageDir.mkdirs()
        try {
            verifyRes.files.forEach { (relPath, bytes) ->
                val outFile = File(stageDir, relPath).canonicalFile
                if (!outFile.path.startsWith(stageDir.path + File.separator)) {
                    throw SecurityException("Archive entry escaped staging directory: $relPath")
                }
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(bytes)
            }
            if (finalDir.exists()) finalDir.deleteRecursively()
            if (!stageDir.renameTo(finalDir)) {
                stageDir.copyRecursively(finalDir, overwrite = true)
                stageDir.deleteRecursively()
            }
        } catch (e: Exception) {
            stageDir.deleteRecursively()
            return ExtensionInstallResult.Failed("Failed to persist verified bundle: ${e.message}")
        }

        val contentTypes = extManifest.contentKinds.mapNotNull { mapKindToContentType(it) }.distinct().ifEmpty { listOf(ContentType.BOOK) }
        val permissions = extManifest.permissions.capabilities + extManifest.permissions.networkDomains.map { "domain:$it" }
        val record = ExtensionRecord(
            extensionId = extManifest.id,
            repoId = item.repoId,
            name = extManifest.name,
            description = extManifest.description ?: entry.summary,
            author = extManifest.author.name,
            versionName = extManifest.versionName,
            versionCode = extManifest.versionCode,
            apiVersion = extManifest.apiVersion,
            runtimeType = ExtensionRuntimeType.DECLARATIVE_PIPELINE,
            supportedTypes = contentTypes,
            supportedLanguages = extManifest.languages,
            requiredPermissions = permissions,
            isEnabled = true,
            autoUpdate = false,
            consecutiveFailures = 0,
            lastError = null,
            installedAtEpochMs = System.currentTimeMillis()
        )
        libraryRepository.upsertExtension(record, verifyRes.sha256Hex, "extensions/$safeDirName")

        val descriptor = buildDescriptor(extManifest, contentTypes.toSet(), item.repoTier == RepositoryTier.OFFICIAL)
        val plugin = DeclarativePipelineRuntime(
            descriptor = descriptor,
            spec = pipelineSpec,
            host = HostCapabilityBroker(descriptor = descriptor, httpExecutor = httpExecutor)
        )
        return ExtensionInstallResult.Installed(record, plugin)
    }

    suspend fun uninstallExtension(extensionId: String, libraryRepository: LibraryRepository) {
        libraryRepository.deleteExtension(extensionId)
        val dir = File(extensionsDir, safeFileKey(extensionId))
        if (dir.exists()) dir.deleteRecursively()
    }

    fun loadPluginForInstalled(record: ExtensionRecord): ExtensionPlugin? {
        val dir = File(extensionsDir, safeFileKey(record.extensionId))
        val manifestFile = File(dir, "extension.json")
        if (!manifestFile.isFile) return null
        val validated = ManifestSchemaValidator.validateExtensionManifest(manifestFile.readText(StandardCharsets.UTF_8))
        if (validated !is ValidationResult.Valid) return null
        val extManifest = validated.value
        val pipelineFile = File(dir, extManifest.entrypoint)
        if (!pipelineFile.isFile) return null
        val spec = DeclarativePipelineRuntime.parseSpec(pipelineFile.readText(StandardCharsets.UTF_8)).getOrNull()
            ?: return null
        val contentTypes = extManifest.contentKinds.mapNotNull { mapKindToContentType(it) }.toSet().ifEmpty { setOf(ContentType.BOOK) }
        val descriptor = buildDescriptor(extManifest, contentTypes, isOfficial = false)
        return DeclarativePipelineRuntime(
            descriptor = descriptor,
            spec = spec,
            host = HostCapabilityBroker(descriptor = descriptor, httpExecutor = httpExecutor)
        )
    }

    fun getInstalledStateMap(records: List<ExtensionRecord>): Map<String, InstalledExtensionState> {
        return records.associate { rec ->
            val caps = rec.requiredPermissions.mapNotNull { p ->
                ExtensionCapability.entries.firstOrNull { it.name == p }
            }.toSet()
            val domains = rec.requiredPermissions
                .filter { it.startsWith("domain:") }
                .map { it.removePrefix("domain:") }
                .toSet()
            rec.extensionId to InstalledExtensionState(
                extensionId = rec.extensionId,
                versionCode = rec.versionCode,
                permissions = ExtensionPermissions(domains, caps)
            )
        }
    }

    fun getAllowedDomainsForExtension(extensionId: String, records: List<ExtensionRecord>): Set<String> {
        if (extensionId == BuiltInCatalog.GUTENDEX_EXTENSION_ID) {
            return BuiltInCatalog.gutendexDescriptor.permissions.networkDomains
        }
        val rec = records.firstOrNull { it.extensionId == extensionId } ?: return emptySet()
        return rec.requiredPermissions
            .filter { it.startsWith("domain:") }
            .map { it.removePrefix("domain:") }
            .toSet()
    }

    private fun buildDescriptor(
        extManifest: com.booksmanhwa.platform.core.security.ExtensionManifest,
        contentTypes: Set<ContentType>,
        isOfficial: Boolean
    ): ExtensionDescriptor {
        val caps = extManifest.permissions.capabilities.mapNotNull { name ->
            ExtensionCapability.entries.firstOrNull { it.name == name }
        }.toSet()
        val direction = ReadingDirection.entries.firstOrNull { it.name == extManifest.defaultReadingDirection }
            ?: ReadingDirection.LTR
        val rl = RateLimitPolicy(
            maxRequestsPerMinute = (extManifest.rateLimit?.maxRequestsPerMinute ?: 30).coerceIn(1, 120),
            maxConcurrentRequests = (extManifest.rateLimit?.maxConcurrentRequests ?: 2).coerceIn(1, 4)
        )
        return ExtensionDescriptor(
            id = extManifest.id,
            name = extManifest.name,
            description = extManifest.description,
            author = extManifest.author.name,
            versionName = extManifest.versionName,
            versionCode = extManifest.versionCode,
            apiVersion = extManifest.apiVersion,
            runtimeType = ExtensionRuntimeType.DECLARATIVE_PIPELINE,
            supportedTypes = contentTypes,
            supportedLanguages = extManifest.languages.toSet(),
            defaultReadingDirection = direction,
            permissions = ExtensionPermissions(
                networkDomains = extManifest.permissions.networkDomains.toSet(),
                capabilities = caps
            ),
            rateLimit = rl,
            isBuiltInOpenAccess = isOfficial
        )
    }

    private fun mapKindToContentType(kind: String): ContentType? = when (kind) {
        "BOOK_TEXT", "BOOK_EPUB", "BOOK_PDF" -> ContentType.BOOK
        "MANGA" -> ContentType.MANGA
        "MANHWA" -> ContentType.MANHWA
        else -> null
    }

    private fun safeFileKey(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(96)
}

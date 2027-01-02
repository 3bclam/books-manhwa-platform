package com.booksmanhwa.platform.repository

import com.booksmanhwa.platform.core.model.RepositoryHealth
import com.booksmanhwa.platform.core.model.RepositoryTier
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.ByteLimits
import com.booksmanhwa.platform.core.network.NetworkRequest
import com.booksmanhwa.platform.core.network.NetworkResult
import com.booksmanhwa.platform.core.security.ArchiveExtractResult
import com.booksmanhwa.platform.core.security.ArchiveLimits
import com.booksmanhwa.platform.core.security.Ed25519SignatureVerifier
import com.booksmanhwa.platform.core.security.ExtensionManifest
import com.booksmanhwa.platform.core.security.ManifestSchemaValidator
import com.booksmanhwa.platform.core.security.RepositoryExtensionEntry
import com.booksmanhwa.platform.core.security.RepositoryManifest
import com.booksmanhwa.platform.core.security.SafeArchiveExtractor
import com.booksmanhwa.platform.core.security.StreamingSha256Digest
import com.booksmanhwa.platform.core.security.ValidationResult
import com.booksmanhwa.platform.extensions.api.CompatibilityChecker
import com.booksmanhwa.platform.extensions.api.ExtensionCapability
import com.booksmanhwa.platform.extensions.api.ExtensionPermissions
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.nio.charset.StandardCharsets

data class InstalledExtensionState(
    val extensionId: String,
    val versionCode: Int,
    val permissions: ExtensionPermissions
)

data class RepositoryTrustState(
    val manifestUrl: String,
    val tier: RepositoryTier,
    val pinnedKeyId: String? = null,
    val pinnedPublicKeyBase64: String? = null,
    val cachedEtag: String? = null
)

data class ExtensionUpdateEvaluation(
    val entry: RepositoryExtensionEntry,
    val isCompatible: Boolean,
    val isUpdateAvailable: Boolean,
    val isRollbackBlocked: Boolean,
    val requiresPermissionReview: Boolean
)

sealed interface RepositorySyncResult {
    data class Verified(
        val manifest: RepositoryManifest,
        val etag: String?,
        val keyFingerprintSha256: String,
        val health: RepositoryHealth,
        val extensionEvaluations: List<ExtensionUpdateEvaluation>
    ) : RepositorySyncResult

    data class PendingTrustConfirmation(
        val manifest: RepositoryManifest,
        val etag: String?,
        val keyFingerprintSha256: String
    ) : RepositorySyncResult

    data class NotModified(
        val etag: String?,
        val health: RepositoryHealth = RepositoryHealth.HEALTHY
    ) : RepositorySyncResult

    data class Failed(
        val health: RepositoryHealth,
        val reason: String
    ) : RepositorySyncResult
}

sealed interface BundleVerificationResult {
    data class Verified(
        val manifest: ExtensionManifest,
        val files: Map<String, ByteArray>,
        val sha256Hex: String
    ) : BundleVerificationResult

    data class Rejected(val reason: String) : BundleVerificationResult
}

/**
 * Fetches, schema-validates, canonicalizes (RFC 8785 JCS), and cryptographically verifies
 * Ed25519 signatures for repository index manifests and `.bmext` extension archives.
 *
 * Security rules:
 * - Official repos MUST verify against [officialPinnedPublicKeysBase64].
 * - External repos with no pinned key yield [RepositorySyncResult.PendingTrustConfirmation] (TOFU);
 *   once pinned, ANY signing key mismatch fails closed with [RepositoryHealth.SIGNATURE_MISMATCH].
 * - Rollbacks (`newVersionCode < installed.versionCode`) and incompatible API versions are blocked.
 * - Permission escalations set `requiresPermissionReview = true` to pause silent auto-updates.
 */
class RepositorySyncService(
    private val httpExecutor: BoundedRedirectExecutor,
    private val officialPinnedPublicKeysBase64: Set<String> = emptySet(),
    private val currentAppVersionCode: Int = 1
) {

    suspend fun syncRepository(
        trustState: RepositoryTrustState,
        installedExtensions: Map<String, InstalledExtensionState> = emptyMap()
    ): RepositorySyncResult {
        val networkRes = httpExecutor.execute(
            NetworkRequest(
                url = trustState.manifestUrl,
                method = "GET",
                ifNoneMatch = trustState.cachedEtag,
                maxResponseBytes = ByteLimits.MANIFEST_MAX_BYTES
            )
        )
        return when (networkRes) {
            is NetworkResult.NotModified -> RepositorySyncResult.NotModified(etag = networkRes.etag ?: trustState.cachedEtag)
            is NetworkResult.Failure -> RepositorySyncResult.Failed(
                health = RepositoryHealth.UNREACHABLE,
                reason = networkRes.message
            )
            is NetworkResult.Success -> {
                if (networkRes.statusCode !in 200..299) {
                    return RepositorySyncResult.Failed(
                        health = RepositoryHealth.UNREACHABLE,
                        reason = "HTTP ${networkRes.statusCode} while fetching repository manifest"
                    )
                }
                val rawJson = String(networkRes.body, StandardCharsets.UTF_8)
                val etag = networkRes.headers.entries
                    .firstOrNull { it.key.equals("ETag", ignoreCase = true) }
                    ?.value?.firstOrNull()
                verifyManifestJson(rawJson, trustState, etag, installedExtensions)
            }
        }
    }

    suspend fun checkHealthEndpoint(healthUrl: String): RepositoryHealth {
        val res = httpExecutor.execute(
            NetworkRequest(
                url = healthUrl,
                method = "GET",
                maxResponseBytes = 64L * 1024L
            )
        )
        return when (res) {
            is NetworkResult.Failure -> RepositoryHealth.UNREACHABLE
            is NetworkResult.NotModified -> RepositoryHealth.HEALTHY
            is NetworkResult.Success -> {
                if (res.statusCode !in 200..299) return RepositoryHealth.DEGRADED
                val body = String(res.body, StandardCharsets.UTF_8)
                val status = runCatching {
                    val obj = Json.parseToJsonElement(body) as? JsonObject
                    (obj?.get("status") as? JsonPrimitive)?.contentOrNull?.lowercase()
                }.getOrNull()
                if (status == "ok" || status == "healthy") RepositoryHealth.HEALTHY else RepositoryHealth.DEGRADED
            }
        }
    }

    suspend fun downloadAndVerifyBundle(
        entry: RepositoryExtensionEntry,
        repositoryPublicKeyBase64: String
    ): BundleVerificationResult {
        val res = httpExecutor.execute(
            NetworkRequest(
                url = entry.packageUrl,
                method = "GET",
                maxResponseBytes = ManifestSchemaValidator.MAX_BUNDLE_BYTES
            )
        )
        return when (res) {
            is NetworkResult.Failure -> BundleVerificationResult.Rejected("Bundle download failed: ${res.message}")
            is NetworkResult.NotModified -> BundleVerificationResult.Rejected("Unexpected HTTP 304 fetching bundle")
            is NetworkResult.Success -> {
                if (res.statusCode !in 200..299) {
                    return BundleVerificationResult.Rejected("HTTP ${res.statusCode} downloading extension bundle")
                }
                verifyExtensionBundle(res.body, entry, repositoryPublicKeyBase64)
            }
        }
    }

    fun verifyManifestJson(
        rawJson: String,
        trustState: RepositoryTrustState,
        etag: String?,
        installedExtensions: Map<String, InstalledExtensionState> = emptyMap()
    ): RepositorySyncResult {
        val schemaRes = ManifestSchemaValidator.validateRepositoryManifest(rawJson)
        if (schemaRes !is ValidationResult.Valid) {
            val msg = (schemaRes as ValidationResult.Invalid).errors.joinToString("; ")
            return RepositorySyncResult.Failed(RepositoryHealth.DEGRADED, "Invalid manifest schema: $msg")
        }
        val manifest = schemaRes.value
        val canonicalBytes = schemaRes.canonicalPayloadBytes
        val manifestPubKey = manifest.signing.publicKeyBase64.trim()
        val fingerprint = Ed25519SignatureVerifier.keyFingerprintSha256(manifestPubKey)
            ?: return RepositorySyncResult.Failed(RepositoryHealth.SIGNATURE_MISMATCH, "Invalid Ed25519 public key")

        val selfValid = Ed25519SignatureVerifier.verify(
            payload = canonicalBytes,
            signatureBase64 = manifest.signature.sigBase64,
            publicKeyBase64 = manifestPubKey
        )
        if (!selfValid) {
            return RepositorySyncResult.Failed(
                RepositoryHealth.SIGNATURE_MISMATCH,
                "Manifest Ed25519 signature verification failed"
            )
        }

        when (trustState.tier) {
            RepositoryTier.OFFICIAL -> {
                if (officialPinnedPublicKeysBase64.isEmpty() || manifestPubKey !in officialPinnedPublicKeysBase64) {
                    return RepositorySyncResult.Failed(
                        RepositoryHealth.SIGNATURE_MISMATCH,
                        "Official repository signing key is not in trusted pinned key set"
                    )
                }
            }
            RepositoryTier.EXTERNAL -> {
                val pinnedKey = trustState.pinnedPublicKeyBase64?.trim()
                if (pinnedKey.isNullOrEmpty()) {
                    return RepositorySyncResult.PendingTrustConfirmation(
                        manifest = manifest,
                        etag = etag,
                        keyFingerprintSha256 = fingerprint
                    )
                }
                if (pinnedKey != manifestPubKey) {
                    return RepositorySyncResult.Failed(
                        RepositoryHealth.SIGNATURE_MISMATCH,
                        "External repository signing key changed (possible MITM or unauthorized rotation)"
                    )
                }
            }
        }

        val repoCompatible = manifest.minAppVersionCode == null || currentAppVersionCode >= manifest.minAppVersionCode!!
        val evals = manifest.extensions.map { entry ->
            evaluateExtensionEntry(entry, installedExtensions[entry.id])
        }
        return RepositorySyncResult.Verified(
            manifest = manifest,
            etag = etag,
            keyFingerprintSha256 = fingerprint,
            health = if (repoCompatible) RepositoryHealth.HEALTHY else RepositoryHealth.INCOMPATIBLE,
            extensionEvaluations = evals
        )
    }

    fun evaluateExtensionEntry(
        entry: RepositoryExtensionEntry,
        installed: InstalledExtensionState?
    ): ExtensionUpdateEvaluation {
        val compatible = CompatibilityChecker.isCompatible(
            apiVersion = entry.apiVersion,
            minAppVersionCode = entry.minAppVersionCode,
            maxAppVersionCode = entry.maxAppVersionCode,
            currentAppVersionCode = currentAppVersionCode
        )
        if (installed == null) {
            return ExtensionUpdateEvaluation(
                entry = entry,
                isCompatible = compatible,
                isUpdateAvailable = false,
                isRollbackBlocked = false,
                requiresPermissionReview = false
            )
        }
        val rollbackBlocked = entry.versionCode < installed.versionCode
        val updateAvailable = entry.versionCode > installed.versionCode && compatible
        val entryCaps = entry.permissions.capabilities.mapNotNull { name ->
            ExtensionCapability.entries.firstOrNull { it.name == name }
        }.toSet()
        val entryPerms = ExtensionPermissions(
            networkDomains = entry.permissions.networkDomains.toSet(),
            capabilities = entryCaps
        )
        val escalated = CompatibilityChecker.hasPermissionEscalation(installed.permissions, entryPerms)
        return ExtensionUpdateEvaluation(
            entry = entry,
            isCompatible = compatible,
            isUpdateAvailable = updateAvailable,
            isRollbackBlocked = rollbackBlocked,
            requiresPermissionReview = escalated
        )
    }

    fun verifyExtensionBundle(
        bundleBytes: ByteArray,
        entry: RepositoryExtensionEntry,
        repositoryPublicKeyBase64: String
    ): BundleVerificationResult {
        if (bundleBytes.isEmpty() || bundleBytes.size.toLong() > ManifestSchemaValidator.MAX_BUNDLE_BYTES) {
            return BundleVerificationResult.Rejected("Bundle size out of allowed bounds")
        }
        if (bundleBytes.size.toLong() != entry.sizeBytes) {
            return BundleVerificationResult.Rejected("Bundle size mismatch (expected ${entry.sizeBytes}, got ${bundleBytes.size})")
        }
        if (!StreamingSha256Digest.matchesSha256(bundleBytes, entry.sha256)) {
            return BundleVerificationResult.Rejected("Bundle SHA-256 digest mismatch")
        }
        val sigOk = Ed25519SignatureVerifier.verify(
            payload = bundleBytes,
            signatureBase64 = entry.bundleSignatureBase64,
            publicKeyBase64 = repositoryPublicKeyBase64
        )
        if (!sigOk) {
            return BundleVerificationResult.Rejected("Bundle Ed25519 signature verification failed")
        }
        val extractRes = SafeArchiveExtractor.extractToMemory(
            zipBytes = bundleBytes,
            limits = ArchiveLimits(
                maxEntries = 128,
                maxEntryBytes = 8L * 1024L * 1024L,
                maxTotalBytes = 32L * 1024L * 1024L
            )
        )
        if (extractRes !is ArchiveExtractResult.Success) {
            val err = extractRes as ArchiveExtractResult.Failure
            return BundleVerificationResult.Rejected("Bundle extraction rejected: ${err.message}")
        }
        val extManifestBytes = extractRes.files["extension.json"]
            ?: return BundleVerificationResult.Rejected("Bundle missing extension.json")
        val extManifestRes = ManifestSchemaValidator.validateExtensionManifest(
            String(extManifestBytes, StandardCharsets.UTF_8)
        )
        if (extManifestRes !is ValidationResult.Valid) {
            val err = (extManifestRes as ValidationResult.Invalid).errors.joinToString("; ")
            return BundleVerificationResult.Rejected("Invalid extension.json: $err")
        }
        val extManifest = extManifestRes.value
        if (extManifest.id != entry.id || extManifest.versionCode != entry.versionCode) {
            return BundleVerificationResult.Rejected("extension.json id/versionCode does not match repository index entry")
        }
        if (extManifest.runtimeType != entry.runtimeType) {
            return BundleVerificationResult.Rejected("extension.json runtimeType does not match repository index entry")
        }
        if (extManifest.entrypoint !in extractRes.files.keys) {
            return BundleVerificationResult.Rejected("Bundle missing declared entrypoint '${extManifest.entrypoint}'")
        }
        val indexCaps = entry.permissions.capabilities.mapNotNull { n ->
            ExtensionCapability.entries.firstOrNull { it.name == n }
        }.toSet()
        val manifestCaps = extManifest.permissions.capabilities.mapNotNull { n ->
            ExtensionCapability.entries.firstOrNull { it.name == n }
        }.toSet()
        val escalated = CompatibilityChecker.hasPermissionEscalation(
            ExtensionPermissions(entry.permissions.networkDomains.toSet(), indexCaps),
            ExtensionPermissions(extManifest.permissions.networkDomains.toSet(), manifestCaps)
        )
        if (escalated) {
            return BundleVerificationResult.Rejected("extension.json declares wider permissions than repository index entry")
        }
        return BundleVerificationResult.Verified(
            manifest = extManifest,
            files = extractRes.files,
            sha256Hex = entry.sha256
        )
    }
}

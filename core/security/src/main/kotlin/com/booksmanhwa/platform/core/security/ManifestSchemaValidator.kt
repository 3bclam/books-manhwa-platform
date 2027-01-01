package com.booksmanhwa.platform.core.security

import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.common.UrlValidationResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

@Serializable
data class RepositoryPublisher(
    val name: String,
    val website: String? = null,
    val contact: String? = null
)

@Serializable
data class RepositorySigningInfo(
    val algorithm: String,
    val keyId: String,
    val publicKeyBase64: String,
    val previousKeyRotationProof: String? = null
)

@Serializable
data class ManifestSignature(
    val algorithm: String,
    val keyId: String,
    val canonicalization: String,
    val sigBase64: String
)

@Serializable
data class ManifestPermissions(
    val networkDomains: List<String>,
    val capabilities: List<String>
)

@Serializable
data class RepositoryExtensionEntry(
    val id: String,
    val name: String,
    val summary: String? = null,
    val versionName: String,
    val versionCode: Int,
    val apiVersion: Int,
    val minAppVersionCode: Int? = null,
    val maxAppVersionCode: Int? = null,
    val runtimeType: String,
    val contentKinds: List<String>,
    val languages: List<String>,
    val nsfw: Boolean = false,
    val deprecated: Boolean = false,
    val iconUrl: String? = null,
    val packageUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val permissions: ManifestPermissions,
    val bundleSignatureBase64: String
)

@Serializable
data class RepositoryManifest(
    val schemaVersion: Int,
    val repositoryId: String,
    val name: String,
    val description: String? = null,
    val publisher: RepositoryPublisher,
    val baseUrl: String,
    val healthEndpoint: String? = null,
    val signing: RepositorySigningInfo,
    val generatedAt: String,
    val minAppVersionCode: Int? = null,
    val extensions: List<RepositoryExtensionEntry>,
    val signature: ManifestSignature
)

@Serializable
data class RateLimitConfig(
    val maxRequestsPerMinute: Int? = null,
    val maxConcurrentRequests: Int? = null
)

@Serializable
data class ExtensionAuthor(
    val name: String,
    val url: String? = null
)

@Serializable
data class ExtensionManifest(
    val manifestVersion: Int,
    val id: String,
    val name: String,
    val description: String? = null,
    val versionName: String,
    val versionCode: Int,
    val apiVersion: Int,
    val minAppVersionCode: Int? = null,
    val maxAppVersionCode: Int? = null,
    val runtimeType: String,
    val entrypoint: String,
    val contentKinds: List<String>,
    val languages: List<String>,
    val supportsSearch: Boolean = true,
    val supportsCatalogFeeds: Boolean = true,
    val supportsLatest: Boolean = true,
    val defaultReadingDirection: String = "LTR",
    val rateLimit: RateLimitConfig? = null,
    val permissions: ManifestPermissions,
    val author: ExtensionAuthor
)

sealed interface ValidationResult<out T> {
    data class Valid<T>(val value: T, val canonicalPayloadBytes: ByteArray) : ValidationResult<T>
    data class Invalid(val errors: List<String>) : ValidationResult<Nothing>
}

/**
 * Strict validator aligned with `official-repository/schemas/repository-manifest.schema.json`
 * and `extension-manifest.schema.json` (additionalProperties=false, HTTPS-only, v1 capabilities).
 */
object ManifestSchemaValidator {
    const val MAX_BUNDLE_BYTES: Long = 10_485_760L

    private val strictJson = Json { ignoreUnknownKeys = false }

    private val repoIdRegex = Regex("^[a-z0-9][a-z0-9._-]{2,63}$")
    private val keyIdRegex = Regex("^[a-zA-Z0-9_-]{8,64}$")
    private val extIdRegex = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*){2,6}$")
    private val semverRegex = Regex("^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)(?:-[0-9A-Za-z.-]+)?$")
    private val langRegex = Regex("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})?$")
    private val sha256Regex = Regex("^[a-f0-9]{64}$")
    private val entrypointRegex = Regex("^[a-zA-Z0-9._/-]+\\.(js|mjs|json)$")
    private val isoDateTimeRegex = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?(Z|[+-]\\d{2}:\\d{2})$")

    private val allowedContentKinds = setOf("BOOK_TEXT", "BOOK_EPUB", "BOOK_PDF", "MANGA", "MANHWA")
    private val allowedRuntimes = setOf("DECLARATIVE_PIPELINE", "QUICKJS_SANDBOX")
    private val allowedCapabilities = setOf("NETWORK_HTTPS", "HTML_PARSE_HOST", "EXTENSION_KV_STORE")
    private val allowedDirections = setOf("LTR", "RTL", "VERTICAL_STRIP")

    private val repoKeys = setOf(
        "schemaVersion", "repositoryId", "name", "description", "publisher",
        "baseUrl", "healthEndpoint", "signing", "generatedAt", "minAppVersionCode",
        "extensions", "signature"
    )
    private val publisherKeys = setOf("name", "website", "contact")
    private val signingKeys = setOf("algorithm", "keyId", "publicKeyBase64", "previousKeyRotationProof")
    private val signatureKeys = setOf("algorithm", "keyId", "canonicalization", "sigBase64")
    private val repoExtKeys = setOf(
        "id", "name", "summary", "versionName", "versionCode", "apiVersion",
        "minAppVersionCode", "maxAppVersionCode", "runtimeType", "contentKinds",
        "languages", "nsfw", "deprecated", "iconUrl", "packageUrl", "sha256",
        "sizeBytes", "permissions", "bundleSignatureBase64"
    )
    private val permissionsKeys = setOf("networkDomains", "capabilities")
    private val extManifestKeys = setOf(
        "manifestVersion", "id", "name", "description", "versionName", "versionCode",
        "apiVersion", "minAppVersionCode", "maxAppVersionCode", "runtimeType",
        "entrypoint", "contentKinds", "languages", "supportsSearch",
        "supportsCatalogFeeds", "supportsLatest", "defaultReadingDirection",
        "rateLimit", "permissions", "author"
    )
    private val rateLimitKeys = setOf("maxRequestsPerMinute", "maxConcurrentRequests")
    private val authorKeys = setOf("name", "url")

    fun validateRepositoryManifest(rawJson: String): ValidationResult<RepositoryManifest> {
        val errors = mutableListOf<String>()
        val rootElement = try {
            strictJson.parseToJsonElement(rawJson)
        } catch (e: Exception) {
            return ValidationResult.Invalid(listOf("Malformed JSON: ${e.message}"))
        }
        val rootObj = rootElement as? JsonObject
            ?: return ValidationResult.Invalid(listOf("Repository manifest root must be a JSON object"))

        checkUnknownKeys(rootObj, repoKeys, "root", errors)
        (rootObj["publisher"] as? JsonObject)?.let { checkUnknownKeys(it, publisherKeys, "publisher", errors) }
        (rootObj["signing"] as? JsonObject)?.let { checkUnknownKeys(it, signingKeys, "signing", errors) }
        (rootObj["signature"] as? JsonObject)?.let { checkUnknownKeys(it, signatureKeys, "signature", errors) }
        (rootObj["extensions"] as? JsonArray)?.forEachIndexed { idx, el ->
            val obj = el as? JsonObject
            if (obj != null) {
                checkUnknownKeys(obj, repoExtKeys, "extensions[$idx]", errors)
                (obj["permissions"] as? JsonObject)?.let {
                    checkUnknownKeys(it, permissionsKeys, "extensions[$idx].permissions", errors)
                }
            }
        }
        if (errors.isNotEmpty()) return ValidationResult.Invalid(errors)

        val manifest = try {
            strictJson.decodeFromString<RepositoryManifest>(rawJson)
        } catch (e: Exception) {
            return ValidationResult.Invalid(listOf("Schema decoding failed: ${e.message}"))
        }

        if (manifest.schemaVersion != 1) errors.add("schemaVersion must be 1")
        if (!repoIdRegex.matches(manifest.repositoryId)) errors.add("Invalid repositoryId format")
        if (manifest.name.length !in 2..80) errors.add("name length must be 2..80")
        manifest.description?.let { if (it.length > 500) errors.add("description exceeds 500 chars") }
        if (manifest.publisher.name.length !in 2..80) errors.add("publisher.name length must be 2..80")
        manifest.publisher.website?.let { validateHttpsUrl(it, "publisher.website", errors) }
        manifest.publisher.contact?.let { if (it.length > 120) errors.add("publisher.contact exceeds 120 chars") }
        validateHttpsUrl(manifest.baseUrl, "baseUrl", errors)
        manifest.healthEndpoint?.let { validateHttpsUrl(it, "healthEndpoint", errors) }
        if (manifest.signing.algorithm != "Ed25519") errors.add("signing.algorithm must be Ed25519")
        if (!keyIdRegex.matches(manifest.signing.keyId)) errors.add("Invalid signing.keyId")
        if (manifest.signing.publicKeyBase64.length !in 40..128 || !Ed25519SignatureVerifier.isValidPublicKeyBase64(manifest.signing.publicKeyBase64)) {
            errors.add("signing.publicKeyBase64 must be a valid Base64-encoded 32-byte Ed25519 public key")
        }
        if (!isoDateTimeRegex.matches(manifest.generatedAt)) errors.add("generatedAt must be ISO-8601 date-time")
        manifest.minAppVersionCode?.let { if (it < 1) errors.add("minAppVersionCode must be >= 1") }
        if (manifest.signature.algorithm != "Ed25519") errors.add("signature.algorithm must be Ed25519")
        if (!keyIdRegex.matches(manifest.signature.keyId)) errors.add("Invalid signature.keyId")
        if (manifest.signature.keyId != manifest.signing.keyId) errors.add("signature.keyId must match signing.keyId")
        if (manifest.signature.canonicalization != "RFC8785-JCS") errors.add("signature.canonicalization must be RFC8785-JCS")
        if (manifest.signature.sigBase64.length < 64) errors.add("signature.sigBase64 too short")

        val seenExtIds = HashSet<String>()
        manifest.extensions.forEachIndexed { idx, ext ->
            val p = "extensions[$idx]"
            if (!extIdRegex.matches(ext.id)) errors.add("$p.id invalid reverse-DNS format")
            if (!seenExtIds.add(ext.id)) errors.add("$p.id duplicate extension id '${ext.id}'")
            if (ext.name.length !in 2..80) errors.add("$p.name length must be 2..80")
            ext.summary?.let { if (it.length > 240) errors.add("$p.summary exceeds 240 chars") }
            if (!semverRegex.matches(ext.versionName)) errors.add("$p.versionName must be semver")
            if (ext.versionCode < 1) errors.add("$p.versionCode must be >= 1")
            if (ext.apiVersion < 1) errors.add("$p.apiVersion must be >= 1")
            ext.minAppVersionCode?.let { if (it < 1) errors.add("$p.minAppVersionCode must be >= 1") }
            ext.maxAppVersionCode?.let { if (it < 1) errors.add("$p.maxAppVersionCode must be >= 1") }
            if (ext.runtimeType !in allowedRuntimes) errors.add("$p.runtimeType unsupported: ${ext.runtimeType}")
            validateUniqueNonEmptyEnumList(ext.contentKinds, allowedContentKinds, "$p.contentKinds", errors)
            validateUniqueLanguages(ext.languages, "$p.languages", errors)
            ext.iconUrl?.let { validateHttpsUrl(it, "$p.iconUrl", errors) }
            validateHttpsUrl(ext.packageUrl, "$p.packageUrl", errors)
            if (!sha256Regex.matches(ext.sha256)) errors.add("$p.sha256 must be 64 lowercase hex chars")
            if (ext.sizeBytes !in 1..MAX_BUNDLE_BYTES) errors.add("$p.sizeBytes must be 1..$MAX_BUNDLE_BYTES")
            validatePermissions(ext.permissions, "$p.permissions", errors)
            if (ext.bundleSignatureBase64.length < 64) errors.add("$p.bundleSignatureBase64 too short")
        }

        if (errors.isNotEmpty()) return ValidationResult.Invalid(errors)
        val canonicalPayload = try {
            JsonCanonicalizer.canonicalizeObjectWithoutKey(rootObj, "signature")
        } catch (e: Exception) {
            return ValidationResult.Invalid(listOf("Canonicalization failed: ${e.message}"))
        }
        return ValidationResult.Valid(manifest, canonicalPayload)
    }

    fun validateExtensionManifest(rawJson: String): ValidationResult<ExtensionManifest> {
        val errors = mutableListOf<String>()
        val rootElement = try {
            strictJson.parseToJsonElement(rawJson)
        } catch (e: Exception) {
            return ValidationResult.Invalid(listOf("Malformed JSON: ${e.message}"))
        }
        val rootObj = rootElement as? JsonObject
            ?: return ValidationResult.Invalid(listOf("Extension manifest root must be a JSON object"))

        checkUnknownKeys(rootObj, extManifestKeys, "root", errors)
        (rootObj["rateLimit"] as? JsonObject)?.let { checkUnknownKeys(it, rateLimitKeys, "rateLimit", errors) }
        (rootObj["permissions"] as? JsonObject)?.let { checkUnknownKeys(it, permissionsKeys, "permissions", errors) }
        (rootObj["author"] as? JsonObject)?.let { checkUnknownKeys(it, authorKeys, "author", errors) }
        if (errors.isNotEmpty()) return ValidationResult.Invalid(errors)

        val manifest = try {
            strictJson.decodeFromString<ExtensionManifest>(rawJson)
        } catch (e: Exception) {
            return ValidationResult.Invalid(listOf("Schema decoding failed: ${e.message}"))
        }

        if (manifest.manifestVersion != 1) errors.add("manifestVersion must be 1")
        if (!extIdRegex.matches(manifest.id)) errors.add("Invalid extension id")
        if (manifest.name.length !in 2..80) errors.add("name length must be 2..80")
        manifest.description?.let { if (it.length > 500) errors.add("description exceeds 500 chars") }
        if (!semverRegex.matches(manifest.versionName)) errors.add("versionName must be semver")
        if (manifest.versionCode < 1) errors.add("versionCode must be >= 1")
        if (manifest.apiVersion < 1) errors.add("apiVersion must be >= 1")
        if (manifest.runtimeType !in allowedRuntimes) errors.add("runtimeType unsupported: ${manifest.runtimeType}")
        if (!entrypointRegex.matches(manifest.entrypoint) ||
            SafeArchiveExtractor.normalizeAndValidateEntryName(manifest.entrypoint) == null
        ) {
            errors.add("Invalid entrypoint path")
        }
        validateUniqueNonEmptyEnumList(manifest.contentKinds, allowedContentKinds, "contentKinds", errors)
        validateUniqueLanguages(manifest.languages, "languages", errors)
        if (manifest.defaultReadingDirection !in allowedDirections) errors.add("Invalid defaultReadingDirection")
        manifest.rateLimit?.let { rl ->
            rl.maxRequestsPerMinute?.let { if (it !in 1..120) errors.add("rateLimit.maxRequestsPerMinute must be 1..120") }
            rl.maxConcurrentRequests?.let { if (it !in 1..4) errors.add("rateLimit.maxConcurrentRequests must be 1..4") }
        }
        validatePermissions(manifest.permissions, "permissions", errors)
        if (manifest.author.name.length !in 2..80) errors.add("author.name length must be 2..80")
        manifest.author.url?.let { validateHttpsUrl(it, "author.url", errors) }

        if (errors.isNotEmpty()) return ValidationResult.Invalid(errors)
        val canonicalPayload = try {
            JsonCanonicalizer.canonicalizeBytes(rootObj)
        } catch (e: Exception) {
            return ValidationResult.Invalid(listOf("Canonicalization failed: ${e.message}"))
        }
        return ValidationResult.Valid(manifest, canonicalPayload)
    }

    private fun checkUnknownKeys(obj: JsonObject, allowed: Set<String>, path: String, errors: MutableList<String>) {
        val extras = obj.keys - allowed
        if (extras.isNotEmpty()) {
            errors.add("Unexpected keys at $path: ${extras.sorted().joinToString(", ")}")
        }
    }

    private fun validateHttpsUrl(url: String, field: String, errors: MutableList<String>) {
        when (val res = InputValidators.validateRepositoryUrl(url)) {
            is UrlValidationResult.Valid -> Unit
            is UrlValidationResult.Invalid -> errors.add("$field invalid: ${res.reason}")
        }
    }

    private fun validateUniqueNonEmptyEnumList(
        values: List<String>,
        allowed: Set<String>,
        field: String,
        errors: MutableList<String>
    ) {
        if (values.isEmpty()) errors.add("$field must not be empty")
        if (values.size != values.toSet().size) errors.add("$field must contain unique items")
        values.filter { it !in allowed }.forEach { errors.add("$field contains unsupported value '$it'") }
    }

    private fun validateUniqueLanguages(values: List<String>, field: String, errors: MutableList<String>) {
        if (values.isEmpty()) errors.add("$field must not be empty")
        if (values.size != values.toSet().size) errors.add("$field must contain unique items")
        values.filter { !langRegex.matches(it) }.forEach { errors.add("$field contains invalid language tag '$it'") }
    }

    private fun validatePermissions(perms: ManifestPermissions, field: String, errors: MutableList<String>) {
        if (perms.networkDomains.size != perms.networkDomains.toSet().size) {
            errors.add("$field.networkDomains must contain unique items")
        }
        perms.networkDomains.forEach { domain ->
            val trimmed = domain.trim().lowercase()
            if (trimmed.length !in 3..253 || trimmed == "*" || trimmed == "*.*") {
                errors.add("$field.networkDomains contains forbidden wildcard or invalid host '$domain'")
            } else if (trimmed.startsWith("*.")) {
                val base = trimmed.removePrefix("*.")
                if (!base.contains('.') || base.startsWith(".") || base.endsWith(".")) {
                    errors.add("$field.networkDomains contains invalid wildcard pattern '$domain'")
                }
            } else if (trimmed.contains('*')) {
                errors.add("$field.networkDomains contains misplaced wildcard '$domain'")
            }
        }
        if (perms.capabilities.size != perms.capabilities.toSet().size) {
            errors.add("$field.capabilities must contain unique items")
        }
        perms.capabilities.filter { it !in allowedCapabilities }.forEach { cap ->
            errors.add("$field.capabilities contains unsupported or deferred capability '$cap'")
        }
    }
}

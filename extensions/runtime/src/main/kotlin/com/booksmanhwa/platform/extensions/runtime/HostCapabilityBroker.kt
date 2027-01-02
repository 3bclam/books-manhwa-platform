package com.booksmanhwa.platform.extensions.runtime

import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.ByteLimits
import com.booksmanhwa.platform.core.network.NetworkErrorCode
import com.booksmanhwa.platform.core.network.NetworkRequest
import com.booksmanhwa.platform.core.network.NetworkResult
import com.booksmanhwa.platform.extensions.api.DomainAllowlist
import com.booksmanhwa.platform.extensions.api.ExtensionCapability
import com.booksmanhwa.platform.extensions.api.ExtensionDescriptor
import com.booksmanhwa.platform.extensions.api.ExtensionError
import com.booksmanhwa.platform.extensions.api.ExtensionErrorCode
import com.booksmanhwa.platform.extensions.api.ExtensionHostContext
import com.booksmanhwa.platform.extensions.api.ExtensionResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jsoup.Jsoup
import java.net.URI
import java.nio.charset.StandardCharsets

interface ExtensionKvStore {
    suspend fun get(extensionId: String, key: String): String?
    suspend fun put(extensionId: String, key: String, value: String): Boolean
}

/**
 * Isolated per-extension in-memory KV store enforcing key/value/total byte quotas.
 */
class BoundedInMemoryKvStore(
    private val maxTotalBytesPerExtension: Int = 256 * 1024,
    private val maxKeyChars: Int = 128,
    private val maxValueBytes: Int = 16 * 1024
) : ExtensionKvStore {
    private val mutex = Mutex()
    private val data = HashMap<String, LinkedHashMap<String, String>>()

    override suspend fun get(extensionId: String, key: String): String? = mutex.withLock {
        data[extensionId]?.get(key)
    }

    override suspend fun put(extensionId: String, key: String, value: String): Boolean = mutex.withLock {
        if (key.isEmpty() || key.length > maxKeyChars) return@withLock false
        val valueBytes = value.toByteArray(StandardCharsets.UTF_8).size
        if (valueBytes > maxValueBytes) return@withLock false
        val bucket = data.getOrPut(extensionId) { LinkedHashMap() }
        val existingBytes = bucket.entries.sumOf { (k, v) ->
            k.toByteArray(StandardCharsets.UTF_8).size + v.toByteArray(StandardCharsets.UTF_8).size
        }
        val oldEntryBytes = bucket[key]?.let { old ->
            key.toByteArray(StandardCharsets.UTF_8).size + old.toByteArray(StandardCharsets.UTF_8).size
        } ?: 0
        val newEntryBytes = key.toByteArray(StandardCharsets.UTF_8).size + valueBytes
        if (existingBytes - oldEntryBytes + newEntryBytes > maxTotalBytesPerExtension) {
            return@withLock false
        }
        bucket[key] = value
        true
    }
}

/**
 * Capability broker mediating every host call from an extension:
 * - Verifies declared [ExtensionCapability] before invoking any network, HTML, or KV action.
 * - Routes HTTPS exclusively through [BoundedRedirectExecutor] with per-hop domain allowlist checks.
 * - Sends an honest, non-spoofed User-Agent header (required by Wikimedia and Archive.org policies).
 * - Enforces the 4 MiB HTML parse cap and safe HTTPS link filtering.
 * - Isolates per-extension KV storage with byte quotas.
 */
class HostCapabilityBroker(
    private val descriptor: ExtensionDescriptor,
    private val httpExecutor: BoundedRedirectExecutor,
    private val kvStore: ExtensionKvStore = BoundedInMemoryKvStore(),
    private val maxApiResponseBytes: Long = ByteLimits.EXTENSION_API_MAX_BYTES,
    private val maxHtmlParseBytes: Long = ByteLimits.HTML_PARSE_MAX_BYTES
) : ExtensionHostContext {

    private val allowlist: DomainAllowlist? =
        if (descriptor.permissions.networkDomains.isEmpty()) null
        else DomainAllowlist(descriptor.permissions.networkDomains)

    override suspend fun httpGet(
        url: String,
        headers: Map<String, String>
    ): ExtensionResult<ByteArray> {
        if (ExtensionCapability.NETWORK_HTTPS !in descriptor.permissions.capabilities) {
            return ExtensionResult.Failure(
                ExtensionError(
                    ExtensionErrorCode.PERMISSION_DENIED,
                    "Extension '${descriptor.id}' does not declare NETWORK_HTTPS capability"
                )
            )
        }
        val domainChecker = allowlist ?: return ExtensionResult.Failure(
            ExtensionError(
                ExtensionErrorCode.DOMAIN_NOT_ALLOWED,
                "Extension '${descriptor.id}' has no allowed networkDomains"
            )
        )
        // Strip ambient credential headers even if a caller tried passing them.
        val filteredHeaders = headers.filterKeys { k ->
            val lower = k.lowercase()
            lower != "cookie" && lower != "cookie2" && lower != "authorization" && lower != "proxy-authorization"
        }.toMutableMap()
        if (filteredHeaders.keys.none { it.equals("user-agent", ignoreCase = true) }) {
            filteredHeaders["User-Agent"] = DEFAULT_USER_AGENT
        }
        val res = httpExecutor.execute(
            NetworkRequest(
                url = url,
                method = "GET",
                headers = filteredHeaders,
                maxResponseBytes = maxApiResponseBytes,
                isDomainAllowed = { host -> domainChecker.isAllowed(host) }
            )
        )
        return when (res) {
            is NetworkResult.Success -> {
                if (res.statusCode in 200..299) {
                    ExtensionResult.Success(res.body)
                } else {
                    ExtensionResult.Failure(
                        ExtensionError(
                            if (res.statusCode == 404) ExtensionErrorCode.NOT_FOUND else ExtensionErrorCode.NETWORK_ERROR,
                            "HTTP ${res.statusCode} from ${res.finalUrl}"
                        )
                    )
                }
            }
            is NetworkResult.NotModified -> ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.NETWORK_ERROR, "Unexpected HTTP 304 without conditional cache")
            )
            is NetworkResult.Failure -> ExtensionResult.Failure(
                ExtensionError(
                    code = if (res.code == NetworkErrorCode.DOMAIN_NOT_ALLOWED) {
                        ExtensionErrorCode.DOMAIN_NOT_ALLOWED
                    } else {
                        ExtensionErrorCode.NETWORK_ERROR
                    },
                    message = res.message,
                    cause = res.cause
                )
            )
        }
    }

    override suspend fun parseHtmlText(rawHtml: String, cssSelector: String): ExtensionResult<List<String>> {
        if (ExtensionCapability.HTML_PARSE_HOST !in descriptor.permissions.capabilities) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.PERMISSION_DENIED, "HTML_PARSE_HOST capability not declared")
            )
        }
        if (rawHtml.toByteArray(StandardCharsets.UTF_8).size.toLong() > maxHtmlParseBytes) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.QUOTA_EXCEEDED, "HTML payload exceeds $maxHtmlParseBytes bytes")
            )
        }
        return try {
            val doc = Jsoup.parse(rawHtml)
            ExtensionResult.Success(doc.select(cssSelector).map { it.text().trim() }.filter { it.isNotEmpty() })
        } catch (e: Exception) {
            ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "HTML parse failed: ${e.message}", e))
        }
    }

    override suspend fun parseHtmlLinks(
        rawHtml: String,
        cssSelector: String,
        baseUrl: String
    ): ExtensionResult<List<String>> {
        if (ExtensionCapability.HTML_PARSE_HOST !in descriptor.permissions.capabilities) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.PERMISSION_DENIED, "HTML_PARSE_HOST capability not declared")
            )
        }
        if (rawHtml.toByteArray(StandardCharsets.UTF_8).size.toLong() > maxHtmlParseBytes) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.QUOTA_EXCEEDED, "HTML payload exceeds $maxHtmlParseBytes bytes")
            )
        }
        return try {
            val doc = Jsoup.parse(rawHtml, baseUrl)
            val links = doc.select(cssSelector).mapNotNull { el ->
                val raw = el.absUrl("href").ifBlank { el.absUrl("src") }.trim()
                if (raw.isEmpty()) return@mapNotNull null
                val scheme = runCatching { URI(raw).scheme?.lowercase() }.getOrNull()
                if (scheme == "https") raw else null
            }
            ExtensionResult.Success(links)
        } catch (e: Exception) {
            ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "HTML link parse failed: ${e.message}", e))
        }
    }

    override suspend fun kvGet(key: String): ExtensionResult<String?> {
        if (ExtensionCapability.EXTENSION_KV_STORE !in descriptor.permissions.capabilities) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.PERMISSION_DENIED, "EXTENSION_KV_STORE capability not declared")
            )
        }
        return ExtensionResult.Success(kvStore.get(descriptor.id, key))
    }

    override suspend fun kvPut(key: String, value: String): ExtensionResult<Unit> {
        if (ExtensionCapability.EXTENSION_KV_STORE !in descriptor.permissions.capabilities) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.PERMISSION_DENIED, "EXTENSION_KV_STORE capability not declared")
            )
        }
        return if (kvStore.put(descriptor.id, key, value)) {
            ExtensionResult.Success(Unit)
        } else {
            ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.QUOTA_EXCEEDED, "Extension KV quota or key/value limit exceeded")
            )
        }
    }

    fun isUrlAllowed(rawUrl: String): Boolean {
        val domainChecker = allowlist ?: return false
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!"https".equals(uri.scheme, ignoreCase = true) || uri.rawUserInfo != null) return false
        val host = uri.host ?: return false
        return domainChecker.isAllowed(host)
    }

    companion object {
        const val DEFAULT_USER_AGENT = "BooksManhwaPlatform/0.2 (+https://github.com/3bclam/books-manhwa-platform)"
    }
}

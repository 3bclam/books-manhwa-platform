package com.booksmanhwa.platform.extensions.api

import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.ExtensionRuntimeType
import com.booksmanhwa.platform.core.model.ReadingDirection
import kotlinx.serialization.Serializable

/**
 * Current host contract version for sandboxed extensions.
 * Pure Kotlin/JVM module: MUST NOT depend on android.*, OkHttp, Room, or filesystem APIs.
 */
const val CURRENT_EXTENSION_API_VERSION: Int = 1

/**
 * Initial v1 capability set. Note: AUTH_USER_COOKIE is intentionally deferred
 * from v1 pending a dedicated credential-isolation design and user consent flow.
 */
@Serializable
enum class ExtensionCapability {
    NETWORK_HTTPS,
    HTML_PARSE_HOST,
    EXTENSION_KV_STORE
}

@Serializable
data class RateLimitPolicy(
    val maxRequestsPerMinute: Int = 30,
    val maxConcurrentRequests: Int = 2
) {
    init {
        require(maxRequestsPerMinute in 1..120) { "maxRequestsPerMinute must be 1..120" }
        require(maxConcurrentRequests in 1..4) { "maxConcurrentRequests must be 1..4" }
    }
}

@Serializable
data class ExtensionPermissions(
    val networkDomains: Set<String>,
    val capabilities: Set<ExtensionCapability>
)

/**
 * Strict per-extension domain allowlist.
 * Accepts exact lowercase hostnames (e.g., `gutendex.com`) or single-subdomain wildcards
 * (e.g., `*.gutenberg.org`) — never bare `*`, never IP literals, never single-label TLDs.
 */
data class DomainAllowlist(val patterns: Set<String>) {
    private val normalizedPatterns: Set<String> = patterns.map { it.trim().lowercase() }.toSet()

    init {
        normalizedPatterns.forEach { pattern ->
            require(isValidPattern(pattern)) { "Invalid allowlist domain pattern: '$pattern'" }
        }
    }

    fun isAllowed(rawHost: String): Boolean {
        val host = rawHost.trim().lowercase().removeSuffix(".")
        if (host.isEmpty() || host.contains('*') || host.contains(':') || host.startsWith("[")) return false
        return normalizedPatterns.any { pattern ->
            if (pattern.startsWith("*.")) {
                val suffix = pattern.removePrefix("*.")
                host.endsWith(".$suffix") && host.length > suffix.length + 1
            } else {
                host == pattern
            }
        }
    }

    companion object {
        private val labelRegex = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")

        fun isValidPattern(pattern: String): Boolean {
            if (pattern.length !in 3..253 || pattern == "*" || pattern == "*.*") return false
            val base = if (pattern.startsWith("*.")) pattern.removePrefix("*.") else pattern
            if (base.contains('*') || base.contains(':') || base.startsWith('[') || base.endsWith('.')) return false
            val labels = base.split('.')
            if (labels.size < 2) return false
            // Reject numeric-only IPv4 literals inside allowlists.
            if (labels.all { it.all { ch -> ch.isDigit() } }) return false
            return labels.all { labelRegex.matches(it) }
        }
    }
}

@Serializable
data class ExtensionDescriptor(
    val id: String,
    val name: String,
    val description: String? = null,
    val author: String,
    val versionName: String,
    val versionCode: Int,
    val apiVersion: Int = CURRENT_EXTENSION_API_VERSION,
    val runtimeType: ExtensionRuntimeType = ExtensionRuntimeType.DECLARATIVE_PIPELINE,
    val supportedTypes: Set<ContentType>,
    val supportedLanguages: Set<String>,
    val defaultReadingDirection: ReadingDirection = ReadingDirection.LTR,
    val permissions: ExtensionPermissions,
    val rateLimit: RateLimitPolicy = RateLimitPolicy(),
    val isBuiltInOpenAccess: Boolean = false
)

object CompatibilityChecker {
    fun isCompatible(
        apiVersion: Int,
        minAppVersionCode: Int? = null,
        maxAppVersionCode: Int? = null,
        currentAppVersionCode: Int
    ): Boolean {
        if (apiVersion != CURRENT_EXTENSION_API_VERSION) return false
        if (minAppVersionCode != null && currentAppVersionCode < minAppVersionCode) return false
        if (maxAppVersionCode != null && currentAppVersionCode > maxAppVersionCode) return false
        return true
    }

    /**
     * Returns true if [updated] requests any domain or capability not already granted in [current].
     * Auto-update MUST pause for explicit user consent whenever this returns true.
     */
    fun hasPermissionEscalation(
        current: ExtensionPermissions,
        updated: ExtensionPermissions
    ): Boolean {
        val addedCaps = updated.capabilities - current.capabilities
        if (addedCaps.isNotEmpty()) return true

        val currentAllowlist = if (current.networkDomains.isEmpty()) null else runCatching {
            DomainAllowlist(current.networkDomains)
        }.getOrNull()
        val currentNormalized = current.networkDomains.map { it.trim().lowercase() }.toSet()
        for (domain in updated.networkDomains) {
            val normalized = domain.trim().lowercase()
            if (normalized in currentNormalized) continue
            if (normalized.startsWith("*.")) return true
            if (currentAllowlist == null || !currentAllowlist.isAllowed(normalized)) {
                return true
            }
        }
        return false
    }
}

@Serializable
data class SearchQuery(
    val query: String,
    val contentType: ContentType? = null,
    val languageTag: String? = null,
    val page: Int = 1
) {
    init {
        require(page >= 1) { "page must be >= 1" }
    }
}

@Serializable
data class SearchResultItem(
    val extensionId: String,
    val externalId: String,
    val contentType: ContentType,
    val title: String,
    val creator: String? = null,
    val summary: String? = null,
    val coverUrl: String? = null,
    val languageTag: String = "en",
    val genres: List<String> = emptyList(),
    val availableFormats: List<BookFormat> = emptyList(),
    val downloadUrl: String? = null,
    val readableHtmlUrl: String? = null,
    val readableTextUrl: String? = null,
    val sourcePageUrl: String? = null
)

@Serializable
data class SearchPage(
    val items: List<SearchResultItem>,
    val hasNextPage: Boolean = false
)

@Serializable
data class WorkDetails(
    val extensionId: String,
    val externalId: String,
    val contentType: ContentType,
    val title: String,
    val creator: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val languageTag: String = "en",
    val genres: List<String> = emptyList(),
    val availableFormats: List<BookFormat> = emptyList(),
    val chapters: List<ChapterSummary> = emptyList(),
    val sourcePageUrl: String? = null
)

@Serializable
data class ChapterSummary(
    val externalId: String,
    val title: String,
    val chapterNumber: Float? = null,
    val languageTag: String? = null,
    val sourceUrl: String? = null,
    val format: BookFormat? = null,
    val downloadPermitted: Boolean = true
)

sealed interface ChapterPayload {
    data class ImagePageList(
        val pageUrls: List<String>,
        val defaultDirection: ReadingDirection = ReadingDirection.VERTICAL_STRIP
    ) : ChapterPayload

    data class TextDocument(
        val title: String,
        val sanitizedHtml: String,
        val plainText: String,
        val languageTag: String = "en"
    ) : ChapterPayload

    data class BinaryAssetDescriptor(
        val format: BookFormat,
        val downloadUrl: String,
        val suggestedFileName: String,
        val expectedSha256: String? = null
    ) : ChapterPayload
}

enum class ExtensionErrorCode {
    PERMISSION_DENIED,
    DOMAIN_NOT_ALLOWED,
    NETWORK_ERROR,
    PARSE_ERROR,
    NOT_FOUND,
    UNSUPPORTED_OPERATION,
    INVALID_INPUT,
    QUOTA_EXCEEDED
}

data class ExtensionError(
    val code: ExtensionErrorCode,
    val message: String,
    val cause: Throwable? = null
)

sealed interface ExtensionResult<out T> {
    data class Success<T>(val data: T) : ExtensionResult<T>
    data class Failure(val error: ExtensionError) : ExtensionResult<Nothing>
}

interface ExtensionHostContext {
    suspend fun httpGet(url: String, headers: Map<String, String> = emptyMap()): ExtensionResult<ByteArray>
    suspend fun parseHtmlText(rawHtml: String, cssSelector: String): ExtensionResult<List<String>>
    suspend fun parseHtmlLinks(rawHtml: String, cssSelector: String, baseUrl: String): ExtensionResult<List<String>>
    suspend fun kvGet(key: String): ExtensionResult<String?>
    suspend fun kvPut(key: String, value: String): ExtensionResult<Unit>
}

interface ExtensionPlugin {
    val descriptor: ExtensionDescriptor
    suspend fun search(query: SearchQuery): ExtensionResult<SearchPage>
    suspend fun getDetails(externalId: String): ExtensionResult<WorkDetails>
    suspend fun getChapterPayload(externalId: String, chapterId: String): ExtensionResult<ChapterPayload>
}

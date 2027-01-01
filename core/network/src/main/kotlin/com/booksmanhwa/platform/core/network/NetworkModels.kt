package com.booksmanhwa.platform.core.network

/**
 * Canonical HTTP origin used to isolate credentials across redirects.
 * Any change in scheme, host, or effective port constitutes a cross-origin hop.
 */
data class NetworkOrigin(
    val scheme: String,
    val host: String,
    val port: Int
) {
    companion object {
        fun of(scheme: String, host: String, port: Int): NetworkOrigin =
            NetworkOrigin(
                scheme = scheme.lowercase(),
                host = host.lowercase(),
                port = port
            )
    }
}

object ByteLimits {
    const val MANIFEST_MAX_BYTES: Long = 5L * 1024L * 1024L
    const val EXTENSION_BUNDLE_MAX_BYTES: Long = 10L * 1024L * 1024L
    const val EXTENSION_API_MAX_BYTES: Long = 8L * 1024L * 1024L
    const val HTML_PARSE_MAX_BYTES: Long = 4L * 1024L * 1024L
}

enum class NetworkErrorCode {
    HTTPS_REQUIRED,
    USERINFO_FORBIDDEN,
    INVALID_URL,
    BLOCKED_ADDRESS,
    DNS_FAILURE,
    DOMAIN_NOT_ALLOWED,
    TOO_MANY_REDIRECTS,
    INVALID_REDIRECT,
    RESPONSE_TOO_LARGE,
    IO_FAILURE
}

sealed interface NetworkResult {
    data class Success(
        val statusCode: Int,
        val finalUrl: String,
        val body: ByteArray,
        val headers: Map<String, List<String>>,
        val redirectCount: Int
    ) : NetworkResult

    data class NotModified(
        val finalUrl: String,
        val etag: String?,
        val redirectCount: Int
    ) : NetworkResult

    data class Failure(
        val code: NetworkErrorCode,
        val message: String,
        val cause: Throwable? = null
    ) : NetworkResult
}

data class NetworkRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val contentType: String? = null,
    val ifNoneMatch: String? = null,
    val maxResponseBytes: Long = ByteLimits.EXTENSION_API_MAX_BYTES,
    val maxRedirects: Int = DEFAULT_MAX_REDIRECTS,
    val isDomainAllowed: ((String) -> Boolean)? = null
) {
    init {
        require(maxResponseBytes > 0L) { "maxResponseBytes must be positive" }
        require(maxRedirects in 0..10) { "maxRedirects must be between 0 and 10" }
    }

    companion object {
        const val DEFAULT_MAX_REDIRECTS: Int = 5
    }
}

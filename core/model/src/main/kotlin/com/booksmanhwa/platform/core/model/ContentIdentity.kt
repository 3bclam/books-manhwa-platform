package com.booksmanhwa.platform.core.model

import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

enum class AppErrorCode {
    COLLECTION_NAME_TOO_SHORT,
    COLLECTION_DUPLICATE,
    REPO_NAME_TOO_SHORT,
    REPO_DUPLICATE,
    REPO_HAS_EXTENSIONS,
    URL_EMPTY,
    URL_MALFORMED,
    URL_HTTPS_REQUIRED,
    URL_USERINFO_FORBIDDEN,
    URL_MISSING_HOST,
    URL_INVALID_PORT,
    URL_BLOCKED_HOST,
    NOT_FOUND,
    STORAGE_ERROR,
    UNKNOWN_ERROR
}

sealed interface AppError {
    val code: AppErrorCode?

    data class Validation(val reason: String, override val code: AppErrorCode? = null) : AppError
    data class NotFound(val entity: String, override val code: AppErrorCode? = AppErrorCode.NOT_FOUND) : AppError
    data class Conflict(val reason: String, override val code: AppErrorCode? = null) : AppError
    data class Network(val message: String, val codeInt: Int? = null, override val code: AppErrorCode? = null) : AppError
    data class Security(val reason: String, override val code: AppErrorCode? = null) : AppError
    data class Storage(val reason: String, override val code: AppErrorCode? = AppErrorCode.STORAGE_ERROR) : AppError
    data class Unknown(val message: String, override val code: AppErrorCode? = AppErrorCode.UNKNOWN_ERROR) : AppError
}

sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>
}

object ContentIdentity {
    private val digestHexChars = "0123456789abcdef".toCharArray()

    /**
     * Generates a deterministic identifier scoped by content type, source ID, and external ID.
     * Deliberately excludes titles so distinct books or series sharing a title never collide.
     */
    fun computeStableItemId(
        contentType: ContentType,
        sourceId: String,
        externalId: String
    ): String {
        require(sourceId.isNotBlank()) { "sourceId must not be blank" }
        require(externalId.isNotBlank()) { "externalId must not be blank" }
        val canonical = "${contentType.name}|${sourceId.trim()}|${externalId.trim()}"
        return sha256Hex(canonical)
    }

    /**
     * Computes a deterministic repository identifier preserving RFC 3986 path/query case.
     * Only the scheme and host are lowercased; default ports (:443 for https, :80 for http)
     * and trailing slashes on the path are normalized.
     */
    fun computeStableRepoId(manifestUrl: String): String {
        val trimmed = manifestUrl.trim()
        require(trimmed.isNotBlank()) { "manifestUrl must not be blank" }
        val normalized = try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            if (scheme != null && host != null) {
                val port = uri.port
                val defaultPort = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
                val portPart = if (port == -1 || defaultPort) "" else ":$port"
                val pathPart = (uri.rawPath ?: "").trimEnd('/')
                val queryPart = uri.rawQuery?.let { "?$it" } ?: ""
                "$scheme://$host$portPart$pathPart$queryPart"
            } else {
                trimmed.trimEnd('/')
            }
        } catch (_: Exception) {
            trimmed.trimEnd('/')
        }
        return "repo_${sha256Hex(normalized).take(20)}"
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = digestHexChars[v ushr 4]
            out[i * 2 + 1] = digestHexChars[v and 0x0F]
        }
        return String(out)
    }
}

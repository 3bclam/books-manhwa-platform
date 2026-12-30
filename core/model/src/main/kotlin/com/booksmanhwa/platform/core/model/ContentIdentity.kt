package com.booksmanhwa.platform.core.model

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

sealed interface AppError {
    data class Validation(val reason: String) : AppError
    data class NotFound(val entity: String) : AppError
    data class Conflict(val reason: String) : AppError
    data class Network(val message: String, val code: Int? = null) : AppError
    data class Security(val reason: String) : AppError
    data class Storage(val reason: String) : AppError
    data class Unknown(val message: String) : AppError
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

    fun computeStableRepoId(manifestUrl: String): String {
        val normalized = manifestUrl.trim().lowercase().trimEnd('/')
        require(normalized.isNotBlank()) { "manifestUrl must not be blank" }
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

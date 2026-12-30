package com.booksmanhwa.platform.core.common

import java.net.URI

sealed interface UrlValidationResult {
    data class Valid(val normalizedUrl: String, val host: String) : UrlValidationResult
    data class Invalid(val reason: String) : UrlValidationResult
}

object InputValidators {
    private val illegalFileChars = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
    private val multiUnderscore = Regex("_+")

    /**
     * Validates user-supplied repository manifest URLs.
     * Enforces HTTPS, forbids embedded userinfo credentials, and rejects literal private/loopback hosts.
     */
    fun validateRepositoryUrl(rawUrl: String): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return UrlValidationResult.Invalid("URL must not be empty")
        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return UrlValidationResult.Invalid("Malformed URL syntax")
        }
        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            return UrlValidationResult.Invalid("Repository URL must use HTTPS")
        }
        if (uri.rawUserInfo != null) {
            return UrlValidationResult.Invalid("Credentials inside URLs are not allowed")
        }
        val host = uri.host?.lowercase()
            ?: return UrlValidationResult.Invalid("URL is missing a valid hostname")
        if (isBlockedLiteralHost(host)) {
            return UrlValidationResult.Invalid("Local or private hostnames are blocked")
        }
        return UrlValidationResult.Valid(normalizedUrl = trimmed.trimEnd('/'), host = host)
    }

    private fun isBlockedLiteralHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost") || host == "0.0.0.0") return true
        val strippedIpv6 = host.removePrefix("[").removeSuffix("]")
        if (strippedIpv6.contains(':')) {
            if (strippedIpv6 == "::1" || strippedIpv6 == "::" ||
                strippedIpv6.startsWith("fe80:") ||
                strippedIpv6.startsWith("fc") || strippedIpv6.startsWith("fd")
            ) {
                return true
            }
            if (strippedIpv6.startsWith("::ffff:")) {
                val mappedIpv4 = strippedIpv6.removePrefix("::ffff:")
                if (isBlockedIpv4Literal(mappedIpv4)) return true
            }
            return false
        }
        return isBlockedIpv4Literal(host)
    }

    private fun isBlockedIpv4Literal(host: String): Boolean {
        val octets = host.split('.')
        if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
            val a = octets[0].toInt()
            val b = octets[1].toInt()
            if (a == 127 || a == 10 || a == 0) return true
            if (a == 169 && b == 254) return true
            if (a == 172 && b in 16..31) return true
            if (a == 192 && b == 168) return true
            if (a == 100 && b in 64..127) return true
        }
        return false
    }

    fun sanitizeFileName(rawName: String, maxLength: Int = 96): String {
        val noTraversal = rawName.replace("..", "")
        val replaced = illegalFileChars.replace(noTraversal, "_")
        val collapsed = multiUnderscore.replace(replaced, "_").trim(' ', '.', '_')
        val fallback = collapsed.ifEmpty { "file" }
        return fallback.take(maxLength)
    }
}

package com.booksmanhwa.platform.core.common

import java.net.URI

enum class UrlErrorCode {
    EMPTY,
    MALFORMED,
    HTTPS_REQUIRED,
    USERINFO_FORBIDDEN,
    MISSING_HOST,
    INVALID_PORT,
    BLOCKED_HOST
}

sealed interface UrlValidationResult {
    data class Valid(val normalizedUrl: String, val host: String) : UrlValidationResult
    data class Invalid(
        val reason: String,
        val code: UrlErrorCode = UrlErrorCode.MALFORMED
    ) : UrlValidationResult
}

object InputValidators {
    private val illegalFileChars = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]")
    private val multiUnderscore = Regex("_+")
    private val numericLabelRegex = Regex("^(0[xX][0-9a-fA-F]+|[0-9]+)$")

    /**
     * Performs **syntax-only** validation of user-supplied repository manifest URLs.
     *
     * SECURITY NOTICE: This validator does NOT provide complete SSRF protection.
     * It performs NO DNS resolution, NO redirect revalidation, and NO HTTP cookie/auth isolation.
     * Phase 2 network clients MUST additionally resolve and verify all returned IPs against the
     * IANA Special-Purpose Address Registries before connecting, disable automatic redirects and
     * revalidate every redirect hop (stripping Cookie/Authorization headers on origin changes),
     * and use CookieJar.NO_COOKIES with authenticators disabled.
     */
    fun validateRepositoryUrl(rawUrl: String): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("URL must not be empty", UrlErrorCode.EMPTY)
        }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return UrlValidationResult.Invalid("Malformed URL syntax", UrlErrorCode.MALFORMED)
        }
        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            return UrlValidationResult.Invalid("Repository URL must use HTTPS", UrlErrorCode.HTTPS_REQUIRED)
        }
        if (uri.rawUserInfo != null) {
            return UrlValidationResult.Invalid(
                "Credentials inside URLs are not allowed",
                UrlErrorCode.USERINFO_FORBIDDEN
            )
        }
        val authority = uri.rawAuthority
            ?: return UrlValidationResult.Invalid("URL is missing a valid hostname", UrlErrorCode.MISSING_HOST)
        val parsedAuthority = parseAuthority(authority)
            ?: return UrlValidationResult.Invalid("Malformed URL authority or port", UrlErrorCode.INVALID_PORT)
        val host = parsedAuthority.host.lowercase()
        val port = parsedAuthority.port
        if (port != null && port !in 1..65535) {
            return UrlValidationResult.Invalid("URL port is out of valid range (1-65535)", UrlErrorCode.INVALID_PORT)
        }
        if (host.isEmpty() || host.endsWith(".")) {
            return UrlValidationResult.Invalid("Local, trailing-dot, or invalid hostnames are blocked", UrlErrorCode.BLOCKED_HOST)
        }
        if (isBlockedLiteralHost(host)) {
            return UrlValidationResult.Invalid("Local or non-public hostnames are blocked", UrlErrorCode.BLOCKED_HOST)
        }

        val normalizedPort = if (port == null || port == 443) "" else ":$port"
        val normalizedHost = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        val normalizedPath = (uri.rawPath ?: "").trimEnd('/')
        val normalizedQuery = uri.rawQuery?.let { "?$it" } ?: ""
        val normalizedUrl = "https://$normalizedHost$normalizedPort$normalizedPath$normalizedQuery"
        return UrlValidationResult.Valid(normalizedUrl = normalizedUrl, host = normalizedHost)
    }

    private data class ParsedAuthority(val host: String, val port: Int?)

    private fun parseAuthority(rawAuthority: String): ParsedAuthority? {
        if (rawAuthority.isEmpty() || rawAuthority.contains('@')) return null
        if (rawAuthority.startsWith("[")) {
            val closeIdx = rawAuthority.indexOf(']')
            if (closeIdx <= 1) return null
            val host = rawAuthority.substring(0, closeIdx + 1)
            val rest = rawAuthority.substring(closeIdx + 1)
            if (rest.isEmpty()) return ParsedAuthority(host, null)
            if (!rest.startsWith(":")) return null
            val portStr = rest.substring(1)
            if (portStr.isEmpty() || !portStr.all { it.isDigit() }) return null
            val port = portStr.toIntOrNull() ?: return null
            return ParsedAuthority(host, port)
        }
        val colonIdx = rawAuthority.indexOf(':')
        if (colonIdx == -1) return ParsedAuthority(rawAuthority, null)
        // More than one colon without brackets is invalid in URI authority.
        if (rawAuthority.indexOf(':', colonIdx + 1) != -1) return null
        val host = rawAuthority.substring(0, colonIdx)
        val portStr = rawAuthority.substring(colonIdx + 1)
        if (host.isEmpty() || portStr.isEmpty() || !portStr.all { it.isDigit() }) return null
        val port = portStr.toIntOrNull() ?: return null
        return ParsedAuthority(host, port)
    }

    private fun isBlockedLiteralHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost")) return true
        val unbracketed = host.removePrefix("[").removeSuffix("]")
        if (host.startsWith("[") || host.endsWith("]") || unbracketed.contains(':')) {
            // Zone IDs (e.g. fe80::1%eth0) are non-global/ambiguous and always rejected.
            if (unbracketed.contains('%')) return true
            val bytes = parseIpv6Bytes(unbracketed) ?: return true
            return !isGloballyRoutableIpv6(bytes)
        }
        return isBlockedOrNonCanonicalIpv4(host)
    }

    /**
     * Rejects non-canonical numeric IPv4 encodings (decimal, hex, octal, shortened 2/3-part forms)
     * and all non-global IPv4 ranges per the IANA IPv4 Special-Purpose Address Registry.
     */
    private fun isBlockedOrNonCanonicalIpv4(host: String): Boolean {
        val labels = host.split('.')
        if (labels.any { it.isEmpty() }) return true
        // All-numeric labels (including 0x hex) represent numeric IPv4 forms (POSIX inet_aton).
        val looksNumericIpv4 = labels.all { numericLabelRegex.matches(it) }
        if (!looksNumericIpv4) return false

        // Reject shortened (1/2/3-part), hex (0x...), or leading-zero octal-ambiguous encodings.
        if (labels.size != 4) return true
        if (labels.any { it.startsWith("0x", ignoreCase = true) || (it.length > 1 && it.startsWith("0")) }) {
            return true
        }
        val octets = labels.map { it.toIntOrNull() ?: return true }
        if (octets.any { it !in 0..255 }) return true
        return isSpecialPurposeIpv4(octets[0], octets[1], octets[2], octets[3])
    }

    private fun isSpecialPurposeIpv4(a: Int, b: Int, c: Int, d: Int): Boolean {
        if (a == 0) return true                                  // 0.0.0.0/8 "This network"
        if (a == 10) return true                                 // 10.0.0.0/8 Private-Use
        if (a == 100 && b in 64..127) return true                // 100.64.0.0/10 Shared (CGNAT)
        if (a == 127) return true                                // 127.0.0.0/8 Loopback
        if (a == 169 && b == 254) return true                    // 169.254.0.0/16 Link-Local
        if (a == 172 && b in 16..31) return true                 // 172.16.0.0/12 Private-Use
        if (a == 192 && b == 0 && c == 0) return true            // 192.0.0.0/24 IETF Protocol
        if (a == 192 && b == 0 && c == 2) return true            // 192.0.2.0/24 TEST-NET-1
        if (a == 192 && b == 88 && c == 99) return true          // 192.88.99.0/24 6to4 Relay Anycast
        if (a == 192 && b == 168) return true                    // 192.168.0.0/16 Private-Use
        if (a == 198 && b in 18..19) return true                 // 198.18.0.0/15 Benchmarking
        if (a == 198 && b == 51 && c == 100) return true         // 198.51.100.0/24 TEST-NET-2
        if (a == 203 && b == 0 && c == 113) return true          // 203.0.113.0/24 TEST-NET-3
        if (a in 224..239) return true                           // 224.0.0.0/4 Multicast
        if (a >= 240) return true                                // 240.0.0.0/4 Reserved & 255.255.255.255
        if (a == 255 && b == 255 && c == 255 && d == 255) return true
        return false
    }

    private data class Ipv6Prefix(val prefix: ByteArray, val prefixLength: Int) {
        fun matches(address: ByteArray): Boolean {
            if (address.size != 16) return false
            val fullBytes = prefixLength / 8
            for (i in 0 until fullBytes) {
                if (address[i] != prefix[i]) return false
            }
            val remainingBits = prefixLength % 8
            if (remainingBits != 0) {
                val mask = (0xFF shl (8 - remainingBits)) and 0xFF
                if ((address[fullBytes].toInt() and mask) != (prefix[fullBytes].toInt() and mask)) {
                    return false
                }
            }
            return true
        }
    }

    private fun ipv6Prefix(cidrLiteral: String, prefixLength: Int): Ipv6Prefix =
        Ipv6Prefix(requireNotNull(parseIpv6Bytes(cidrLiteral)) { "Invalid IPv6 prefix: $cidrLiteral" }, prefixLength)

    // Authoritative reference: IANA IPv6 Special-Purpose Address Registry (updated 2025-10-09),
    // https://www.iana.org/assignments/iana-ipv6-special-registry
    private val ipv6GlobalUnicast by lazy { ipv6Prefix("2000::", 3) }
    private val ipv6IetfProtocolAssignments by lazy { ipv6Prefix("2001::", 23) }
    private val ipv6IetfGloballyReachableExceptions by lazy {
        listOf(
            ipv6Prefix("2001:1::1", 128),      // Port Control Protocol Anycast (RFC 7723)
            ipv6Prefix("2001:1::2", 128),      // TURN Anycast (RFC 8155)
            ipv6Prefix("2001:1::3", 128),      // DNS-SD SRP Anycast (RFC 9665)
            ipv6Prefix("2001:3::", 32),        // AMT (RFC 7450)
            ipv6Prefix("2001:4:112::", 48),    // AS112-v6 (RFC 7535)
            ipv6Prefix("2001:20::", 28),       // ORCHIDv2 (RFC 7343)
            ipv6Prefix("2001:30::", 28)        // DRIP DETs (RFC 9374)
        )
    }
    private val ipv6BlockedGlobalUnicastPrefixes by lazy {
        listOf(
            ipv6Prefix("2001:db8::", 32),      // Documentation (RFC 3849) — Globally Reachable: False
            ipv6Prefix("2002::", 16),          // 6to4 (RFC 3056) — Globally Reachable: N/A
            ipv6Prefix("3fff::", 20)           // Documentation (RFC 9637) — Globally Reachable: False
        )
    }

    /**
     * Default-deny IPv6 reachability policy based on the official IANA IPv6 Special-Purpose
     * Address Registry (updated 2025-10-09):
     * 1. Requires Global Unicast (2000::/3). Everything outside 2000::/3 is denied by default,
     *    including ::/128, ::1/128, ::/96, ::ffff:0:0/96 (all IPv4-mapped forms), 64:ff9b::/96
     *    (intentionally denied despite IANA Globally Reachable=True due to embedded IPv4 SSRF risk),
     *    64:ff9b:1::/48, 100::/64, 100:0:0:1::/64 (RFC 9780), 5f00::/16 (RFC 9602), fc00::/7,
     *    fe80::/10, fec0::/10, and ff00::/8.
     * 2. Within 2000::/3, denies non-globally-reachable special-purpose prefixes:
     *    2001:db8::/32, 2002::/16, and 3fff::/20 (RFC 9637).
     * 3. Within 2001::/23 (IETF Protocol Assignments, Globally Reachable: False unless allowed by a
     *    more-specific allocation), applies default-deny and permits ONLY allocations explicitly
     *    marked Globally Reachable=True by IANA (2001:1::1/128, 2001:1::2/128, 2001:1::3/128,
     *    2001:3::/32, 2001:4:112::/48, 2001:20::/28, 2001:30::/28). Teredo (2001::/32),
     *    Benchmarking (2001:2::/48), deprecated ORCHID (2001:10::/28), and unallocated space
     *    in 2001::/23 remain denied.
     */
    private fun isGloballyRoutableIpv6(bytes: ByteArray): Boolean {
        if (!ipv6GlobalUnicast.matches(bytes)) return false
        if (ipv6BlockedGlobalUnicastPrefixes.any { it.matches(bytes) }) return false
        if (ipv6IetfProtocolAssignments.matches(bytes)) {
            return ipv6IetfGloballyReachableExceptions.any { it.matches(bytes) }
        }
        return true
    }

    /**
     * Pure-Kotlin RFC 4291 IPv6 literal parser (performs zero DNS resolution).
     * Supports compressed `::`, expanded hex groups, and embedded dotted-quad IPv4 tails.
     */
    private fun parseIpv6Bytes(input: String): ByteArray? {
        if (input.isEmpty()) return null
        val doubleColonSplit = input.split("::")
        if (doubleColonSplit.size > 2) return null

        val leftGroups = if (doubleColonSplit[0].isEmpty()) emptyList() else parseIpv6Side(doubleColonSplit[0], allowIpv4Tail = doubleColonSplit.size == 1) ?: return null
        val rightGroups = if (doubleColonSplit.size == 2 && doubleColonSplit[1].isNotEmpty()) {
            parseIpv6Side(doubleColonSplit[1], allowIpv4Tail = true) ?: return null
        } else {
            emptyList()
        }

        val allGroups = if (doubleColonSplit.size == 2) {
            val missing = 8 - (leftGroups.size + rightGroups.size)
            if (missing < 1) return null
            leftGroups + List(missing) { 0 } + rightGroups
        } else {
            if (leftGroups.size != 8) return null
            leftGroups
        }

        val out = ByteArray(16)
        for (i in 0 until 8) {
            out[i * 2] = ((allGroups[i] ushr 8) and 0xFF).toByte()
            out[i * 2 + 1] = (allGroups[i] and 0xFF).toByte()
        }
        return out
    }

    private fun parseIpv6Side(side: String, allowIpv4Tail: Boolean): List<Int>? {
        val parts = side.split(':')
        val groups = ArrayList<Int>(parts.size + 1)
        for (i in parts.indices) {
            val part = parts[i]
            if (part.isEmpty()) return null
            if (part.contains('.')) {
                if (!allowIpv4Tail || i != parts.lastIndex) return null
                val octets = part.split('.')
                if (octets.size != 4) return null
                val nums = octets.map { o ->
                    if (o.isEmpty() || !o.all { it.isDigit() }) return null
                    if (o.length > 1 && o.startsWith("0")) return null
                    val v = o.toIntOrNull() ?: return null
                    if (v !in 0..255) return null
                    v
                }
                groups.add((nums[0] shl 8) or nums[1])
                groups.add((nums[2] shl 8) or nums[3])
            } else {
                if (part.length > 4 || !part.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                    return null
                }
                groups.add(part.toInt(16))
            }
        }
        return groups
    }

    fun sanitizeFileName(rawName: String, maxLength: Int = 96): String {
        val noTraversal = rawName.replace("..", "")
        val replaced = illegalFileChars.replace(noTraversal, "_")
        val collapsed = multiUnderscore.replace(replaced, "_").trim(' ', '.', '_')
        val fallback = collapsed.ifEmpty { "file" }
        return fallback.take(maxLength)
    }
}

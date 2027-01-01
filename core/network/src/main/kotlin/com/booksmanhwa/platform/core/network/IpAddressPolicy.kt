package com.booksmanhwa.platform.core.network

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

interface AddressPolicy {
    fun isGloballyRoutable(address: InetAddress): Boolean
    fun isBlockedLiteralHost(host: String): Boolean
}

/**
 * Fail-closed default-deny IP reachability policy anchored to the official
 * IANA IPv4 and IPv6 Special-Purpose Address Registries (revision 2025-10-09,
 * RFC 6890 / RFC 8190 / RFC 9637 / RFC 9602 / RFC 9780).
 *
 * Any address, literal, or encoding that cannot be parsed cleanly and
 * confidently classified as globally routable is REJECTED by default.
 *
 * Maintenance cadence: review both IANA registries prior to every minor
 * release and during Phase 2 / Phase 7 security audits; update CIDR tables
 * and test vectors together in a reviewed PR.
 */
object IanaIpAddressPolicy : AddressPolicy {
    const val REGISTRY_REVISION: String = "2025-10-09"

    private val numericLabelRegex = Regex("^(0[xX][0-9a-fA-F]+|[0-9]+)$")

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
        Ipv6Prefix(
            prefix = requireNotNull(parseIpv6Bytes(cidrLiteral)) { "Invalid IPv6 prefix: $cidrLiteral" },
            prefixLength = prefixLength
        )

    private val ipv6GlobalUnicast by lazy { ipv6Prefix("2000::", 3) }
    private val ipv6IetfProtocolAssignments by lazy { ipv6Prefix("2001::", 23) }
    private val ipv6BlockedGlobalUnicastPrefixes by lazy {
        listOf(
            ipv6Prefix("2001:db8::", 32), // Documentation (RFC 3849)
            ipv6Prefix("2002::", 16),     // 6to4 transition (RFC 3056)
            ipv6Prefix("3fff::", 20)      // Documentation (RFC 9637)
        )
    }
    private val ipv6IetfGloballyReachableExceptions by lazy {
        listOf(
            ipv6Prefix("2001:1::1", 128),   // PCP Anycast (RFC 7723)
            ipv6Prefix("2001:1::2", 128),   // TURN Anycast (RFC 8155)
            ipv6Prefix("2001:1::3", 128),   // DNS-SD SRP Anycast (RFC 9665)
            ipv6Prefix("2001:3::", 32),     // AMT (RFC 7450)
            ipv6Prefix("2001:4:112::", 48), // AS112-v6 (RFC 7535)
            ipv6Prefix("2001:20::", 28),    // ORCHIDv2 (RFC 7343)
            ipv6Prefix("2001:30::", 28)     // DRIP DETs (RFC 9374)
        )
    }

    override fun isGloballyRoutable(address: InetAddress): Boolean {
        val raw = address.address
        return when {
            address is Inet4Address && raw.size == 4 ->
                !isSpecialPurposeIpv4(
                    raw[0].toInt() and 0xFF,
                    raw[1].toInt() and 0xFF,
                    raw[2].toInt() and 0xFF,
                    raw[3].toInt() and 0xFF
                )
            address is Inet6Address && raw.size == 16 -> {
                if (address.scopeId != 0 || address.scopedInterface != null) return false
                isGloballyRoutableIpv6(raw)
            }
            else -> false
        }
    }

    override fun isBlockedLiteralHost(host: String): Boolean {
        val normalized = host.trim().lowercase()
        if (normalized.isEmpty() || normalized.endsWith(".")) return true
        if (normalized == "localhost" || normalized.endsWith(".localhost")) return true

        val unbracketed = normalized.removePrefix("[").removeSuffix("]")
        if (normalized.startsWith("[") || normalized.endsWith("]") || unbracketed.contains(':')) {
            if (unbracketed.contains('%')) return true
            val bytes = parseIpv6Bytes(unbracketed) ?: return true
            return !isGloballyRoutableIpv6(bytes)
        }
        return isBlockedOrNonCanonicalIpv4(normalized)
    }

    private fun isBlockedOrNonCanonicalIpv4(host: String): Boolean {
        val labels = host.split('.')
        if (labels.any { it.isEmpty() }) return true
        val looksNumericIpv4 = labels.all { numericLabelRegex.matches(it) }
        if (!looksNumericIpv4) return false

        if (labels.size != 4) return true
        if (labels.any { it.startsWith("0x", ignoreCase = true) || (it.length > 1 && it.startsWith("0")) }) {
            return true
        }
        val octets = labels.map { it.toIntOrNull() ?: return true }
        if (octets.any { it !in 0..255 }) return true
        return isSpecialPurposeIpv4(octets[0], octets[1], octets[2], octets[3])
    }

    internal fun isSpecialPurposeIpv4(a: Int, b: Int, c: Int, d: Int): Boolean {
        if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return true
        if (a == 0) return true                          // 0.0.0.0/8 "This network"
        if (a == 10) return true                         // 10.0.0.0/8 Private-Use
        if (a == 100 && b in 64..127) return true        // 100.64.0.0/10 Shared / CGNAT
        if (a == 127) return true                        // 127.0.0.0/8 Loopback
        if (a == 169 && b == 254) return true            // 169.254.0.0/16 Link-Local
        if (a == 172 && b in 16..31) return true         // 172.16.0.0/12 Private-Use
        if (a == 192 && b == 0 && c == 0) return true    // 192.0.0.0/24 IETF Protocol
        if (a == 192 && b == 0 && c == 2) return true    // 192.0.2.0/24 TEST-NET-1
        if (a == 192 && b == 88 && c == 99) return true  // 192.88.99.0/24 Deprecated 6to4 Relay
        if (a == 192 && b == 168) return true            // 192.168.0.0/16 Private-Use
        if (a == 198 && b in 18..19) return true         // 198.18.0.0/15 Benchmarking
        if (a == 198 && b == 51 && c == 100) return true // 198.51.100.0/24 TEST-NET-2
        if (a == 203 && b == 0 && c == 113) return true  // 203.0.113.0/24 TEST-NET-3
        if (a in 224..239) return true                   // 224.0.0.0/4 Multicast
        if (a >= 240) return true                        // 240.0.0.0/4 Reserved & 255.255.255.255/32
        return false
    }

    /**
     * Requires 2000::/3 (denying ::, ::1, ::/96, ::ffff:0:0/96, ::ffff:0:0:0/96,
     * 64:ff9b::/96, 64:ff9b:1::/48, 100::/64, 100:0:0:1::/64, 5f00::/16, fc00::/7,
     * fe80::/10, fec0::/10, ff00::/8), blocks 2001:db8::/32, 2002::/16, 3fff::/20,
     * and applies default-deny inside 2001::/23 permitting only IANA-approved
     * globally reachable exceptions (blocking Teredo 2001::/32, 2001:2::/48, 2001:10::/28).
     */
    internal fun isGloballyRoutableIpv6(bytes: ByteArray): Boolean {
        if (!ipv6GlobalUnicast.matches(bytes)) return false
        if (ipv6BlockedGlobalUnicastPrefixes.any { it.matches(bytes) }) return false
        if (ipv6IetfProtocolAssignments.matches(bytes)) {
            return ipv6IetfGloballyReachableExceptions.any { it.matches(bytes) }
        }
        return true
    }

    internal fun parseIpv6Bytes(input: String): ByteArray? {
        if (input.isEmpty()) return null
        val doubleColonSplit = input.split("::")
        if (doubleColonSplit.size > 2) return null

        val left = if (doubleColonSplit[0].isEmpty()) {
            emptyList()
        } else {
            parseIpv6Side(doubleColonSplit[0], allowIpv4Tail = doubleColonSplit.size == 1) ?: return null
        }
        val right = if (doubleColonSplit.size == 2 && doubleColonSplit[1].isNotEmpty()) {
            parseIpv6Side(doubleColonSplit[1], allowIpv4Tail = true) ?: return null
        } else {
            emptyList()
        }

        val all = if (doubleColonSplit.size == 2) {
            val missing = 8 - (left.size + right.size)
            if (missing < 1) return null
            left + List(missing) { 0 } + right
        } else {
            if (left.size != 8) return null
            left
        }

        val out = ByteArray(16)
        for (i in 0 until 8) {
            out[i * 2] = ((all[i] ushr 8) and 0xFF).toByte()
            out[i * 2 + 1] = (all[i] and 0xFF).toByte()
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
}

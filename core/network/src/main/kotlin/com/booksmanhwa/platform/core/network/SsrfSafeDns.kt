package com.booksmanhwa.platform.core.network

import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Thrown inside [SsrfSafeDns] when a literal host or any resolved address
 * violates [AddressPolicy], allowing callers to distinguish SSRF blocks from
 * generic DNS outages.
 */
class BlockedAddressException(message: String) : UnknownHostException(message)

/**
 * Resolves a hostname ONCE per connect attempt and rejects the entire result
 * if empty or if ANY returned address violates [policy] (defeating mixed
 * public+private DNS answers and TOCTOU DNS rebinding).
 */
class SsrfSafeDns(
    private val delegate: Dns = Dns.SYSTEM,
    private val policy: AddressPolicy = IanaIpAddressPolicy
) : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        if (policy.isBlockedLiteralHost(hostname)) {
            throw BlockedAddressException("Blocked hostname or literal IP: $hostname")
        }
        val resolved = delegate.lookup(hostname)
        if (resolved.isEmpty()) {
            throw UnknownHostException("DNS returned no addresses for $hostname")
        }
        for (addr in resolved) {
            if (!policy.isGloballyRoutable(addr)) {
                throw BlockedAddressException("Blocked non-global address resolved for $hostname")
            }
        }
        return resolved.toList()
    }
}

package com.booksmanhwa.platform.core.network

import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.UnknownHostException

class IpAddressPolicyTest {

    @Test
    fun blocksAllIanaIpv4SpecialPurposeRanges() {
        val blocked = listOf(
            "0.0.0.0", "0.10.20.30",
            "10.0.0.1", "10.255.255.255",
            "100.64.0.1", "100.127.255.254",
            "127.0.0.1", "127.255.255.254",
            "169.254.169.254", "169.254.0.1",
            "172.16.0.1", "172.31.255.255",
            "192.0.0.1", "192.0.2.1",
            "192.88.99.1", "192.168.1.1",
            "198.18.0.1", "198.19.255.254",
            "198.51.100.1", "203.0.113.1",
            "224.0.0.1", "239.255.255.255",
            "240.0.0.1", "255.255.255.255"
        )
        for (ip in blocked) {
            assertTrue("Expected literal blocked: $ip", IanaIpAddressPolicy.isBlockedLiteralHost(ip))
            assertFalse("Expected InetAddress denied: $ip", IanaIpAddressPolicy.isGloballyRoutable(InetAddress.getByName(ip)))
        }
    }

    @Test
    fun blocksNonCanonicalNumericIpv4AndLocalhost() {
        val blocked = listOf(
            "localhost", "sub.localhost", "example.org.", "",
            "2130706433", "0x7f000001", "0177.0.0.1", "127.1", "010.0.0.1"
        )
        for (h in blocked) {
            assertTrue("Expected host blocked: $h", IanaIpAddressPolicy.isBlockedLiteralHost(h))
        }
    }

    @Test
    fun allowsGlobalPublicIpv4AndPublicHostnames() {
        val allowed = listOf("1.1.1.1", "8.8.8.8", "93.184.216.34", "100.63.255.255", "100.128.0.1", "172.15.255.255", "172.32.0.1")
        for (ip in allowed) {
            assertFalse("Expected literal allowed: $ip", IanaIpAddressPolicy.isBlockedLiteralHost(ip))
            assertTrue("Expected InetAddress allowed: $ip", IanaIpAddressPolicy.isGloballyRoutable(InetAddress.getByName(ip)))
        }
        assertFalse(IanaIpAddressPolicy.isBlockedLiteralHost("fcbooks.example.org"))
        assertFalse(IanaIpAddressPolicy.isBlockedLiteralHost("fdmirror.example.org"))
    }

    @Test
    fun blocksSpecialPurposeAndTransitionIpv6Ranges() {
        val blocked = listOf(
            "::", "::1",
            "::127.0.0.1",
            "::ffff:127.0.0.1", "::ffff:10.0.0.1", "::ffff:8.8.8.8", "::ffff:0:127.0.0.1",
            "64:ff9b::127.0.0.1", "64:ff9b::8.8.8.8", "64:ff9b:1::1",
            "100::1", "100:0:0:1::1", "5f00::1",
            "2001::1", "2001:2::1", "2001:10::1", "2001:db8::1", "2001:1ff::1",
            "2002:7f00:1::1", "2002:0808:0808::1",
            "3fff::1", "3fff:0fff:ffff:ffff:ffff:ffff:ffff:ffff",
            "fc00::1", "fd12:3456::1",
            "fe80::1", "fe80::1%eth0", "fec0::1", "ff02::1",
            "4000::1"
        )
        for (ip in blocked) {
            assertTrue("Expected IPv6 literal blocked: $ip", IanaIpAddressPolicy.isBlockedLiteralHost("[$ip]"))
            if (!ip.contains('%')) {
                val resolved = InetAddress.getByName(ip)
                if (ip == "::ffff:8.8.8.8") {
                    // Java InetAddress unwraps IPv4-mapped ::ffff:a.b.c.d to Inet4Address;
                    // literal URLs are still blocked unconditionally above via isBlockedLiteralHost.
                    assertTrue(resolved is java.net.Inet4Address)
                } else {
                    assertFalse("Expected IPv6 InetAddress denied: $ip ($resolved)", IanaIpAddressPolicy.isGloballyRoutable(resolved))
                }
            }
        }
    }

    @Test
    fun allowsGlobalIpv6AndIanaApproved2001Exceptions() {
        val allowed = listOf(
            "2606:2800:220:1:248:1893:25c8:1946",
            "2001:4860:4860::8888",
            "2001:1::1", "2001:1::2", "2001:1::3",
            "2001:3::1", "2001:4:112::1",
            "2001:20::1", "2001:30::1",
            "3ffe::1", "3fff:1000::1"
        )
        for (ip in allowed) {
            assertFalse("Expected IPv6 literal allowed: $ip", IanaIpAddressPolicy.isBlockedLiteralHost("[$ip]"))
            assertTrue("Expected IPv6 InetAddress allowed: $ip", IanaIpAddressPolicy.isGloballyRoutable(InetAddress.getByName(ip)))
        }
    }

    @Test
    fun ssrfSafeDnsRejectsMixedEmptyAndRebindingResponses() {
        val publicIp = InetAddress.getByName("93.184.216.34")
        val privateIp = InetAddress.getByName("10.0.0.5")

        val okDns = SsrfSafeDns(delegate = Dns { listOf(publicIp) })
        assertEquals(listOf(publicIp), okDns.lookup("books.example.org"))

        val mixedDns = SsrfSafeDns(delegate = Dns { listOf(publicIp, privateIp) })
        assertThrows(BlockedAddressException::class.java) { mixedDns.lookup("mixed.example.org") }

        val emptyDns = SsrfSafeDns(delegate = Dns { emptyList() })
        assertThrows(UnknownHostException::class.java) { emptyDns.lookup("empty.example.org") }

        var flip = false
        val rebindDns = SsrfSafeDns(delegate = Dns {
            flip = !flip
            if (flip) listOf(publicIp) else listOf(InetAddress.getByName("169.254.169.254"))
        })
        assertEquals(listOf(publicIp), rebindDns.lookup("rebind.example.org"))
        assertThrows(BlockedAddressException::class.java) { rebindDns.lookup("rebind.example.org") }
    }

    private fun <T : Throwable> assertThrows(expected: Class<T>, block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected ${expected.simpleName} to be thrown")
        } catch (t: Throwable) {
            if (!expected.isInstance(t)) throw t
        }
    }
}

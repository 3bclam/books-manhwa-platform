package com.booksmanhwa.platform.extensions.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainAllowlistAndCompatTest {

    @Test
    fun domainAllowlistMatchesExactAndSubdomainWildcardsOnly() {
        val list = DomainAllowlist(setOf("gutendex.com", "*.gutenberg.org"))
        assertTrue(list.isAllowed("gutendex.com"))
        assertTrue(list.isAllowed("GUTENDEX.COM"))
        assertFalse(list.isAllowed("sub.gutendex.com"))
        assertFalse(list.isAllowed("evil-gutendex.com"))

        assertTrue(list.isAllowed("www.gutenberg.org"))
        assertTrue(list.isAllowed("cdn.cache.gutenberg.org"))
        assertFalse(list.isAllowed("gutenberg.org"))
        assertFalse(list.isAllowed("evilgutenberg.org"))
    }

    @Test
    fun domainAllowlistRejectsGlobalWildcardIpAndSingleLabel() {
        assertFalse(DomainAllowlist.isValidPattern("*"))
        assertFalse(DomainAllowlist.isValidPattern("*.com"))
        assertFalse(DomainAllowlist.isValidPattern("127.0.0.1"))
        assertFalse(DomainAllowlist.isValidPattern("[::1]"))
        assertFalse(DomainAllowlist.isValidPattern("gutendex.*.com"))
    }

    @Test
    fun compatibilityAndPermissionEscalationChecksWork() {
        assertTrue(CompatibilityChecker.isCompatible(apiVersion = 1, currentAppVersionCode = 1))
        assertFalse(CompatibilityChecker.isCompatible(apiVersion = 2, currentAppVersionCode = 1))
        assertFalse(CompatibilityChecker.isCompatible(apiVersion = 1, minAppVersionCode = 5, currentAppVersionCode = 1))

        val base = ExtensionPermissions(
            networkDomains = setOf("*.gutenberg.org", "gutendex.com"),
            capabilities = setOf(ExtensionCapability.NETWORK_HTTPS)
        )
        val sameOrNarrower = ExtensionPermissions(
            networkDomains = setOf("www.gutenberg.org", "gutendex.com"),
            capabilities = setOf(ExtensionCapability.NETWORK_HTTPS)
        )
        assertFalse(CompatibilityChecker.hasPermissionEscalation(base, sameOrNarrower))

        val newCap = base.copy(capabilities = base.capabilities + ExtensionCapability.EXTENSION_KV_STORE)
        assertTrue(CompatibilityChecker.hasPermissionEscalation(base, newCap))

        val newDomain = base.copy(networkDomains = base.networkDomains + "other.example.org")
        assertTrue(CompatibilityChecker.hasPermissionEscalation(base, newDomain))

        val widenedWildcard = base.copy(networkDomains = setOf("*.gutendex.com", "*.gutenberg.org"))
        assertTrue(CompatibilityChecker.hasPermissionEscalation(base, widenedWildcard))
    }
}

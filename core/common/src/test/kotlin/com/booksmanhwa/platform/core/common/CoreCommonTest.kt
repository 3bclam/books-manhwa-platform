package com.booksmanhwa.platform.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreCommonTest {

    @Test
    fun arabicNormalizerRemovesDiacriticsAndUnifiesLetterForms() {
        val raw = "اَلْكُتُبُ الْعَرَبِيَّةُ — إِبْدَاعٌ وَمَعْرِفَةٌ"
        val expected = "الكتب العربيه — ابداع ومعرفه"
        assertEquals(expected, ArabicNormalizer.normalize(raw))
    }

    @Test
    fun searchTokenSanitizerStripsFtsOperators() {
        val tokens = ArabicNormalizer.sanitizeSearchTokens("\"Solo*\" OR Leveling NEAR (manhwa:1)")
        assertEquals(listOf("solo", "leveling", "manhwa", "1"), tokens)
    }

    @Test
    fun repositoryUrlValidationRejectsHttpAndPrivateHosts() {
        assertTrue(InputValidators.validateRepositoryUrl("http://example.com/repo.json") is UrlValidationResult.Invalid)
        assertTrue(InputValidators.validateRepositoryUrl("https://127.0.0.1/repo.json") is UrlValidationResult.Invalid)
        assertTrue(InputValidators.validateRepositoryUrl("https://192.168.1.5/repo.json") is UrlValidationResult.Invalid)
        assertTrue(InputValidators.validateRepositoryUrl("https://localhost/repo.json") is UrlValidationResult.Invalid)
        assertTrue(InputValidators.validateRepositoryUrl("https://user:pass@example.com/repo.json") is UrlValidationResult.Invalid)
        assertTrue(InputValidators.validateRepositoryUrl("https://169.254.169.254/latest") is UrlValidationResult.Invalid)
    }

    @Test
    fun repositoryUrlValidationAcceptsCleanHttpsUrl() {
        val result = InputValidators.validateRepositoryUrl("https://repo.example.org/index.json/")
        assertTrue(result is UrlValidationResult.Valid)
        result as UrlValidationResult.Valid
        assertEquals("https://repo.example.org/index.json", result.normalizedUrl)
        assertEquals("repo.example.org", result.host)
    }

    @Test
    fun sanitizeFileNamePreventsTraversalAndIllegalChars() {
        assertEquals("chapter_1_intro", InputValidators.sanitizeFileName("../../chapter:1*intro?"))
        assertEquals("file", InputValidators.sanitizeFileName("...///..."))
        assertEquals(12, InputValidators.sanitizeFileName("a".repeat(40), maxLength = 12).length)
    }

    @Test
    fun repositoryUrlValidationBlocksIpv6AndPrivateRangesWithoutBlockingFcFdDomains() {
        // Private / loopback / link-local / CGNAT / IANA reserved / transition / non-standard IP literals must be blocked.
        val blocked = listOf(
            "https://[::]/repo.json",
            "https://[::1]/repo.json",
            "https://[fc00::1]/repo.json",
            "https://[fd12:3456::1]/repo.json",
            "https://[fe80::1]/repo.json",
            "https://[febf::1]/repo.json",
            "https://[fe80::1%25eth0]/repo.json",
            "https://[fec0::1]/repo.json",
            "https://[ff02::1]/repo.json",
            "https://[::ffff:127.0.0.1]/repo.json",
            "https://[::ffff:192.168.1.1]/repo.json",
            "https://[::ffff:7f00:1]/repo.json",
            "https://[::ffff:7f00:0001]/repo.json",
            "https://[0:0:0:0:0:ffff:127.0.0.1]/repo.json",
            "https://[0:0:0:0:0:ffff:7f00:0001]/repo.json",
            "https://[::127.0.0.1]/repo.json",
            "https://[64:ff9b::127.0.0.1]/repo.json",
            "https://[64:ff9b:1::1]/repo.json",
            "https://[100::1]/repo.json",
            "https://[2001::1]/repo.json",
            "https://[2001:2::1]/repo.json",
            "https://[2001:10::1]/repo.json",
            "https://[2001:db8::1]/repo.json",
            "https://[2002:7f00:0001::]/repo.json",
            "https://[3fff::1]/repo.json",
            "https://[5f00::1]/repo.json",
            "https://[100:0:0:1::1]/repo.json",
            "https://10.0.0.1/repo.json",
            "https://172.16.0.1/repo.json",
            "https://172.31.255.255/repo.json",
            "https://100.64.0.1/repo.json",
            "https://192.0.0.1/repo.json",
            "https://192.0.2.1/repo.json",
            "https://192.88.99.1/repo.json",
            "https://198.18.0.1/repo.json",
            "https://198.51.100.1/repo.json",
            "https://203.0.113.1/repo.json",
            "https://224.0.0.1/repo.json",
            "https://240.0.0.1/repo.json",
            "https://255.255.255.255/repo.json",
            "https://2130706433/repo.json",
            "https://0x7f000001/repo.json",
            "https://017700000001/repo.json",
            "https://0177.0.0.1/repo.json",
            "https://0x7f.0.0.1/repo.json",
            "https://127.1/repo.json",
            "https://127.0.1/repo.json",
            "https://localhost./repo.json",
            "https://127.0.0.1./repo.json",
            "https://example.org./repo.json",
            "https://sub.localhost/repo.json",
            "https://0.0.0.0/repo.json",
            "https://example.org:0/repo.json",
            "https://example.org:65536/repo.json",
            "https://example.org:99999/repo.json",
            "https://example.org:abc/repo.json",
            "https://example.org:/repo.json",
            "   ",
            "not a url"
        )
        for (url in blocked) {
            assertTrue("Expected blocked URL: $url", InputValidators.validateRepositoryUrl(url) is UrlValidationResult.Invalid)
        }

        // Regression test: real DNS hostnames starting with "fc"/"fd", public 172.32.x.x,
        // native global unicast IPv6, and valid explicit ports must remain allowed.
        val allowed = listOf(
            "https://fcbooks.example.org/repo.json",
            "https://fdmanga.example.org/repo.json",
            "https://172.32.0.1/repo.json",
            "https://[2001:4860:4860::8888]/repo.json",
            "https://Example.ORG:8443/Repo/index.json"
        )
        for (url in allowed) {
            assertTrue("Expected valid URL: $url", InputValidators.validateRepositoryUrl(url) is UrlValidationResult.Valid)
        }
        val mixedCase = InputValidators.validateRepositoryUrl("https://Example.ORG:443/Repo/Index.json/") as UrlValidationResult.Valid
        assertEquals("https://example.org/Repo/Index.json", mixedCase.normalizedUrl)
        assertEquals("example.org", mixedCase.host)
    }

    @Test
    fun repositoryUrlValidationEnforcesIanaIpv6GlobalReachabilityAndBoundaries() {
        val blockedIpv6 = listOf(
            // 3fff::/20 — Documentation (RFC 9637)
            "https://[3fff::]/repo.json",
            "https://[3fff::1]/repo.json",
            "https://[3fff:0fff:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            // 2001::/23 — IETF Protocol Assignments (default-deny unless Globally Reachable=True)
            "https://[2001::]/repo.json",
            "https://[2001::1]/repo.json",
            "https://[2001:0:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[2001:1::]/repo.json",
            "https://[2001:1::4]/repo.json",
            "https://[2001:1:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            // 2001:2::/48 — Benchmarking (RFC 5180) and neighbors inside 2001::/23
            "https://[2001:2::]/repo.json",
            "https://[2001:2::1]/repo.json",
            "https://[2001:2:0:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[2001:2:1::]/repo.json",
            "https://[2001:2:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            // Boundaries around 2001:3::/32 and 2001:4:112::/48
            "https://[2001:4::]/repo.json",
            "https://[2001:4:111:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[2001:4:113::]/repo.json",
            // 2001:10::/28 — Deprecated ORCHID and boundary before 2001:20::/28
            "https://[2001:10::]/repo.json",
            "https://[2001:1f:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            // Immediately after 2001:30::/28 and end of 2001::/23
            "https://[2001:40::]/repo.json",
            "https://[2001:1ff:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            // 2001:db8::/32 — Documentation (RFC 3849)
            "https://[2001:db8::]/repo.json",
            "https://[2001:db8:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            // 2002::/16 — 6to4 (RFC 3056)
            "https://[2002::]/repo.json",
            "https://[2002:ffff:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            // Non-global / outside 2000::/3
            "https://[100:0:0:1::1]/repo.json",
            "https://[5f00::1]/repo.json",
            "https://[64:ff9b::1]/repo.json",
            "https://[64:ff9b:1::1]/repo.json",
            "https://[::ffff:7f00:1]/repo.json"
        )
        for (url in blockedIpv6) {
            val result = InputValidators.validateRepositoryUrl(url)
            assertTrue("Expected blocked IPv6 URL: $url (got $result)", result is UrlValidationResult.Invalid)
        }

        val allowedIpv6 = listOf(
            // Globally reachable exceptions inside 2001::/23 per IANA registry (2025-10-09)
            "https://[2001:1::1]/repo.json",
            "https://[2001:1::2]/repo.json",
            "https://[2001:1::3]/repo.json",
            "https://[2001:3::]/repo.json",
            "https://[2001:3:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[2001:4:112::]/repo.json",
            "https://[2001:4:112:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[2001:20::]/repo.json",
            "https://[2001:20::1]/repo.json",
            "https://[2001:2f:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[2001:30::]/repo.json",
            "https://[2001:3f:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            // Boundaries immediately outside blocked prefixes
            "https://[2000:ffff:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[2001:200::]/repo.json",
            "https://[2001:db7:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[2001:db9::]/repo.json",
            "https://[2003::]/repo.json",
            "https://[3ffe:ffff:ffff:ffff:ffff:ffff:ffff:ffff]/repo.json",
            "https://[3fff:1000::]/repo.json",
            // Other valid globally reachable IPv6 addresses
            "https://[2620:4f:8000::]/repo.json",
            "https://[2001:4860:4860::8888]/repo.json",
            "https://[2606:4700:4700::1111]/repo.json"
        )
        for (url in allowedIpv6) {
            val result = InputValidators.validateRepositoryUrl(url)
            assertTrue("Expected valid IPv6 URL: $url (got $result)", result is UrlValidationResult.Valid)
        }
    }

    @Test
    fun arabicNormalizerHandlesTatweelHamzaAndReservedWordsOnlyQuery() {
        // Tatweel (\u0640) and diacritics are removed; hamza-on-ya ('ئ') unifies to 'ي' and ta-marbuta ('ة') to 'ه'.
        assertEquals("مانهوا رايعه", ArabicNormalizer.normalize("مـانـهـوا رَائِـعَـة"))
        assertEquals(emptyList<String>(), ArabicNormalizer.sanitizeSearchTokens("AND OR NOT NEAR \"*:()\""))
    }
}

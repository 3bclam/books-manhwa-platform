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
            "https://[2001:20::1]/repo.json",
            "https://[2001:db8::1]/repo.json",
            "https://[2002:7f00:0001::]/repo.json",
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
    fun arabicNormalizerHandlesTatweelHamzaAndReservedWordsOnlyQuery() {
        // Tatweel (\u0640) and diacritics are removed; hamza-on-ya ('ئ') unifies to 'ي' and ta-marbuta ('ة') to 'ه'.
        assertEquals("مانهوا رايعه", ArabicNormalizer.normalize("مـانـهـوا رَائِـعَـة"))
        assertEquals(emptyList<String>(), ArabicNormalizer.sanitizeSearchTokens("AND OR NOT NEAR \"*:()\""))
    }
}

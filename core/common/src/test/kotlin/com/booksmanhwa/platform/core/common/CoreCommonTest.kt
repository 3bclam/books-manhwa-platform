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
        // Private / loopback / link-local / CGNAT IPv4 & IPv6 literals must be blocked.
        val blocked = listOf(
            "https://[::1]/repo.json",
            "https://[fc00::1]/repo.json",
            "https://[fd12:3456::1]/repo.json",
            "https://[fe80::1]/repo.json",
            "https://[::ffff:127.0.0.1]/repo.json",
            "https://[::ffff:192.168.1.1]/repo.json",
            "https://10.0.0.1/repo.json",
            "https://172.16.0.1/repo.json",
            "https://172.31.255.255/repo.json",
            "https://100.64.0.1/repo.json",
            "https://sub.localhost/repo.json",
            "https://0.0.0.0/repo.json",
            "   ",
            "not a url"
        )
        for (url in blocked) {
            assertTrue("Expected blocked URL: $url", InputValidators.validateRepositoryUrl(url) is UrlValidationResult.Invalid)
        }

        // Regression test: real DNS hostnames starting with "fc"/"fd" and public 172.32.x.x must remain valid.
        val allowed = listOf(
            "https://fcbooks.example.org/repo.json",
            "https://fdmanga.example.org/repo.json",
            "https://172.32.0.1/repo.json"
        )
        for (url in allowed) {
            assertTrue("Expected valid URL: $url", InputValidators.validateRepositoryUrl(url) is UrlValidationResult.Valid)
        }
    }

    @Test
    fun arabicNormalizerHandlesTatweelHamzaAndReservedWordsOnlyQuery() {
        // Tatweel (\u0640) and diacritics are removed; hamza-on-ya ('ئ') unifies to 'ي' and ta-marbuta ('ة') to 'ه'.
        assertEquals("مانهوا رايعه", ArabicNormalizer.normalize("مـانـهـوا رَائِـعَـة"))
        assertEquals(emptyList<String>(), ArabicNormalizer.sanitizeSearchTokens("AND OR NOT NEAR \"*:()\""))
    }
}

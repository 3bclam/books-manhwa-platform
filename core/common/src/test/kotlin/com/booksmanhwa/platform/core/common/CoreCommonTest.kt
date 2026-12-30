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
    }
}

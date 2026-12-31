package com.booksmanhwa.platform.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ContentIdentityTest {

    @Test
    fun identicalExternalIdAcrossDifferentSourcesProducesDistinctIds() {
        val first = ContentIdentity.computeStableItemId(ContentType.BOOK, "source_a", "123")
        val second = ContentIdentity.computeStableItemId(ContentType.BOOK, "source_b", "123")
        assertNotEquals(first, second)
    }

    @Test
    fun sameSourceAndExternalIdAcrossBookAndManhwaProducesDistinctIds() {
        val bookId = ContentIdentity.computeStableItemId(ContentType.BOOK, "source_a", "123")
        val manhwaId = ContentIdentity.computeStableItemId(ContentType.MANHWA, "source_a", "123")
        assertNotEquals(bookId, manhwaId)
    }

    @Test
    fun stableItemIdIsDeterministicWithTrimmedInput() {
        val a = ContentIdentity.computeStableItemId(ContentType.MANGA, "org.repo.ext", "vol-1")
        val b = ContentIdentity.computeStableItemId(ContentType.MANGA, " org.repo.ext ", " vol-1 ")
        assertEquals(a, b)
        assertEquals(64, a.length)
    }

    @Test
    fun repoIdNormalizesSchemeHostDefaultPortAndTrailingSlash() {
        val a = ContentIdentity.computeStableRepoId("HTTPS://Example.ORG:443/repo/index.json/")
        val b = ContentIdentity.computeStableRepoId("https://example.org/repo/index.json")
        assertEquals(a, b)
    }

    @Test
    fun repoIdPreservesRfc3986PathAndQueryCase() {
        val upperPath = ContentIdentity.computeStableRepoId("https://example.org/Repo/index.json")
        val lowerPath = ContentIdentity.computeStableRepoId("https://example.org/repo/index.json")
        assertNotEquals(upperPath, lowerPath)

        val upperQuery = ContentIdentity.computeStableRepoId("https://example.org/repo/index.json?Channel=Alpha")
        val lowerQuery = ContentIdentity.computeStableRepoId("https://example.org/repo/index.json?Channel=alpha")
        assertNotEquals(upperQuery, lowerQuery)
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankSourceIdIsRejected() {
        ContentIdentity.computeStableItemId(ContentType.BOOK, "   ", "ext-1")
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankExternalIdIsRejected() {
        ContentIdentity.computeStableItemId(ContentType.BOOK, "src-1", "")
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankManifestUrlIsRejected() {
        ContentIdentity.computeStableRepoId("   ")
    }

    @Test
    fun itemIdUsesLowercaseHexSha256() {
        val id = ContentIdentity.computeStableItemId(ContentType.BOOK, "src", "item-42")
        val regex = Regex("^[0-9a-f]{64}$")
        org.junit.Assert.assertTrue("Expected 64-char lowercase hex SHA-256, got: $id", regex.matches(id))
    }
}

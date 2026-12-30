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
    fun repoIdNormalizesCaseAndTrailingSlash() {
        val a = ContentIdentity.computeStableRepoId("https://Example.org/Repo/index.json/")
        val b = ContentIdentity.computeStableRepoId("https://example.org/repo/index.json")
        assertEquals(a, b)
    }
}

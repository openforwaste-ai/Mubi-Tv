package com.nuvio.tv.core

import org.junit.Assert.assertTrue
import org.junit.Test

class DiskCacheBudgetTest {
    @Test
    fun routineCachesStayWithinTheTvBudget() {
        with(DiskCacheBudget) {
            val limits = listOf(ARTWORK, BADGES, HTTP, ADDON_HTTP)
            assertTrue(limits.all { it > 0L })
            assertTrue(limits.sum() <= 64L * 1024 * 1024)
        }
    }

    @Test
    fun tvArtworkCacheIsBounded() {
        assertTrue(DiskCacheBudget.TV_ARTWORK in DiskCacheBudget.ARTWORK..128L * 1024 * 1024)
    }
}

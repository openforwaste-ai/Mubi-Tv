package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VodCacheAutoSizeTest {

    private val mb = 1024L * 1024L
    private val gb = 1024L * mb

    private fun autoBytes(freeGb: Long): Long {
        val free = freeGb * gb
        val runtimeMax = free - gb
        return PlayerMediaSourceFactory.resolveAutoVodCacheBytes(
            freeSpaceBytes = free,
            minBytes = 100L * mb,
            runtimeMaxBytes = runtimeMax
        )
    }

    @Test
    fun `auto cache is a tenth of free space`() {
        assertEquals(2L * gb, autoBytes(20))
    }

    @Test
    fun `auto cache follows a tenth on low storage`() {
        assertEquals(6L * gb / 10L, autoBytes(6))
    }

    @Test
    fun `the runtime ceiling wins over a tenth`() {
        assertEquals(
            64L * gb,
            PlayerMediaSourceFactory.resolveAutoVodCacheBytes(
                freeSpaceBytes = 1000L * gb,
                minBytes = 100L * mb,
                runtimeMaxBytes = 64L * gb
            )
        )
    }
}

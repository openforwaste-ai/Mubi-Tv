package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceStartupPolicyTest {
    private fun giveUp(elapsed: Long, idle: Long, torrent: Boolean = false) =
        SourceStartupPolicy.shouldGiveUp(elapsed * 1_000, idle * 1_000, torrent, configuredMs = 20_000)

    @Test
    fun directSourceIsNeverDroppedBeforeTwelveSeconds() {
        assertFalse(giveUp(elapsed = 11, idle = 11))
        assertTrue(giveUp(elapsed = 12, idle = 12))
    }

    @Test
    fun progressingDirectSourceWaitsUntilTheConfiguredCap() {
        assertFalse(giveUp(elapsed = 19, idle = 1))
        assertTrue(giveUp(elapsed = 20, idle = 0))
    }

    @Test
    fun torrentGetsLongerForMetadataAndPeers() {
        assertFalse(giveUp(elapsed = 24, idle = 24, torrent = true))
        assertTrue(giveUp(elapsed = 25, idle = 25, torrent = true))
        assertFalse(giveUp(elapsed = 44, idle = 1, torrent = true))
        assertTrue(giveUp(elapsed = 45, idle = 0, torrent = true))
    }
}

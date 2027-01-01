package com.nuvio.tv.ui.screens.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceStartupPolicyTest {
    private fun giveUp(elapsed: Long, idle: Long, torrent: Boolean = false) =
        SourceStartupPolicy.shouldGiveUp(elapsed * 1_000, idle * 1_000, torrent, configuredMs = 60_000)

    @Test
    fun silentDirectSourceIsGivenFortyFiveSeconds() {
        assertFalse(giveUp(elapsed = 44, idle = 44))
        assertTrue(giveUp(elapsed = 45, idle = 45))
    }

    @Test
    fun progressingDirectSourceWaitsUntilTheCap() {
        assertFalse(giveUp(elapsed = 59, idle = 1))
        assertTrue(giveUp(elapsed = 60, idle = 0))
    }

    @Test
    fun torrentGetsLongerForMetadataAndPeers() {
        assertFalse(giveUp(elapsed = 59, idle = 59, torrent = true))
        assertTrue(giveUp(elapsed = 60, idle = 60, torrent = true))
        assertFalse(giveUp(elapsed = 119, idle = 1, torrent = true))
        assertTrue(giveUp(elapsed = 120, idle = 0, torrent = true))
    }
}

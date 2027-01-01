package com.nuvio.tv.ui.mobile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvModeDetectionTest {
    private fun isTv(
        touch: Boolean = false,
        tvMode: Boolean = false,
        leanback: Boolean = false,
        pc: Boolean = false
    ) = isTelevisionHardware(touch, tvMode, leanback, pc)

    @Test
    fun televisionsGetTheTvApp() {
        assertTrue(isTv(tvMode = true, leanback = true))
        assertTrue(isTv(leanback = true))
        assertTrue("box that reports neither", isTv())
    }

    @Test
    fun touchScreensAndComputersKeepTheUniversalUi() {
        assertFalse("phone or tablet", isTv(touch = true))
        assertFalse("TV with a touch panel", isTv(touch = true, tvMode = true, leanback = true))
        assertFalse("computer without touch", isTv(pc = true))
    }
}

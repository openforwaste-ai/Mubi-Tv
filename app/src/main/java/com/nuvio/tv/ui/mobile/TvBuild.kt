package com.nuvio.tv.ui.mobile

import com.nuvio.tv.BuildConfig

/**
 * True only in the dedicated TV flavor builds (`tv` 64-bit and `tv32` 32-bit).
 * Never true in the phone/tablet/universal builds, even when those run on a TV,
 * so every TV-only UI behaviour is gated on this flag.
 */
val isTvFlavorBuild: Boolean = BuildConfig.IS_TV_BUILD

/**
 * True only in the experimental `mobiletest` flavor ("Mubi TV Mobile
 * Test"): the copy of the mobile app that ships picture-in-picture.
 * PiP settings, the player PiP button and the Back/Home PiP triggers
 * are gated on this flag, so the regular mobile/full builds never
 * show them.
 */
val isPipFlavorBuild: Boolean = BuildConfig.IS_PIP_BUILD

/**
 * True only in the experimental `mobiletest` flavor. Work-in-progress
 * experiments (e.g. the redesigned Live TV screen) are gated on this
 * flag so they never ship in the regular builds.
 */
val isMobileTestBuild: Boolean = BuildConfig.IS_TEST_BUILD

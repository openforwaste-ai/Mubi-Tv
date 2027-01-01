package com.nuvio.tv.ui.mobile

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import com.nuvio.tv.BuildConfig

/**
 * True when the app runs as the TV app: always in the `tv` / `tv32` builds,
 * and in the universal (`full`) build when it starts on a television. Every
 * TV-only UI behaviour is gated on this flag. The mobile and playstore builds
 * never turn it on.
 */
val isTvFlavorBuild: Boolean
    get() = BuildConfig.IS_TV_BUILD || universalBuildOnTv

private var universalBuildOnTv = false

/** Call once, before any UI or data store reads [isTvFlavorBuild]. */
fun initTvMode(context: Context) {
    if (BuildConfig.FLAVOR != "full") return
    val packages = context.packageManager
    val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    universalBuildOnTv = isTelevisionHardware(
        hasTouchscreen = packages.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN),
        televisionUiMode = uiMode == Configuration.UI_MODE_TYPE_TELEVISION,
        leanback = packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK),
        isPc = packages.hasSystemFeature("android.hardware.type.pc") ||
            packages.hasSystemFeature("org.chromium.arc")
    )
}

/**
 * A screen you cannot touch that is a television, or at least not a computer
 * (many TV boxes report neither TV mode nor leanback). A TV with a touch panel
 * keeps the touch UI.
 */
internal fun isTelevisionHardware(
    hasTouchscreen: Boolean,
    televisionUiMode: Boolean,
    leanback: Boolean,
    isPc: Boolean
): Boolean = !hasTouchscreen && (televisionUiMode || leanback || !isPc)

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

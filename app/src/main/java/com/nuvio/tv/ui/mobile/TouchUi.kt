package com.nuvio.tv.ui.mobile

import android.content.pm.PackageManager
import android.app.Activity
import android.app.AppOpsManager
import android.app.PictureInPictureParams
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log
import android.util.Rational
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.res.painterResource
import androidx.tv.material3.Icon
import androidx.compose.ui.unit.Dp
import com.nuvio.tv.ui.navigation.Screen
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.DrawerItem
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight

@Composable
fun isTouchDevice(): Boolean {
    if (isTvFlavorBuild) return false
    val c = LocalContext.current
    val uiMode = androidx.compose.ui.platform.LocalConfiguration.current.uiMode
    return !c.packageManager.hasSystemFeature("android.software.leanback") &&
        uiMode and Configuration.UI_MODE_TYPE_MASK != Configuration.UI_MODE_TYPE_TELEVISION
}

/**
 * True when the device actually has a touchscreen, even when it also
 * runs leanback (TV boxes with touch panels). Such devices get the
 * phone/tablet touch UI -- bottom pill bar and touch player -- while
 * pure remote-only TVs keep the TV UI because this stays false there.
 */
/**
 * True on television devices (TV uiMode or the leanback feature).
 * Phones and tablets are neither, even though all three can share
 * the touch UI. Used to keep the cinema sidebar button TV-only.
 */
@Composable
fun isTelevisionDevice(): Boolean {
    val c = LocalContext.current
    val uiMode = androidx.compose.ui.platform.LocalConfiguration.current.uiMode
    return uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION ||
        c.packageManager.hasSystemFeature("android.software.leanback")
}

@Composable
fun hasTouchscreen(): Boolean {
    val c = LocalContext.current
    return c.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
}

@Composable
fun isTouchCapableDevice(): Boolean = isTouchDevice() || hasTouchscreen()

@Composable
private fun Pill(label: String, on: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (on) Color.Black else Color.White, fontSize = 14.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 10.dp)
    )
}

@Composable
fun PillNav(
    items: List<DrawerItem>, selected: String?, expanded: Boolean, showToggle: Boolean = true,
    onToggle: () -> Unit, onClick: (String) -> Unit, modifier: Modifier = Modifier
) {
    if (!expanded) return
    Row(
        modifier.padding(12.dp).clip(RoundedCornerShape(50)).background(Color(0xF02A2A2C))
            .horizontalScroll(rememberScrollState()).padding(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item -> Pill(item.label, item.route == selected) { onClick(item.route) } }
        if (showToggle) Pill("Sidebar", false, onToggle)
    }
}

@Composable
fun TapToType(onClick: () -> Unit) = Pill("Tap to type", true, onClick)

/** Hides the app's navigation bars for as long as [playing] stays true. */
@Composable
fun HideNavWhileTrailerPlays(playing: () -> Boolean) {
    if (playing()) {
        androidx.compose.runtime.DisposableEffect(Unit) {
            TouchUiBridge.fullscreenTrailers.intValue++
            onDispose { TouchUiBridge.fullscreenTrailers.intValue-- }
        }
    }
}

object TouchUiBridge {
    /** Called early so the shared state is created outside any composition. */
    fun init() {}
    /** Bumped when the sidebar's "bottom bar" item is tapped. */
    val switchRequest = mutableIntStateOf(0)
    /** True while the bottom bar replaces the sidebar on a phone or tablet. */
    val pillActive = mutableStateOf(false)
    /** True while the player route is showing: the root applies no inset padding there. */
    val playerRoute = mutableStateOf(false)
    /** True on Settings and the screens opened from it: taps click without moving remote focus. */
    val settingsRoute = mutableStateOf(false)
    /** True while the activity is in system picture-in-picture. */
    val pipMode = mutableStateOf(false)
    /** Master PiP switch mirrored from prefs (mobiletest flavor only). */
    val pipEnabled = mutableStateOf(true)
    /** Back-in-player-opens-PiP mirrored from prefs. */
    val pipOnBack = mutableStateOf(false)
    /** Home-button-opens-PiP mirrored from prefs. */
    val pipOnHome = mutableStateOf(false)
    /** Number of full-screen trailers on screen; navigation bars hide while above zero. */
    val fullscreenTrailers = mutableIntStateOf(0)
    val trailerOnScreen: Boolean get() = fullscreenTrailers.intValue > 0
    fun edge(default: Dp): Dp = if (pillActive.value) 16.dp else default
}

/** Same style as the other sidebar icons: a rounded outline with a short bar near the bottom. */
val BottomBarGlyph: ImageVector by lazy {
    ImageVector.Builder("BottomBar", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f) {
            moveTo(7f, 3.5f); lineTo(17f, 3.5f)
            curveTo(19.2f, 3.5f, 20.5f, 4.8f, 20.5f, 7f); lineTo(20.5f, 17f)
            curveTo(20.5f, 19.2f, 19.2f, 20.5f, 17f, 20.5f); lineTo(7f, 20.5f)
            curveTo(4.8f, 20.5f, 3.5f, 19.2f, 3.5f, 17f); lineTo(3.5f, 7f)
            curveTo(3.5f, 4.8f, 4.8f, 3.5f, 7f, 3.5f); close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(8f, 14.5f); lineTo(16f, 14.5f); lineTo(16f, 16.5f); lineTo(8f, 16.5f); close()
        }
    }.build()
}

/** Adds the "bottom bar" switch as the last sidebar item, matching the bottom bar order. */
/** Route of the custom bottom-bar/sidebar switch button. */
const val BAR_TOGGLE_ROUTE = "action:bottom_bar"

/**
 * Inserts the custom switch button into a bar's items at its saved
 * navigation order position (or at the end when never reordered), and
 * omits it entirely when hidden in Navigation tabs settings. Phone /
 * tablet bars only — TV surfaces never call this.
 */
fun withBarToggle(
    items: List<DrawerItem>,
    order: List<String>,
    hidden: Set<String>,
    label: String,
    icon: ImageVector
): List<DrawerItem> {
    val toggle = DrawerItem(route = BAR_TOGGLE_ROUTE, label = label, icon = icon)
    if (toggle.route in hidden) return items
    val toggleIndex = order.indexOf(toggle.route)
    if (toggleIndex < 0) return items + toggle
    val insertAt = items.count { item ->
        val itemIndex = order.indexOf(item.route)
        itemIndex in 0 until toggleIndex
    }
    return items.toMutableList().apply { add(insertAt.coerceIn(0, size), toggle) }
}

/** PiP symbol (rounded window with a filled small window), matching the other glyphs. */
val PipGlyph: ImageVector by lazy {
    ImageVector.Builder("Pip", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f) {
            moveTo(7f, 3.5f); lineTo(17f, 3.5f); curveTo(20.5f, 3.5f, 20.5f, 3.5f, 20.5f, 7f)
            lineTo(20.5f, 17f); curveTo(20.5f, 20.5f, 20.5f, 20.5f, 17f, 20.5f)
            lineTo(7f, 20.5f); curveTo(3.5f, 20.5f, 3.5f, 20.5f, 3.5f, 17f)
            lineTo(3.5f, 7f); curveTo(3.5f, 3.5f, 3.5f, 3.5f, 7f, 3.5f); close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(11.5f, 12.5f); lineTo(18f, 12.5f); lineTo(18f, 18f); lineTo(11.5f, 18f); close()
        }
    }.build()
}

/** Outcome of a PiP entry attempt, so callers can react precisely. */
enum class PipEntryResult {
    ENTERED,
    /** The OEM picture-in-picture app-op is denied (e.g. MIUI/HyperOS,
     *  ColorOS): entry is refused until the user allows it in settings. */
    PERMISSION_DENIED,
    /** The device has no PiP feature at all. */
    UNSUPPORTED,
    /** The system rejected the request for another reason. */
    FAILED
}

/**
 * True when the picture-in-picture app-op is explicitly ignored for this
 * app. Many OEMs (MIUI/HyperOS, ColorOS...) default it to denied for
 * sideloaded apps, which makes enterPictureInPictureMode return false.
 * MODE_DEFAULT means "no explicit choice" and entry may still work, so
 * only MODE_IGNORED counts as denied.
 */
fun isPipPermissionDenied(activity: Activity): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val ops = activity.getSystemService(AppOpsManager::class.java) ?: return false
    val mode = runCatching {
        ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
            Process.myUid(),
            activity.packageName
        )
    }.getOrNull() ?: return false
    return mode == AppOpsManager.MODE_IGNORED
}

/** Opens this app's PiP permission screen (best effort across OEMs). */
fun openPipPermissionSettings(activity: Activity): Boolean {
    val packageUri = Uri.parse("package:" + activity.packageName)
    val candidates = listOf(
        Intent("android.settings.MANAGE_APP_PICTURE_IN_PICTURE").setData(packageUri),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(packageUri),
        Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
    )
    for (intent in candidates) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val resolves = runCatching {
            activity.packageManager.resolveActivity(intent, 0) != null
        }.getOrDefault(false)
        if (resolves && runCatching { activity.startActivity(intent) }.isSuccess) return true
    }
    return false
}

/**
 * Enters system picture-in-picture for [activity] (16:9, seamlessly
 * resizable on Android 12+). Distinguishes an OEM permission denial and
 * missing PiP support from a generic rejection so the UI can guide the
 * user instead of failing silently.
 *
 * Direct entry first. Some OEM builds (notably Lenovo ZUI tablets)
 * refuse direct entry for this app even with the PiP permission
 * allowed (verified on device: feature true, op allowed, resumed,
 * focused -- entry still refused), so as a last resort this
 * publishes seamless auto-enter params and moves the task back,
 * then *verifies*: if PiP did not engage shortly after, the task
 * is brought forward again and the params cleared instead of
 * stranding the user on the launcher. (An earlier version of this
 * fallback lacked the verification -- and PiP params were cleared
 * on every mode-change(false), racing the pending transition --
 * which is how a PiP tap used to close the app.)
 */
fun enterPipMode(activity: Activity): PipEntryResult {
    if (activity.isInPictureInPictureMode) return PipEntryResult.ENTERED
    if (activity.isFinishing || activity.isDestroyed) return PipEntryResult.FAILED
    if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
        return PipEntryResult.UNSUPPORTED
    }
    if (isPipPermissionDenied(activity)) return PipEntryResult.PERMISSION_DENIED

    val attempts = listOf(
        PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setSeamlessResizeEnabled(true)
                    setExpandedAspectRatio(Rational(16, 9))
                    setAutoEnterEnabled(false)
                }
            }
            .build(),
        PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .build(),
        // Last direct attempt: no explicit aspect ratio, for OEM
        // builds that reject the ratio in fullscreen immersive.
        PictureInPictureParams.Builder().build()
    )
    for (params in attempts) {
        if (runCatching { activity.enterPictureInPictureMode(params) }.getOrDefault(false)) {
            return PipEntryResult.ENTERED
        }
    }
    // Last resort (Android 12+): seamless auto-enter via a
    // manufactured user-leave transition. Only attempted when the
    // params publish cleanly, and always verified afterwards --
    // see scheduleAutoEnterVerification.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && publishAutoEnterPipParams(activity)) {
        if (runCatching { activity.moveTaskToBack(true) }.getOrDefault(false)) {
            scheduleAutoEnterVerification(activity)
            return PipEntryResult.ENTERED
        }
        clearAutoEnterPipParams(activity)
    }
    Log.w("TouchUi", "enterPipMode: direct PiP entry refused by system")
    return PipEntryResult.FAILED
}

private val pipAutoEnterToken = Any()

/**
 * Verifies a moveTaskToBack auto-enter attempt: if PiP engaged, do
 * nothing (MainActivity tracks the mode change and clears the
 * params on actual PiP exit). If it did not, bring the task back
 * to the front and drop the published params, so a refused PiP
 * never strands the user on the launcher.
 */
private fun scheduleAutoEnterVerification(activity: Activity) {
    val handler = android.os.Handler(android.os.Looper.getMainLooper())
    handler.removeCallbacksAndMessages(pipAutoEnterToken)
    val check = Runnable {
        if (activity.isInPictureInPictureMode || activity.isFinishing || activity.isDestroyed) {
            return@Runnable
        }
        runCatching {
            // AppTask has no taskId accessor in this SDK; the app's
            // most recent task is this activity's (singleTop), so
            // bring the first own task forward.
            activity.getSystemService(android.app.ActivityManager::class.java)
                ?.appTasks
                ?.firstOrNull()
                ?.moveToFront()
        }
        clearAutoEnterPipParams(activity)
    }
    handler.postDelayed(check, pipAutoEnterToken, 2_500L)
}

/**
 * Publishes seamless auto-enter PiP params (Android 12+) so the
 * *current* user-leave transition (Home / Recents, from
 * MainActivity.onUserLeaveHint) can convert straight into PiP.
 * Only call while the user is already leaving; never pair this
 * with moveTaskToBack to manufacture a transition. Cleared when
 * the activity next resumes or exits PiP (see MainActivity).
 */
fun publishAutoEnterPipParams(activity: Activity): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val params = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(16, 9))
        .setSeamlessResizeEnabled(true)
        .setExpandedAspectRatio(Rational(16, 9))
        .setAutoEnterEnabled(true)
        .build()
    return runCatching { activity.setPictureInPictureParams(params) }.isSuccess
}

/** Clears any auto-enter params published for a user-leave PiP attempt. */
fun clearAutoEnterPipParams(activity: Activity) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    runCatching {
        activity.setPictureInPictureParams(
            PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .setAutoEnterEnabled(false)
                .build()
        )
    }
}

/** One-line-per-fact device state for the PiP failure dialog. */
fun pipDiagnostics(activity: Activity): String {
    val feature = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    val opMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val ops = activity.getSystemService(AppOpsManager::class.java)
        runCatching {
            ops?.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_PICTURE_IN_PICTURE,
                Process.myUid(),
                activity.packageName
            )
        }.getOrNull()
    } else {
        null
    }
    val opLabel = when (opMode) {
        AppOpsManager.MODE_ALLOWED -> "allowed"
        AppOpsManager.MODE_IGNORED -> "ignored"
        AppOpsManager.MODE_ERRORED -> "errored"
        AppOpsManager.MODE_DEFAULT -> "default"
        null -> "n/a"
        else -> "mode $opMode"
    }
    val resumed = runCatching {
        (activity as? androidx.lifecycle.LifecycleOwner)
            ?.lifecycle?.currentState
            ?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
            ?.toString()
            ?: "n/a"
    }.getOrDefault("n/a")
    val focused = runCatching { activity.hasWindowFocus() }.getOrDefault(false)
    return listOf(
        "PiP feature: $feature",
        "PiP permission op: $opLabel",
        "In multi-window: ${activity.isInMultiWindowMode}",
        "Activity resumed: $resumed",
        "Window focused: $focused",
        "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
    ).joinToString("\n")
}

/**
 * Damped phone UI scale derived from the font‑size setting: symbols and
 * pill paddings grow/shrink at roughly half the text rate so a doubled
 * font never doubles the chrome. Phone/tablet builds only; TV defaults
 * to 1f (no provider value set there).
 */
val LocalPhoneUiScale = compositionLocalOf { 1f }

/** Player-controls size factor (1f = Original); provided by PlayerScreen. */
val LocalPlayerControlsScale = compositionLocalOf { 1f }

val SidebarGlyph: ImageVector by lazy {
    ImageVector.Builder("Sidebar", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f) {
            moveTo(7f, 3.5f); lineTo(17f, 3.5f)
            curveTo(19.2f, 3.5f, 20.5f, 4.8f, 20.5f, 7f); lineTo(20.5f, 17f)
            curveTo(20.5f, 19.2f, 19.2f, 20.5f, 17f, 20.5f); lineTo(7f, 20.5f)
            curveTo(4.8f, 20.5f, 3.5f, 19.2f, 3.5f, 17f); lineTo(3.5f, 7f)
            curveTo(3.5f, 4.8f, 4.8f, 3.5f, 7f, 3.5f); close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(7.5f, 7f); lineTo(9.3f, 7f); lineTo(9.3f, 17f); lineTo(7.5f, 17f); close()
        }
    }.build()
}

@Composable
private fun PillIcon(item: DrawerItem, tint: Color, size: Modifier = Modifier.size(22.dp)) {
    if (item.icon != null) Icon(item.icon, null, size, tint)
    else if (item.iconRes != null) Icon(com.nuvio.tv.ui.util.rememberRawSvgPainter(item.iconRes), null, size, tint)
}

/** Icons only; the selected tab also shows its name, like Kairo / Anilife. */
@Composable
fun IconPillNav(
    items: List<DrawerItem>, selected: String?, expanded: Boolean, showToggle: Boolean = true,
    onToggle: () -> Unit, onClick: (String) -> Unit, modifier: Modifier = Modifier,
    widthScale: Float = 1f, heightScale: Float = 1f
) {
    if (!expanded) return
    val wScale = widthScale.coerceIn(0.7f, 2.0f)
    val hScale = heightScale.coerceIn(0.7f, 1.75f)
    val uiScale = LocalPhoneUiScale.current.coerceIn(0.88f, 1.45f)
    val effW = wScale * uiScale
    // Height growth is damped (and the pill wraps its items, so hiding
    // nav symbols already shrinks it) so the bar never gets too tall.
    val effH = (1f + (hScale - 1f) * 0.55f) * uiScale
    // Stable navigation-bar inset: the live inset can transiently read
    // zero during page transitions or after the player's immersive
    // show/hide cycle, which used to drop the pill onto the system
    // 3-button bar after navigating. Remember the largest inset seen
    // for this orientation and never go below it.
    val density = LocalDensity.current
    val orientation = LocalConfiguration.current.orientation
    val navBottomPx = WindowInsets.navigationBars.getBottom(density)
    var stableBottomPx by remember(orientation) { mutableIntStateOf(navBottomPx) }
    SideEffect {
        if (navBottomPx > stableBottomPx) stableBottomPx = navBottomPx
    }
    val bottomInset = with(density) { maxOf(navBottomPx, stableBottomPx).toDp() }
    Row(
        modifier
            .padding(
                start = 12.dp * uiScale,
                top = 12.dp * uiScale,
                end = 12.dp * uiScale,
                bottom = bottomInset + 12.dp * uiScale
            )
            .clip(RoundedCornerShape(50)).background(Color(0xF01E1E20))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp * effW, vertical = 6.dp * effH),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val on = item.route == selected
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (on) Color.White else Color.Transparent)
                    .clickable { onClick(item.route) }.padding(horizontal = 14.dp * effW, vertical = 10.dp * effH),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PillIcon(item, if (on) Color.Black else Color.White, Modifier.size(22.dp * effH))
                if (on) {
                    Spacer(Modifier.width(8.dp * uiScale))
                    Text(item.label, color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                }
            }
        }
        if (showToggle) {
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .clickable(onClick = onToggle).padding(horizontal = 14.dp * effW, vertical = 10.dp * effH),
                verticalAlignment = Alignment.CenterVertically
            ) { Icon(SidebarGlyph, null, Modifier.size(22.dp * effH), Color.White) }
        }
    }
}

/**
 * True when the device uses 3-button (not gesture) navigation. Primary signal
 * is the framework's config_navBarInteractionMode (0 = 3-button, 1 = gesture);
 * falls back to the secure navigation_mode setting (0 = 3-button).
 */
fun isThreeButtonNavigation(context: android.content.Context): Boolean {
    val systemResources = android.content.res.Resources.getSystem()
    val modeId = systemResources.getIdentifier("config_navBarInteractionMode", "integer", "android")
    if (modeId != 0) {
        return runCatching { systemResources.getInteger(modeId) }.getOrNull() == 0
    }
    val secureMode = android.provider.Settings.Secure.getInt(
        context.contentResolver, "navigation_mode", -1
    )
    return secureMode == 0
}

object CrashReporter {
    /** Saves a crash to a private file; on the next launch shows it and waits for the user. Returns true if it showed one. */
    fun showLastCrash(activity: android.app.Activity): Boolean {
        val file = java.io.File(activity.filesDir, "last_crash.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText(android.util.Log.getStackTraceString(error)) }
            previous?.uncaughtException(thread, error)
        }
        if (!file.exists()) return false
        val text = runCatching { file.readText() }.getOrDefault("").take(4000)
        file.delete()
        android.app.AlertDialog.Builder(activity)
            .setTitle("The app crashed last time")
            .setMessage(text)
            .setCancelable(false)
            .setPositiveButton("Continue") { _, _ -> activity.recreate() }
            .setNegativeButton("Close") { _, _ -> activity.finish() }
            .show()
        return true
    }
}

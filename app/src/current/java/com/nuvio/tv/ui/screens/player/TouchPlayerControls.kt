package com.nuvio.tv.ui.screens.player

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Close
import com.nuvio.tv.data.repository.SkipInterval
import com.nuvio.tv.core.player.normalizeOriginalAudioLanguageCode
import com.nuvio.tv.core.player.AUTO_PLAY_MORE_LABEL
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Sync
import com.nuvio.tv.ui.screens.player.secondaryaudio.DonorStatus
import com.nuvio.tv.ui.screens.player.secondaryaudio.SecondaryAudioSyncPanel
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.runtime.*
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nuvio.tv.domain.model.Video
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.key.type
import com.nuvio.tv.ui.mobile.isTvFlavorBuild
import com.nuvio.tv.ui.mobile.isPipFlavorBuild
import com.nuvio.tv.ui.mobile.TouchUiBridge
import com.nuvio.tv.ui.mobile.PipGlyph
import com.nuvio.tv.ui.mobile.enterPipMode
import com.nuvio.tv.ui.mobile.PipEntryResult
import com.nuvio.tv.ui.mobile.openPipPermissionSettings
import com.nuvio.tv.ui.mobile.pipDiagnostics
import android.widget.Toast
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.detail.formatReleaseDate
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.ui.theme.NuvioTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import com.nuvio.tv.ui.components.tvKeyClick

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** "0:47:12" style clock, matching the player's time readouts. */
private fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
    else "%d:%02d".format(s / 60, s % 60)
}

/** Wall-clock "12:12 am" for the top-right ending-time pill. */
private fun wallClockNow(): String =
    SimpleDateFormat("h:mm a", Locale.US).format(Calendar.getInstance().time)

/** Wall-clock "Ends at 12:34 am" at the given playback speed. */
private fun wallClockEndsIn(remainingMs: Long, speed: Float): String {
    val effectiveMs = if (speed > 0f) (remainingMs / speed).toLong() else remainingMs
    val cal = Calendar.getInstance().apply { timeInMillis += effectiveMs.coerceAtLeast(0L) }
    return "Ends at " + SimpleDateFormat("h:mm a", Locale.US).format(cal.time)
}

/** The 10-second jump either side of play/pause: just the glyph; on TV, ringed while focused. */
@Composable
private fun SeekCircleButton(
    forward: Boolean,
    compact: Boolean,
    tvBuild: Boolean = false,
    /** TV: the arrow pointing off this end of the row presses the button again. */
    outwardKey: Key? = null,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val controlsScale = com.nuvio.tv.ui.mobile.LocalPlayerControlsScale.current.coerceIn(0.7f, 2.0f)
    val iconScale = 1f + (controlsScale - 1f) * 0.45f
    Box(
        Modifier
            .size((if (compact) 48.dp else 56.dp) * controlsScale)
            .clip(CircleShape)
            .playerFocus(tvBuild && focused)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (!tvBuild || event.key != outwardKey) {
                    false
                } else {
                    if (event.type == KeyEventType.KeyDown) onClick()
                    true
                }
            }
            .then(if (tvBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (forward) Icons.Filled.Forward10 else Icons.Filled.Replay10,
            if (forward) "Forward 10 seconds" else "Back 10 seconds",
            tint = Color.White,
            modifier = Modifier.size((if (compact) 28.dp else 34.dp) * iconScale)
        )
    }
}

/** Lets the player screen's Back handling close the on-screen TV controls. */
class TvChromeHandle {
    /** True while the TV controls are on screen. */
    var shown by mutableStateOf(false)
    var dismiss: () -> Boolean = { false }
}

/** Play / pause: just the glyph; on TV, ringed while focused. */
@Composable
private fun BigPlayPause(playing: Boolean, loading: Boolean = false, buttonSize: androidx.compose.ui.unit.Dp = 84.dp, modifier: Modifier = Modifier, tvBuild: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val hot = tvBuild && focused
    val glyph = Color.White
    Box(
        modifier.size(buttonSize)
            .clip(CircleShape)
            .playerFocus(hot)
            .onFocusChanged { focused = it.isFocused }
            .then(if (tvBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        // While loading, the spinner takes the glyph's place.
        if (loading) {
            com.nuvio.tv.ui.components.LoadingIndicator(Modifier.size(buttonSize * 0.7f), color = Color.White)
        } else if (playing) {
            Canvas(Modifier.size(buttonSize * 0.4f)) {
                drawRect(glyph, Offset(size.width * 0.12f, 0f), Size(size.width * 0.28f, size.height))
                drawRect(glyph, Offset(size.width * 0.60f, 0f), Size(size.width * 0.28f, size.height))
            }
        } else {
            Icon(
                Icons.Filled.PlayArrow, "Play",
                tint = glyph,
                modifier = Modifier.size(buttonSize * 0.48f)
            )
        }
    }
}

/** Title-tap details sheet: cast with actor (real) name + character name. */
@Composable
private fun PlayerCastDetailsDialog(state: PlayerUiState, onDismiss: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(PlayerFocusStyle.Panel)
                .border(PlayerFocusStyle.EdgeWidth, PlayerFocusStyle.Edge, RoundedCornerShape(20.dp))
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            val heading = state.contentName?.takeIf { it.isNotBlank() } ?: state.title
            if (heading.isNotBlank()) {
                Text(heading, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            }
            val metaBit = listOfNotNull(
                state.releaseYear?.takeIf { it.isNotBlank() },
                state.currentEpisode?.let {
                    if (state.episodes.isNotEmpty()) "Episode $it of ${state.episodes.size}" else "Episode $it"
                }
            ).joinToString("  \u00B7  ")
            if (metaBit.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(metaBit, color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp)
            }
            state.description?.takeIf { it.isNotBlank() }?.let { overview ->
                Spacer(Modifier.height(10.dp))
                Text(overview, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 4)
            }
            Spacer(Modifier.height(16.dp))
            Text("Cast", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            val cast = state.castMembers
            if (cast.isEmpty()) {
                Text(
                    "No cast information available.",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 14.sp
                )
            } else {
                cast.forEach { member ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            val photo = member.photo?.takeIf { it.isNotBlank() }
                            if (photo != null) {
                                AsyncImage(
                                    model = photo,
                                    contentDescription = member.name,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Text(
                                    member.name.take(1).uppercase(),
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                member.name,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            val character = member.character?.takeIf { it.isNotBlank() }
                            if (character != null) {
                                Text(
                                    "as $character",
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 13.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Widest a bottom-row button may be so that every button fits the screen. */
private val LocalBarSlot = androidx.compose.runtime.compositionLocalOf { androidx.compose.ui.unit.Dp.Unspecified }

@Composable
private fun barSlot(wanted: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp {
    val slot = LocalBarSlot.current
    return if (slot == androidx.compose.ui.unit.Dp.Unspecified) wanted else minOf(wanted, slot)
}

/** Small icon-only bottom-bar button (48dp slot, 24dp glyph). */
@Composable
private fun BarIcon(
    icon: ImageVector,
    desc: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    tvBuild: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val hot = tvBuild && focused && enabled
    val controlsScale = com.nuvio.tv.ui.mobile.LocalPlayerControlsScale.current.coerceIn(0.7f, 2.0f)
    val iconScale = 1f + (controlsScale - 1f) * 0.45f
    val box = barSlot(48.dp * controlsScale)
    Box(
        modifier
            .size(box)
            .clip(CircleShape)
            .playerFocus(hot)
            .onFocusChanged { focused = it.isFocused }
            .then(if (tvBuild) Modifier.tvKeyClick(enabled = enabled, onClick = onClick) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, desc,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.38f),
            modifier = Modifier.size(minOf(24.dp * iconScale, box * 0.7f))
        )
    }
}

/** Time pill under the seekbar (elapsed left, remaining right). */
@Composable
private fun TimePill(text: String, emphasis: Float = 1f) {
    Box(
        Modifier
            .padding(horizontal = 4.dp, vertical = 5.dp)
    ) {
        Text(
            text,
            color = Color.White.copy(alpha = emphasis),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Hand-drawn three-band seekbar (played accent / buffered white / remaining dim) with its
 * own thumb, scrubbable by finger and by tap — the same visual language as the reference
 * player's timeline. [shownFraction] drives the bands while dragging; commit on release.
 */
private fun skipSegmentColor(type: String): Color = when (type.trim().lowercase()) {
    "op", "opening", "mixed-op", "intro" -> Color(0xFF8E6BFF)
    "recap" -> Color(0xFFFFB300)
    "ed", "ending", "mixed-ed", "outro", "credits" -> Color(0xFF2D9CDB)
    "movie-credits" -> Color(0xFF95A5A6)
    "post-credits" -> Color(0xFFE35D87)
    else -> Color(0xFF7C4DFF)
}

@Composable
private fun touchSkipLabel(type: String?, targetsPostCredits: Boolean): String =
    when (type?.trim()?.lowercase()) {
        "op", "opening", "mixed-op", "intro" -> stringResource(com.nuvio.tv.R.string.skip_intro)
        "ed", "ending", "mixed-ed", "outro", "credits" ->
            stringResource(if (targetsPostCredits) com.nuvio.tv.R.string.skip_to_post_credits else com.nuvio.tv.R.string.skip_ending)
        "movie-credits" ->
            stringResource(if (targetsPostCredits) com.nuvio.tv.R.string.skip_to_post_credits else com.nuvio.tv.R.string.skip_movie_credits)
        "recap" -> stringResource(com.nuvio.tv.R.string.skip_recap)
        else -> stringResource(com.nuvio.tv.R.string.skip_intro)
    }

@Composable
private fun TouchSeekBar(
    durationMs: Long,
    bufferedPositionMs: Long,
    shownFraction: Float,
    scrubbing: Boolean,
    accent: Color,
    segments: List<SkipInterval> = emptyList(),
    onScrubTo: (Long) -> Unit,
    onScrubStart: () -> Unit = {},
    onScrubEnd: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val trackHeight = if (scrubbing) 6.dp else 4.dp
    // Read duration through updated state so the gesture detectors never
    // restart (cancelling an in-progress scrub) when the timeline ticks.
    val currentDurationMs by rememberUpdatedState(durationMs)
    Box(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val d = currentDurationMs
                    if (d > 0) {
                        onScrubTo((offset.x / size.width * d).toLong())
                        // Tap-to-seek: commit immediately (no drag follows).
                        onScrubEnd()
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { onScrubStart() },
                    onDragEnd = { onScrubEnd() },
                    onDragCancel = { onScrubEnd() }
                ) { change, _ ->
                    change.consume()
                    val d = currentDurationMs
                    if (d > 0) {
                        onScrubTo((change.position.x / size.width * d).toLong())
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
            val thumbR = with(density) { (if (scrubbing) 8.dp else 6.dp).toPx() }
            val left = thumbR
            val right = (size.width - thumbR).coerceAtLeast(left)
            val trackW = right - left
            val cy = size.height / 2f
            val shownF = shownFraction.coerceIn(0f, 1f)
            val bufferedF = if (durationMs > 0) (bufferedPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            fun band(color: Color, fraction: Float) {
                val w = trackW * fraction
                if (w > 0f) {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, cy - trackHeight.toPx() / 2f),
                        size = Size(w, trackHeight.toPx()),
                        cornerRadius = CornerRadius(trackHeight.toPx() / 2f)
                    )
                }
            }
            drawRoundRect(
                color = Color.White.copy(alpha = 0.30f),
                topLeft = Offset(left, cy - trackHeight.toPx() / 2f),
                size = Size(trackW, trackHeight.toPx()),
                cornerRadius = CornerRadius(trackHeight.toPx() / 2f)
            )
            band(Color.White.copy(alpha = 0.50f), maxOf(bufferedF, shownF))
            band(accent, shownF)
            // Intro/outro/recap segment bands (AniLife-style markers):
            // drawn over the played portion so sections stay readable.
            if (durationMs > 0) {
                segments.forEach { segment ->
                    val startF = (segment.startTime * 1000.0 / durationMs).toFloat().coerceIn(0f, 1f)
                    val endF = (segment.endTime * 1000.0 / durationMs).toFloat().coerceIn(0f, 1f)
                    if (endF > startF) {
                        val segH = trackHeight.toPx() + with(density) { 2.dp.toPx() }
                        drawRoundRect(
                            color = skipSegmentColor(segment.type),
                            topLeft = Offset(left + trackW * startF, cy - segH / 2f),
                            size = Size(trackW * (endF - startF), segH),
                            cornerRadius = CornerRadius(segH / 2f)
                        )
                    }
                }
            }
            // Thumb
            val tx = left + trackW * shownF
            drawCircle(accent, radius = thumbR, center = Offset(tx, cy))
            drawCircle(Color.White, radius = thumbR * 0.38f, center = Offset(tx, cy))
        }
    }
}

@Composable
fun TouchPlayerControls(viewModel: PlayerViewModel, onExit: () -> Unit, windowed: Boolean = false, isFullscreen: Boolean = false, onToggleFullscreen: () -> Unit = {}, offlineStallVisible: Boolean = false, onBottomChromeHeight: (Int) -> Unit = {}, onControlsShown: (Boolean) -> Unit = {}, tvRootFocusRequester: FocusRequester? = null, tvChrome: TvChromeHandle? = null, tvOverlayUp: Boolean = false, modifier: Modifier = Modifier.fillMaxSize()) {
    val state by viewModel.uiState.collectAsState()
    val timeline by viewModel.playbackTimeline.collectAsState()
    val view = LocalView.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    var visible by remember { mutableStateOf(false) }
    // ClipBox-style popup cards (touch builds): audio / subtitles,
    // one at a time, inside the player box.
    var clipPopup by remember { mutableStateOf(ClipPopup.None) }
    var clipSubPage by remember { mutableStateOf(ClipSubPage.Root) }
    val secondaryAudio = viewModel.controller.secondaryAudio
    val secondary by secondaryAudio.state.collectAsState()
    var showAudioSync by remember { mutableStateOf(false) }
    LaunchedEffect(secondary.activeCode) {
        if (secondary.activeCode == null) showAudioSync = false
    }
    LaunchedEffect(clipPopup != ClipPopup.None) {
        if (clipPopup != ClipPopup.None) visible = true
    }
    var bottomChromePx by remember { mutableStateOf(0) }
    var pipDialogResult by remember { mutableStateOf<PipEntryResult?>(null) }
    // TV builds drive this touch chrome with D-pad/mouse instead of taps.
    val tvBuild = isTvFlavorBuild
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val rootFocusRequester = tvRootFocusRequester ?: remember { FocusRequester() }
    val playFocusRequester = remember { FocusRequester() }
    val tvLockFocusRequester = remember { FocusRequester() }
    var rootSelfFocused by remember { mutableStateOf(false) }
    var rootHasFocus by remember { mutableStateOf(false) }
    var rootChildFocused by remember { mutableStateOf(false) }
    var playerTopPx by remember { mutableFloatStateOf(0f) }
    var seekBarFocused by remember { mutableStateOf(false) }
    var episodesBtnFocused by remember { mutableStateOf(false) }
    var backBtnFocused by remember { mutableStateOf(false) }
    var speedChipFocused by remember { mutableStateOf(false) }
    var skipPillFocused by remember { mutableStateOf(false) }
    var skipIntroFocused by remember { mutableStateOf(false) }
    var skipDismissFocused by remember { mutableStateOf(false) }
    var showControlsForRemote by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Float?>(null) }
    var touches by remember { mutableIntStateOf(0) }
    var hudShow by remember { mutableStateOf(false) }
    var hudKind by remember { mutableIntStateOf(0) }
    var hudValue by remember { mutableFloatStateOf(0f) }
    var hudTick by remember { mutableIntStateOf(0) }
    var vol by remember {
        mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
            audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
    }
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
        config.screenWidthDp > config.screenHeightDp
    // Portrait windowed player (video is a 16:9 box at the top): compact chrome.
    val compact = windowed || !isLandscape

    // Video only: hide the status and navigation bars while the player is open.
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val savedBrightness = window?.attributes?.screenBrightness
        @Suppress("DEPRECATION")
        val savedStatusBarColor = window?.statusBarColor
        @Suppress("DEPRECATION")
        val savedNavigationBarColor = window?.navigationBarColor
        if (window != null && Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
        // Edge-to-edge with transparent system bars while the player is open
        // (fullscreen and windowed/half-screen alike): the video runs under
        // the bars instead of below a black strip with clock and battery.
        if (window != null) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            // Extend the window beyond the system bars so the video sits
            // under them (no black strip) in windowed mode too — toggling
            // decorFits alone is ignored once the window is attached.
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        }
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            if (window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                // Restore the app-wide edge-to-edge default from
                // MainActivity (decorFits=false). Restoring TRUE here left
                // Compose with a zero navigation-bar inset after leaving
                // the player, so the bottom pill ended up under the system
                // 3-button bar. Re-apply insets so the pill re-measures.
                WindowCompat.setDecorFitsSystemWindows(window, false)
                savedStatusBarColor?.let { window.statusBarColor = it }
                savedNavigationBarColor?.let { window.navigationBarColor = it }
                window.decorView.requestApplyInsets()
            }
            view.requestApplyInsets()
            if (window != null && savedBrightness != null) {
                val lp = window.attributes
                lp.screenBrightness = savedBrightness
                window.attributes = lp
            }
        }
    }
    LaunchedEffect(hudTick) {
        delay(900)
        hudShow = false
    }
    // Locked: a tap briefly flashes the lock badge, then fades (reference behavior).
    var lockFlashTick by remember { mutableIntStateOf(0) }
    var lockFlashShow by remember { mutableStateOf(false) }
    // Hold-to-unlock countdown shown inside the centre lock circle:
    // 0 = idle (lock icon), 3/2/1 while held, then controls unlock.
    // Releasing early cancels back to the lock icon.
    var unlockRemaining by remember { mutableIntStateOf(0) }
    // TV: the button that opened the current menu, so closing it returns there.
    val tvSubtitlesRequester = remember { FocusRequester() }
    val tvSpeedRequester = remember { FocusRequester() }
    val tvAudioRequester = remember { FocusRequester() }
    val tvSourcesRequester = remember { FocusRequester() }
    val tvEpisodesRequester = remember { FocusRequester() }
    val tvSeekRequester = remember { FocusRequester() }
    var tvOpener by remember { mutableStateOf<FocusRequester?>(null) }
    // Seconds skipped with the controls hidden, shown briefly so the press is visible.
    var tvSeekHintSeconds by remember { mutableIntStateOf(0) }
    var tvSeekHintTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tvSeekHintTick) {
        delay(1_500)
        tvSeekHintSeconds = 0
    }
    var tvSwallowSelectUp by remember { mutableStateOf(false) }
    var tvSkipPillShown by remember { mutableStateOf(false) }
    var tvLockFocused by remember { mutableStateOf(false) }
    var tvUnlockJob: kotlinx.coroutines.Job? by remember { mutableStateOf(null) }
    val unlockScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(lockFlashTick) {
        if (lockFlashTick > 0) {
            delay(1200)
            lockFlashShow = false
        }
    }

    val panelOpen = state.showSubtitleOverlay || state.showAudioOverlay || state.showSourcesPanel ||
        state.showEpisodesPanel || state.showSubtitleStylePanel || state.showMoreDialog ||
        state.showSpeedDialog || state.showChaptersPanel || state.showPartyPanel ||
        state.showDiscTitlesDialog ||
        state.showSubtitleTimingDialog
    // The system back gesture closes the player (or a settings panel first);
    // in true fullscreen it exits fullscreen first, like the reference.
    androidx.activity.compose.BackHandler(enabled = !panelOpen) {
        // TV boxes that report Back here (not as a key) follow the same order.
        if (tvBuild && tvChrome?.dismiss?.invoke() == true) return@BackHandler
        if (showAudioSync) {
            showAudioSync = false
            return@BackHandler
        }
        if (clipPopup != ClipPopup.None) {
            clipPopup = ClipPopup.None
            return@BackHandler
        }
        // PiP flavor option: Back opens the PiP window instead of leaving
        // (falls through to the normal exit if PiP refuses to start).
        val pipResult = if (isPipFlavorBuild && TouchUiBridge.pipEnabled.value && TouchUiBridge.pipOnBack.value) {
            activity?.let { enterPipMode(it) }
        } else {
            null
        }
        if (pipResult == PipEntryResult.ENTERED) {
            // PiP window is up; stay in the player underneath.
        } else if (pipResult == PipEntryResult.PERMISSION_DENIED) {
            // OEM permission gate: guide the user instead of just exiting.
            pipDialogResult = PipEntryResult.PERMISSION_DENIED
        } else if (pipResult == PipEntryResult.FAILED) {
            // PiP refused: show diagnostics and stay in the player
            // instead of silently exiting it for a refused PiP.
            pipDialogResult = PipEntryResult.FAILED
        } else if (offlineStallVisible || !isFullscreen) {
            // With the no-connection popup up, back must leave the player, not just fullscreen.
            onExit()
        } else {
            onToggleFullscreen()
        }
    }
    if (panelOpen) {
        // Tap outside the settings panel to go back to the video.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { back?.onBackPressed() } })
        return
    }
    if (state.showLoadingOverlay || state.error != null) return
    // In system PiP (mobiletest flavor only) only the video shows.
    if (isPipFlavorBuild && TouchUiBridge.pipMode.value) return

    // OEM PiP permission gate (e.g. MIUI/HyperOS): entry was refused
    // because the system picture-in-picture permission is off for this
    // app. Offer the settings screen that turns it on.
    val pipDiag = remember(pipDialogResult, activity) {
        if (pipDialogResult == PipEntryResult.FAILED) {
            activity?.let { pipDiagnostics(it) } ?: ""
        } else {
            ""
        }
    }
    val pipResultForDialog = pipDialogResult
    if (pipResultForDialog != null) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { pipDialogResult = null }) {
            Column(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(PlayerFocusStyle.Panel)
                    .border(PlayerFocusStyle.EdgeWidth, PlayerFocusStyle.Edge, RoundedCornerShape(16.dp))
                    .padding(20.dp)
            ) {
                Text(
                    stringResource(
                        if (pipResultForDialog == PipEntryResult.PERMISSION_DENIED) {
                            R.string.pip_blocked_title
                        } else {
                            R.string.pip_failed_title
                        }
                    ),
                    color = NuvioTheme.colors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(
                        if (pipResultForDialog == PipEntryResult.PERMISSION_DENIED) {
                            R.string.pip_blocked_text
                        } else {
                            R.string.pip_failed_text
                        }
                    ),
                    color = NuvioTheme.colors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (pipDiag.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        pipDiag,
                        color = NuvioTheme.colors.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        stringResource(R.string.pip_not_now),
                        color = NuvioTheme.colors.TextSecondary,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.clickable { pipDialogResult = null }.padding(8.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.pip_open_settings),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            pipDialogResult = null
                            activity?.let { openPipPermissionSettings(it) }
                        }.padding(8.dp)
                    )
                }
            }
        }
    }

    LaunchedEffect(visible, state.isPlaying, touches, drag != null, rootChildFocused, clipPopup) {
        // On TV a button always holds the focus, and every remote press restarts the wait.
        if (visible && state.isPlaying && drag == null && (tvBuild || !rootChildFocused) && clipPopup == ClipPopup.None) {
            delay(4000)
            // The focused button is about to disappear: keep the remote on the player.
            if (tvBuild && rootHasFocus) runCatching { rootFocusRequester.requestFocus() }
            visible = false
        }
    }
    // TV: a prompt over the video, or the subtitle delay bar, owns the remote.
    LaunchedEffect(tvOverlayUp, state.showSubtitleDelayOverlay) {
        if (tvBuild && (tvOverlayUp || state.showSubtitleDelayOverlay)) {
            if (state.showSubtitleDelayOverlay) runCatching { rootFocusRequester.requestFocus() }
            tvOpener = null
            visible = false
        }
    }
    // TV builds: anchor focus on the root so remote keys always land here,
    // and move focus to play whenever the controls are shown by remote or
    // a settings panel closes.
    LaunchedEffect(Unit) {
        if (tvBuild && !tvOverlayUp) runCatching { rootFocusRequester.requestFocus() }
    }
    LaunchedEffect(visible) {
        if (tvBuild && visible && showControlsForRemote) {
            showControlsForRemote = false
            playFocusRequester.requestFocusAfterFrames()
        }
    }
    LaunchedEffect(panelOpen) {
        if (tvBuild && !panelOpen && visible) {
            val opener = tvOpener
            if (opener != null) {
                tvOpener = null
                opener.requestFocusAfterFrames()
            } else if (!rootChildFocused) {
                playFocusRequester.requestFocusAfterFrames()
            }
        }
    }
    // TV focus containment: if focus ever leaves the player chrome while
    // the controls are shown (edge escape), pull it straight back to Play
    // so the pointer can never vanish or freeze.
    LaunchedEffect(visible, rootHasFocus, panelOpen) {
        if (tvBuild && visible && !rootHasFocus && !panelOpen) {
            runCatching { playFocusRequester.requestFocus() }
        }
    }
    fun send(event: PlayerEvent) {
        touches++
        viewModel.onEvent(event)
    }
    fun brightness(d: Float) {
        val window = activity?.window ?: return
        val lp = window.attributes
        val now = ((if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness) + d).coerceIn(0.02f, 1f)
        lp.screenBrightness = now
        window.attributes = lp
        hudKind = 0; hudValue = now; hudShow = true
        hudTick++
    }
    fun volume(d: Float) {
        vol = (vol + d).coerceIn(0f, 1f)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (vol * max).roundToInt(), 0)
        hudKind = 1; hudValue = vol; hudShow = true
        hudTick++
    }

    val locked = state.controlsLocked
    // Half-screen player: the card sits below the video, so nothing to lift it over.
    val chromeHeight = if (visible && !locked && !windowed) bottomChromePx else 0
    androidx.compose.runtime.SideEffect { onBottomChromeHeight(chromeHeight) }
    val centreShown = visible && !locked
    androidx.compose.runtime.SideEffect { onControlsShown(centreShown) }
    // TV locked player: park remote focus on the centre lock circle so an
    // OK-hold can run the same 3-2-1 unlock countdown as the touch hold.
    var tvWasLocked by remember { mutableStateOf(false) }
    LaunchedEffect(locked) {
        if (!tvBuild) return@LaunchedEffect
        if (locked) {
            // The lock takes effect at once, not when the controls time out.
            tvWasLocked = true
            visible = false
            runCatching { tvLockFocusRequester.requestFocusAfterFrames() }
        } else if (tvWasLocked) {
            // The lock circle is gone: give the remote back to the player.
            tvWasLocked = false
            runCatching { rootFocusRequester.requestFocus() }
        }
    }
    val skipMs = state.skipButtonSeconds.coerceIn(5, 300) * 1000L
    val duration = timeline.duration
    val position = if (drag != null && duration > 0) {
        (drag!!.coerceIn(0f, 1f) * duration).toLong()
    } else {
        timeline.currentPosition
    }
    val shownFraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    // TV: with the controls hidden, an intro/recap segment offers itself on screen.
    val tvSegment = state.activeSkipInterval?.takeIf { !state.skipIntervalDismissed }
    LaunchedEffect(tvSegment) {
        if (!tvBuild || tvSegment == null) return@LaunchedEffect
        tvSkipPillShown = true
        delay(8000)
        tvSkipPillShown = false
    }
    val tvSkipPill = tvBuild && !visible && !locked && !tvOverlayUp && tvSegment != null && tvSkipPillShown
    // TV: Back closes what is on screen before it leaves the player.
    if (tvBuild && tvChrome != null) {
        androidx.compose.runtime.SideEffect { tvChrome.shown = visible }
        androidx.compose.runtime.DisposableEffect(tvChrome) {
            tvChrome.dismiss = {
                when {
                    state.controlsLocked -> false
                    visible -> {
                        runCatching { rootFocusRequester.requestFocus() }
                        visible = false
                        true
                    }
                    tvSkipPillShown && state.activeSkipInterval != null && !state.skipIntervalDismissed -> {
                        tvSkipPillShown = false
                        true
                    }
                    else -> false
                }
            }
            onDispose {
                tvChrome.dismiss = { false }
                tvChrome.shown = false
            }
        }
    }
    val accent = Color(0xFFFFC107) // player accent (matches reference seekbar yellow)
    val seriesTitle = state.contentName?.takeIf { it.isNotBlank() } ?: state.title
    val episodeLabelRaw = when {
        state.currentSeason != null && state.currentEpisode != null ->
            "Episode ${state.currentEpisode}: ${state.currentEpisodeTitle ?: state.title}"
        state.currentEpisodeTitle != null -> state.currentEpisodeTitle!!
        else -> state.title
    }
    // Movies carry no separate episode line: showing the title twice (series + episode) is noise.
    val episodeLabel = if (episodeLabelRaw == seriesTitle) "" else episodeLabelRaw
    val hasPrevious = state.previousEpisode != null
    val hasNext = state.nextEpisode != null
    fun shows(control: com.nuvio.tv.data.local.PlayerControl) = control !in state.hiddenPlayerControls
    val showsPrevious = state.currentSeason != null && shows(com.nuvio.tv.data.local.PlayerControl.PREVIOUS_EPISODE)
    val showsNext = state.currentSeason != null && shows(com.nuvio.tv.data.local.PlayerControl.NEXT_EPISODE)

    Box(
        modifier
            .then(
                if (tvBuild) Modifier
                    .focusGroup()
                    .focusRequester(rootFocusRequester)
                    .onFocusChanged { focusState ->
                        rootHasFocus = focusState.hasFocus
                        rootSelfFocused = focusState.isFocused
                        rootChildFocused = focusState.hasFocus && !focusState.isFocused
                        if (focusState.hasFocus) touches++
                    }
                    .onPreviewKeyEvent { event ->
                        val isSelect = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                        // The release of an OK that already acted must not click
                        // whichever button took the focus meanwhile.
                        val freshPress = event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0
                        if (isSelect && freshPress) {
                            tvSwallowSelectUp = false
                        } else if (isSelect && tvSwallowSelectUp) {
                            if (event.type == KeyEventType.KeyUp) tvSwallowSelectUp = false
                            return@onPreviewKeyEvent true
                        }
                        // Any remote press while the chrome is up resets the
                        // auto-hide timer (arrow navigation alone must not
                        // let the controls vanish mid-browse).
                        if (event.type == KeyEventType.KeyDown && visible) touches++
                        when {
                            event.type != KeyEventType.KeyDown -> false
                            event.key == Key.Back -> false
                            state.showSubtitleDelayOverlay -> false
                            // Play/pause keys bring the controls up so the result can
                            // be seen; the player itself still acts on them. Wind keys
                            // only seek, like Left and Right.
                            !visible && !locked && (event.key == Key.MediaPlayPause || event.key == Key.MediaPlay ||
                                event.key == Key.MediaPause) -> {
                                visible = true
                                showControlsForRemote = true
                                touches++
                                false
                            }
                            // A held OK (e.g. still down after unlocking) acts once only.
                            !visible && isSelect && !freshPress -> true
                            !visible -> {
                                val isSideways = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                                val isArrow = isSideways || event.key == Key.DirectionUp || event.key == Key.DirectionDown
                                // Media, volume and other keys are not ours.
                                if (!isSelect && !isArrow) {
                                    false
                                } else {
                                    if (locked) {
                                        // Locked on TV: stay locked and park focus
                                        // on the centre lock circle (hold OK to
                                        // run the unlock countdown).
                                        runCatching { tvLockFocusRequester.requestFocus() }
                                    } else if (isSelect && tvSkipPill) {
                                        tvSwallowSelectUp = true
                                        send(PlayerEvent.OnSkipIntro)
                                    } else if (isSideways) {
                                        // Seek only: the controls stay hidden.
                                        if (duration > 0 && !timeline.isLive) {
                                            val step = if (event.key == Key.DirectionLeft) -10 else 10
                                            send(PlayerEvent.OnSeekBy(step * 1_000L))
                                            tvSeekHintSeconds = if (tvSeekHintSeconds * step > 0) tvSeekHintSeconds + step else step
                                            tvSeekHintTick++
                                        }
                                    } else {
                                        if (isSelect) {
                                            tvSwallowSelectUp = true
                                            send(PlayerEvent.OnPlayPause)
                                        }
                                        visible = true
                                        showControlsForRemote = true
                                    }
                                    touches++
                                    true
                                }
                            }
                            // Focus fell back to the root itself (escaped past
                            // an edge control): arrows pull it back onto Play
                            // so the pointer never vanishes; OK toggles play.
                            rootSelfFocused && (event.key == Key.DirectionLeft || event.key == Key.DirectionRight || event.key == Key.DirectionUp || event.key == Key.DirectionDown) -> {
                                runCatching { playFocusRequester.requestFocus() }
                                true
                            }
                            rootSelfFocused && (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter) -> {
                                send(PlayerEvent.OnPlayPause)
                                true
                            }
                            // NOTE: no CENTER branch for focused children — a
                            // focused control must receive its own OK press
                            // (tvKeyClick/clickable) instead of focus being
                            // stolen back to play.
                            else -> false
                        }
                    }
                    .focusable()
                else Modifier
            )
            .onGloballyPositioned { playerTopPx = it.positionInWindow().y }
            .pointerInput(locked) {
                detectTapGestures(
                    onTap = {
                        if (locked) {
                            lockFlashShow = true
                            lockFlashTick++
                        } else {
                            visible = !visible
                        }
                    },
                    onDoubleTap = {
                        if (!locked) {
                            // Like VLC: left third = back 10s, middle = play/pause, right third = forward 10s.
                            val third = size.width / 3f
                            when {
                                it.x < third -> send(PlayerEvent.OnSeekBy(-10_000L))
                                it.x > third * 2 -> send(PlayerEvent.OnSeekBy(10_000L))
                                else -> send(PlayerEvent.OnPlayPause)
                            }
                        }
                    }
                )
            }
            .pointerInput(locked) {
                // Swipe up/down: left half = brightness, right half = volume. Locked: ignored.
                // Touch devices only (universal included): the top and bottom 10%
                // of the screen stay clear of this gesture so system gesture
                // navigation (swipe up to close the app) works. TV builds keep
                // full-height swipes (remote/mouse driven, no gesture navigation).
                var verticalSwipeEnabled = true
                detectVerticalDragGestures(
                    onDragStart = { start ->
                        verticalSwipeEnabled = if (tvBuild) {
                            true
                        } else if (windowed) {
                            // Half-screen (windowed) player: the dead zones are
                            // the top/bottom 10% of the SCREEN (where system
                            // gesture navigation lives), mapped into this box —
                            // so swipes starting at the box's own mid-screen
                            // edges still work, and the true edge strips stay clear.
                            val screenHeightPx = view.height.toFloat().coerceAtLeast(size.height.toFloat())
                            val globalY = playerTopPx + start.y
                            globalY > screenHeightPx * 0.10f && globalY < screenHeightPx * 0.90f
                        } else {
                            val edgeZonePx = size.height * 0.10f
                            start.y > edgeZonePx && start.y < size.height - edgeZonePx
                        }
                    },
                    onDragEnd = { verticalSwipeEnabled = true },
                    onDragCancel = { verticalSwipeEnabled = true }
                ) { change, dy ->
                    if (locked || !verticalSwipeEnabled) return@detectVerticalDragGestures
                    change.consume()
                    val d = -dy / size.height * 1.5f
                    if (change.position.x < size.width / 2f) brightness(d) else volume(d)
                }
            }
    ) {
        if (hudShow && !locked) {
            Column(
                Modifier.align(if (hudKind == 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(if (hudKind == 0) "Brightness" else "Volume", color = Color.White, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(8.dp).height(150.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x66FFFFFF)),
                    contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(hudValue.coerceIn(0f, 1f)).background(Color.White))
                }
                Spacer(Modifier.height(8.dp))
                Text((hudValue * 100).roundToInt().toString() + "%", color = Color.White, fontSize = 12.sp)
            }
        }
        if (!visible) {
            if (locked && (lockFlashShow || unlockRemaining > 0 || tvBuild)) {
                Box(
                    Modifier.align(Alignment.Center).size(84.dp).clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .playerFocus(tvBuild && tvLockFocused)
                        .then(
                            if (tvBuild) Modifier
                                .focusRequester(tvLockFocusRequester)
                                .onFocusChanged { tvLockFocused = it.isFocused }
                                .onPreviewKeyEvent { event ->
                                    // Remote hold-to-unlock: same 3-2-1 countdown
                                    // as the touch hold; letting go cancels.
                                    val select = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                                    if (!select) {
                                        false
                                    } else if (event.type == KeyEventType.KeyDown) {
                                        if (event.nativeKeyEvent.repeatCount == 0 && tvUnlockJob == null) {
                                            tvUnlockJob = unlockScope.launch {
                                                unlockRemaining = 3
                                                delay(1_000)
                                                unlockRemaining = 2
                                                delay(1_000)
                                                unlockRemaining = 1
                                                delay(1_000)
                                                unlockRemaining = 0
                                                tvUnlockJob = null
                                                viewModel.onEvent(PlayerEvent.OnSetControlsLocked(false))
                                            }
                                        }
                                        true
                                    } else {
                                        tvUnlockJob?.cancel()
                                        tvUnlockJob = null
                                        if (unlockRemaining > 0) unlockRemaining = 0
                                        true
                                    }
                                }
                                .focusable()
                            else Modifier
                        )
                        // Hold the centre lock: 3-2-1 counts down inside
                        // the circle, then the player unlocks. Letting go
                        // early cancels back to the lock icon.
                        .pointerInput(locked) {
                            if (!locked) return@pointerInput
                            awaitPointerEventScope {
                                while (true) {
                                    var pressed = false
                                    while (!pressed) {
                                        val downEvent = awaitPointerEvent()
                                        val change = downEvent.changes.firstOrNull() ?: continue
                                        if (change.pressed && !change.previousPressed) pressed = true
                                    }
                                    val unlockJob = unlockScope.launch {
                                        unlockRemaining = 3
                                        delay(1_000)
                                        unlockRemaining = 2
                                        delay(1_000)
                                        unlockRemaining = 1
                                        delay(1_000)
                                        unlockRemaining = 0
                                        viewModel.onEvent(PlayerEvent.OnSetControlsLocked(false))
                                    }
                                    var released = false
                                    while (!released && unlockJob.isActive) {
                                        val upEvent = awaitPointerEvent()
                                        val change = upEvent.changes.firstOrNull() ?: break
                                        if (!change.pressed && change.previousPressed) released = true
                                    }
                                    if (unlockJob.isActive) {
                                        unlockJob.cancel()
                                        unlockRemaining = 0
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (unlockRemaining > 0) {
                        Text(
                            text = unlockRemaining.toString(),
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(Icons.Filled.Lock, "Locked", tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                }
            }
            if (tvBuild && tvSeekHintSeconds != 0) {
                Text(
                    (if (tvSeekHintSeconds > 0) "+${tvSeekHintSeconds}s" else "${tvSeekHintSeconds}s") +
                        "   ${clock(position)} / ${clock(duration)}",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 18.dp, vertical = 9.dp)
                )
            }
            // TV: the intro/recap offer; OK takes it, Back closes it.
            if (tvSkipPill && tvSegment != null) {
                Row(
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 32.dp, bottom = 32.dp)
                        .clip(PlayerFocusStyle.Pill)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .playerFocus(true, PlayerFocusStyle.Pill)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(
                        touchSkipLabel(tvSegment.type, state.activeSkipTargetsPostCredits),
                        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold
                    )
                }
            }
            return@Box
        }

        // ---- Top gradient scrim (title readable over bright frames) ----
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(if (compact) 84.dp else 132.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.62f),
                        1f to Color.Transparent
                    )
                )
        )
        // ---- Top-left: back + series title (bold) + episode line ----
        Row(
            Modifier.align(Alignment.TopStart)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(start = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .playerFocus(tvBuild && backBtnFocused)
                    .onFocusChanged { backBtnFocused = it.isFocused }
                    // On TV the arrow always leaves; the remote's Back closes layers first.
                    .then(if (tvBuild) Modifier.tvKeyClick { onExit() } else Modifier)
                    .clickable { if (tvBuild) onExit() else back?.onBackPressed() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.padding(top = 6.dp)) {
                if (!windowed && seriesTitle.isNotBlank()) {
                    Text(
                        seriesTitle, color = Color.White, fontSize = 20.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1
                    )
                }
                if (!windowed && episodeLabel.isNotBlank()) {
                    Text(
                        episodeLabel, color = Color.White.copy(alpha = 0.92f), fontSize = 14.sp,
                        maxLines = 1
                    )
                }
            }
        }
        // ---- Top-right: clock pill + playlist/enlarge icon under it ----
        Column(
            Modifier.align(Alignment.TopEnd)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(end = 16.dp, top = 8.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val remainingMs = (duration - position).coerceAtLeast(0L)
            Box(
                Modifier.padding(horizontal = 4.dp, vertical = 7.dp)
            ) {
                Text(
                    "${wallClockNow()} — ${wallClockEndsIn(remainingMs, state.playbackSpeed)}",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium
                )
            }
            // Episodes overlay button: hidden while windowed (the panel
            // below already lists episodes); shown in fullscreen touch/TV.
            if (state.currentSeason != null && !windowed && shows(com.nuvio.tv.data.local.PlayerControl.EPISODES)) {
                Box(
                    Modifier.size(48.dp)
                        .clip(CircleShape)
                        .playerFocus(tvBuild && episodesBtnFocused)
                        .focusRequester(tvEpisodesRequester)
                        .onFocusChanged { episodesBtnFocused = it.isFocused }
                        .then(if (tvBuild) Modifier.tvKeyClick { tvOpener = tvEpisodesRequester; send(PlayerEvent.OnShowEpisodesPanel) } else Modifier)
                        .clickable { tvOpener = tvEpisodesRequester; send(PlayerEvent.OnShowEpisodesPanel) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.List, "Episodes", tint = Color.White, modifier = Modifier.size(26.dp))
                }
            }
        }

        // ---- Center transport row (full row in every orientation: circular
        // seek buttons flank the play button, AniLife-style) ----
        Row(
            Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.skipButtonEnabled) {
                SeekCircleButton(forward = false, compact = compact, tvBuild = tvBuild, outwardKey = if (isRtl) Key.DirectionRight else Key.DirectionLeft) {
                    send(PlayerEvent.OnSeekBy(-10_000L))
                }
            }
            // Centre glyph must not flip while a seek buffers:
            // ExoPlayer/MPV report isPlaying=false during buffering even
            // when playback continues, which flashed pause->play->pause
            // on every +/-10s or double-tap seek. Freeze the glyph at
            // its last settled (non-buffering) state; a real play/pause
            // press still lands once buffering ends.
            var displayedPlaying by remember { mutableStateOf(state.isPlaying) }
            LaunchedEffect(state.isPlaying, state.isBuffering, state.isExoBufferingWithPlayIntent, state.isSeekBuffering) {
                // Frozen during buffering, during play-intent buffering, and
                // during seek-caused buffering (engines report isPlaying=false
                // mid-seek even though playback continues).
                if (!state.isBuffering && !state.isExoBufferingWithPlayIntent && !state.isSeekBuffering) {
                    displayedPlaying = state.isPlaying
                }
            }
            BigPlayPause(displayedPlaying || secondary.holding, loading = (state.isBuffering && !(state.isSeekBuffering && !tvBuild)) || secondary.holding, buttonSize = (if (compact) 64.dp else 84.dp) * state.playerControlsScale.coerceIn(0.7f, 2.0f), modifier = Modifier.then(if (tvBuild) Modifier.focusRequester(playFocusRequester) else Modifier), tvBuild = tvBuild) { send(PlayerEvent.OnPlayPause) }
            if (state.skipButtonEnabled) {
                SeekCircleButton(forward = true, compact = compact, tvBuild = tvBuild, outwardKey = if (isRtl) Key.DirectionLeft else Key.DirectionRight) {
                    send(PlayerEvent.OnSeekBy(10_000L))
                }
            }
        }

        // ---- Bottom gradient scrim + seekbar + action rows ----
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.32f to Color.Black.copy(alpha = 0.68f),
                        1f to Color.Black.copy(alpha = 0.94f)
                    )
                )
                .displayCutoutPadding()
                .padding(start = 20.dp, end = 20.dp, top = if (compact) 12.dp else 28.dp, bottom = 8.dp)
                .onSizeChanged { bottomChromePx = it.height }
        ) {
            // Touch skip button (mirrors the TV SkipIntroButton): shown
            // while the playhead is inside an intro/outro/recap segment.
            val activeSegment = state.activeSkipInterval
            if (activeSegment != null && !state.skipIntervalDismissed) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.clip(PlayerFocusStyle.Pill)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .playerFocus(tvBuild && skipIntroFocused, PlayerFocusStyle.Pill)
                            .onFocusChanged { skipIntroFocused = it.isFocused }
                            .then(if (tvBuild) Modifier.tvKeyClick { send(PlayerEvent.OnSkipIntro) } else Modifier)
                            .clickable { send(PlayerEvent.OnSkipIntro) }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.SkipNext, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Text(
                                touchSkipLabel(activeSegment.type, state.activeSkipTargetsPostCredits),
                                color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.size(36.dp).clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .playerFocus(tvBuild && skipDismissFocused)
                            .onFocusChanged { skipDismissFocused = it.isFocused }
                            .then(if (tvBuild) Modifier.tvKeyClick { send(PlayerEvent.OnDismissSkipIntro) } else Modifier)
                            .clickable { send(PlayerEvent.OnDismissSkipIntro) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Close, "Dismiss", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(Modifier.weight(1f)) {
                    TouchSeekBar(
                        durationMs = duration,
                        bufferedPositionMs = timeline.bufferedPosition,
                        shownFraction = shownFraction,
                        scrubbing = drag != null || (tvBuild && seekBarFocused),
                        accent = accent,
                        segments = state.skipIntervals,
                        onScrubTo = { ms ->
                            if (duration > 0) drag = (ms.toFloat() / duration).coerceIn(0f, 1f)
                        },
                        onScrubStart = { drag = drag ?: shownFraction },
                        onScrubEnd = {
                            val target = drag
                            drag = null
                            if (target != null && duration > 0) {
                                send(PlayerEvent.OnSeekTo((target.coerceIn(0f, 1f) * duration).toLong()))
                            }
                        },
                        modifier = Modifier.playerFocus(tvBuild && seekBarFocused, PlayerFocusStyle.Pill).then(
                            if (tvBuild) Modifier
                                .focusRequester(tvSeekRequester)
                                .onFocusChanged { seekBarFocused = it.isFocused }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) {
                                        false
                                    } else when (event.key) {
                                        Key.DirectionLeft -> { send(PlayerEvent.OnSeekBy(if (event.nativeKeyEvent.repeatCount == 0) -10_000L else -30_000L)); true }
                                        Key.DirectionRight -> { send(PlayerEvent.OnSeekBy(if (event.nativeKeyEvent.repeatCount == 0) 10_000L else 30_000L)); true }
                                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { send(PlayerEvent.OnPlayPause); true }
                                        else -> false
                                    }
                                }
                                .onKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) {
                                        false
                                    } else when (event.key) {
                                        Key.DirectionLeft -> { send(PlayerEvent.OnSeekBy(if (event.nativeKeyEvent.repeatCount == 0) -10_000L else -30_000L)); true }
                                        Key.DirectionRight -> { send(PlayerEvent.OnSeekBy(if (event.nativeKeyEvent.repeatCount == 0) 10_000L else 30_000L)); true }
                                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { send(PlayerEvent.OnPlayPause); true }
                                        else -> false
                                    }
                                }
                                .focusable()
                            else Modifier
                        )
                    )
                }
                if (state.skipButtonEnabled) {
                    Box(
                        Modifier.clip(PlayerFocusStyle.Pill)
                            .playerFocus(tvBuild && skipPillFocused, PlayerFocusStyle.Pill)
                            .onFocusChanged { skipPillFocused = it.isFocused }
                            .then(if (tvBuild) Modifier.tvKeyClick { send(PlayerEvent.OnSeekBy(skipMs)) } else Modifier)
                            .clickable { send(PlayerEvent.OnSeekBy(skipMs)) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "+${state.skipButtonSeconds.coerceIn(5, 300)}s",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TimePill(clock(position))
                TimePill("-" + clock((duration - position).coerceAtLeast(0L)), emphasis = 0.68f)
            }
            Spacer(Modifier.height(6.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
            val barButtons = listOf(
                shows(com.nuvio.tv.data.local.PlayerControl.LOCK), showsPrevious, showsNext,
                shows(com.nuvio.tv.data.local.PlayerControl.SUBTITLES), shows(com.nuvio.tv.data.local.PlayerControl.SPEED), shows(com.nuvio.tv.data.local.PlayerControl.AUDIO),
                !windowed && shows(com.nuvio.tv.data.local.PlayerControl.SOURCES), shows(com.nuvio.tv.data.local.PlayerControl.ASPECT),
                !tvBuild && isPipFlavorBuild && TouchUiBridge.pipEnabled.value && shows(com.nuvio.tv.data.local.PlayerControl.PICTURE_IN_PICTURE),
                !tvBuild
            ).count { it }.coerceAtLeast(1)
            val barGap = if (isLandscape) 6.dp else 0.dp
            androidx.compose.runtime.CompositionLocalProvider(
                LocalBarSlot provides (maxWidth - barGap * barButtons) / barButtons
            ) {
            Row(
                Modifier.fillMaxWidth(),
                // TV: settings left; previous, next and lock right. Phones and tablets: the mirror.
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val settingsGroup: @Composable () -> Unit = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (shows(com.nuvio.tv.data.local.PlayerControl.SUBTITLES)) {
                            BarIcon(Icons.Filled.Subtitles, "Subtitles", modifier = Modifier.focusRequester(tvSubtitlesRequester), tvBuild = tvBuild) {
                                tvOpener = tvSubtitlesRequester
                                if (tvBuild) send(PlayerEvent.OnShowSubtitleOverlay) else { clipSubPage = ClipSubPage.Root; clipPopup = ClipPopup.Subtitles }
                            }
                        }
                        // Playback speed chip: shows the current rate, opens the
                        // speed picker (0.25x-2x) shared with the audio settings.
                        if (shows(com.nuvio.tv.data.local.PlayerControl.SPEED)) {
                            Box(
                                Modifier.size(barSlot(48.dp))
                                    .clip(CircleShape)
                                    .playerFocus(tvBuild && speedChipFocused)
                                    .focusRequester(tvSpeedRequester)
                                    .onFocusChanged { speedChipFocused = it.isFocused }
                                    .then(if (tvBuild) Modifier.tvKeyClick { tvOpener = tvSpeedRequester; send(PlayerEvent.OnShowSpeedDialog) } else Modifier)
                                    .clickable { tvOpener = tvSpeedRequester; send(PlayerEvent.OnShowSpeedDialog) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    formatSpeedLabel(state.playbackSpeed),
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        // Audio-track symbol (not volume, not a gear): this
                        // button only opens the audio settings panel.
                        if (shows(com.nuvio.tv.data.local.PlayerControl.AUDIO)) {
                            BarIcon(Icons.Filled.Audiotrack, "Audio", modifier = Modifier.focusRequester(tvAudioRequester), tvBuild = tvBuild) {
                                tvOpener = tvAudioRequester
                                send(PlayerEvent.OnAudioPopupOpened)
                                if (tvBuild) send(PlayerEvent.OnShowAudioOverlay) else clipPopup = ClipPopup.Audio
                            }
                        }
                        // Only while another stream's audio is playing.
                        if (secondary.activeCode != null) {
                            BarIcon(Icons.Filled.Sync, "Sync audio", tvBuild = tvBuild) { showAudioSync = true }
                        }
                        // Sources/servers button: opens the same source panel
                        // as the portrait pill, so the source can be changed
                        // from fullscreen too. Hidden in the windowed portrait
                        // player, where the source chips sit below the video.
                        if (!windowed && shows(com.nuvio.tv.data.local.PlayerControl.SOURCES)) {
                            BarIcon(Icons.Filled.Dns, "Sources", modifier = Modifier.focusRequester(tvSourcesRequester), tvBuild = tvBuild) {
                                tvOpener = tvSourcesRequester
                                send(PlayerEvent.OnShowSourcesPanel)
                            }
                        }
                        // Fit button: cycles the video resize mode (Fit / Fit
                        // Height / Cinema Zoom...), kept separate from fullscreen.
                        if (shows(com.nuvio.tv.data.local.PlayerControl.ASPECT)) {
                            BarIcon(Icons.Filled.AspectRatio, "Fit screen", tvBuild = tvBuild) { send(PlayerEvent.OnToggleAspectRatio) }
                        }
                        // Fullscreen button (far right, like the reference):
                        // expands the windowed box to fill the whole screen.
                        if (!tvBuild) {
                            // PiP button (mobiletest flavor, master switch on):
                            // floats the playing video in a resizable PiP window.
                            if (isPipFlavorBuild && TouchUiBridge.pipEnabled.value && shows(com.nuvio.tv.data.local.PlayerControl.PICTURE_IN_PICTURE)) {
                                BarIcon(PipGlyph, "Picture-in-picture", tvBuild = tvBuild) {
                                    when (activity?.let { enterPipMode(it) }) {
                                        PipEntryResult.ENTERED, null -> Unit
                                        PipEntryResult.PERMISSION_DENIED -> pipDialogResult = PipEntryResult.PERMISSION_DENIED
                                        PipEntryResult.UNSUPPORTED ->
                                            Toast.makeText(context, R.string.pip_unsupported, Toast.LENGTH_SHORT).show()
                                        PipEntryResult.FAILED -> pipDialogResult = PipEntryResult.FAILED
                                    }
                                }
                            }
                            BarIcon(
                                if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                if (isFullscreen) "Exit fullscreen" else "Fullscreen",
                                tvBuild = tvBuild
                            ) { onToggleFullscreen() }
                        }
                    }
                }
                // Lock sits in the screen corner on both sides.
                val episodeGroup: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!tvBuild) {
                            if (shows(com.nuvio.tv.data.local.PlayerControl.LOCK)) {
                                BarIcon(
                                    if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                    if (locked) "Unlock controls" else "Lock controls",
                                    tvBuild = tvBuild
                                ) {
                                    // Lock toggle: local state drives tap blocking; persisted flag mirrors it.
                                    viewModel.onEvent(PlayerEvent.OnSetControlsLocked(!locked))
                                }
                            }
                        }
                        if (showsPrevious) {
                            BarIcon(Icons.Filled.SkipPrevious, "Previous episode", enabled = hasPrevious, tvBuild = tvBuild) {
                                send(PlayerEvent.OnPreviousEpisode)
                            }
                        }
                        if (showsNext) {
                            BarIcon(Icons.Filled.SkipNext, "Next episode", enabled = hasNext, tvBuild = tvBuild) {
                                send(PlayerEvent.OnNextEpisode)
                            }
                        }
                        if (tvBuild) {
                            if (shows(com.nuvio.tv.data.local.PlayerControl.LOCK)) {
                                BarIcon(
                                    if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                                    if (locked) "Unlock controls" else "Lock controls",
                                    tvBuild = tvBuild
                                ) {
                                    // Lock toggle: local state drives tap blocking; persisted flag mirrors it.
                                    viewModel.onEvent(PlayerEvent.OnSetControlsLocked(!locked))
                                }
                            }
                        }
                    }
                }
                if (tvBuild) {
                    settingsGroup()
                    episodeGroup()
                } else {
                    episodeGroup()
                    settingsGroup()
                }
            }
            }
            }
        }
        // With the controls hidden there is no spinner, so say why the video is waiting.
        if (secondary.holding && !visible) {
            androidx.compose.material3.CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        if (showAudioSync && secondary.activeCode != null) {
            SecondaryAudioSyncPanel(
                state = secondary,
                onAdjust = secondaryAudio::adjustDelay,
                onAuto = secondaryAudio::autoSyncAgain,
                onClose = { showAudioSync = false },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        if (clipPopup != ClipPopup.None) {
            ClipPopupScrim(
                onDismiss = {
                    clipPopup = ClipPopup.None
                    clipSubPage = ClipSubPage.Root
                },
                maxWidth = when {
                    clipPopup == ClipPopup.Audio -> 560.dp
                    clipPopup == ClipPopup.Subtitles &&
                        clipSubPage == ClipSubPage.Language -> 560.dp
                    clipPopup == ClipPopup.Subtitles &&
                        clipSubPage == ClipSubPage.Appearance -> 420.dp
                    else -> 340.dp
                }
            ) {
                when (clipPopup) {
                    ClipPopup.Audio -> ClipAudioPopup(
                        state = state,
                        originalCode = normalizeOriginalAudioLanguageCode(
                            viewModel.controller.contentLanguage
                        ),
                        secondary = secondary,
                        onSelectSecondary = { code ->
                            clipPopup = ClipPopup.None
                            secondaryAudio.select(code)
                        },
                        onSelectTrack = { index ->
                            clipPopup = ClipPopup.None
                            secondaryAudio.chooseFileAudio()
                            send(PlayerEvent.OnSelectAudioTrack(index))
                        },
                        onSelectDesired = { label ->
                            if (!label.equals(AUTO_PLAY_MORE_LABEL, ignoreCase = true)) {
                                clipPopup = ClipPopup.None
                            }
                            // A language another stream can supply is added to this
                            // picture; otherwise the whole stream is switched.
                            val entry = secondary.entries.firstOrNull {
                                it.label == label && it.status != DonorStatus.NOT_FOUND
                            }
                            if (entry != null) {
                                secondaryAudio.select(entry.code)
                            } else {
                                if (!label.equals(AUTO_PLAY_MORE_LABEL, ignoreCase = true)) secondaryAudio.chooseFileAudio()
                                send(PlayerEvent.OnSelectDesiredAudioLanguage(label))
                            }
                        },
                        onHideAllLanguages = {
                            send(PlayerEvent.OnHideAllAudioLanguages)
                        },
                        onAdvanced = {
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnShowAudioOverlay)
                        }
                    )
                    ClipPopup.Subtitles -> ClipSubtitlesPopup(
                        state = state,
                        page = clipSubPage,
                        onPageChange = { clipSubPage = it },
                        onToggleSubtitles = { turnOn ->
                            clipPopup = ClipPopup.None
                            if (turnOn) {
                                val firstIndex = state.serverSubtitleTracks
                                    .ifEmpty { state.subtitleTracks }
                                    .firstOrNull()?.index
                                if (firstIndex != null) {
                                    send(PlayerEvent.OnSelectSubtitleTrack(firstIndex))
                                }
                            } else {
                                send(PlayerEvent.OnDisableSubtitles)
                            }
                        },
                        onOpenAutoSync = {
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnOpenSubtitleSyncPanel)
                        },
                        onSelectInternal = { index ->
                            send(PlayerEvent.OnSelectSubtitleTrack(index))
                        },
                        onSelectAddon = { subtitle ->
                            send(PlayerEvent.OnSelectAddonSubtitle(subtitle))
                        },
                        onDisableSubtitles = {
                            send(PlayerEvent.OnDisableSubtitles)
                        },
                        onStyleEvent = { send(it) },
                        onAdjustDelay = { delta ->
                            send(PlayerEvent.OnAdjustSubtitleDelay(delta, showOverlay = false))
                        },
                        onResetDelay = {
                            send(PlayerEvent.OnResetSubtitleDelay(showOverlay = false))
                        }
                    )
                    ClipPopup.None -> Unit
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Portrait below-player panel (reference layout): title, score/episode line,
// synopsis, series row, source chip row, episode header + filter + list.
// Rendered by PlayerScreen under the video in portrait; all data comes from
// PlayerUiState (already populated by the metadata controller).
// ---------------------------------------------------------------------------

/** Source chip row: "↓ <provider> ▾" + status text. */
@Composable
private fun PortraitSourceChips(state: PlayerUiState, send: (PlayerEvent) -> Unit) {
    // Compact single-line pill: server streams carry long multi-line
    // templated names, which ballooned this pill to a full info card.
    // Show the source label (falling back to the name's first line).
    val label = state.currentStreamAddonName?.takeIf { it.isNotBlank() }
        ?: state.currentStreamName?.takeIf { it.isNotBlank() }?.lineSequence()?.firstOrNull()
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (label != null) {
            Row(
                Modifier.clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { send(PlayerEvent.OnShowSourcesPanel) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "\u2193 $label",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(3.dp))
                Text("\u25BE", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            // Forget the remembered stream for this title: the next play
            // from the movie page or Continue Watching searches fresh
            // instead of replaying the same server's stream.
            Box(
                Modifier.size(28.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { send(PlayerEvent.OnForgetRememberedStream) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Forget saved stream",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

/**
 * Portrait below-player panel (reference): episode title, score/episode line,
 * synopsis, series row, source chips, episode range/filter header and the
 * episode list. Rendered under the video surface in portrait only.
 * Data: [state] (metadata controller populated); episode taps reuse the
 * existing panel/navigation events so playback switching stays host-driven.
 */
@Composable
fun PortraitPlayerPanel(
    state: PlayerUiState,
    send: (PlayerEvent) -> Unit,
    onEpisodeClick: (Video) -> Unit,
    recommendations: List<PostPlayRecommendation> = emptyList(),
    onRecommendationClick: (PostPlayRecommendation) -> Unit = {}
) {
    val accent = Color(0xFFFFC107)
    var expanded by remember { mutableStateOf(false) }
    var showCastDetails by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    var sortNewestFirst by remember { mutableStateOf(false) }
    var playerGridMode by remember { mutableStateOf(false) }
    var episodesExpanded by remember { mutableStateOf(false) }
    // Tapping the series-name row opens the full-page cast screen
    // (series only). The cast strip shows for movies and series
    // alike, below the episodes near the panel bottom.
    val panelIsSeries = state.currentSeason != null || state.episodes.isNotEmpty()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
        // Episode title (large) + score/episode line
        val epTitle = state.currentEpisode?.let { ep ->
            val t = state.currentEpisodeTitle ?: state.title
            "Episode $ep: $t"
        } ?: state.currentEpisodeTitle ?: state.title
        if (epTitle.isNotBlank()) {
            Text(epTitle, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        }
        val yearBit = state.releaseYear?.takeIf { it.isNotBlank() }
        val epBit = state.currentEpisode?.let {
            if (state.episodes.isNotEmpty()) "Episode $it of ${state.episodes.size}" else "Episode $it"
        }
        val metaLine = listOfNotNull(yearBit, epBit).joinToString("  \u00B7  ")
        if (metaLine.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(metaLine, color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp)
        }
        // Synopsis (2 lines + More)
        val overview = state.description?.takeIf { it.isNotBlank() }
        if (overview != null) {
            Spacer(Modifier.height(10.dp))
            Column {
                Text(
                    overview, color = Color.White.copy(alpha = 0.85f), fontSize = 15.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 2
                )
                Text(
                    if (expanded) "Less" else "More",
                    color = accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 2.dp)
                )
            }
        }
        // Series row: round avatar (backdrop thumb), name, size line, download+heart (panel actions)
        val seriesName = state.contentName?.takeIf { it.isNotBlank() } ?: state.title
        if (seriesName.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    val backdropUrl = state.backdrop?.takeIf { it.isNotBlank() }
                    if (backdropUrl != null) {
                        AsyncImage(
                            model = backdropUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Text(
                            seriesName.take(1).uppercase(),
                            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        seriesName, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.clickable(enabled = panelIsSeries) { showCastDetails = true }
                    )
                    val members = state.episodes.size.takeIf { it > 0 }?.let { "$it episodes" }
                    if (members != null) {
                        Text(members, color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    }
                }
                Box(
                    Modifier.size(44.dp).clickable { send(PlayerEvent.OnShowSourcesPanel) },
                    contentAlignment = Alignment.Center
                ) {
                    Text("\u2764", color = Color.White, fontSize = 20.sp)
                }
            }
        }
        // Source chips
        Spacer(Modifier.height(14.dp))
        PortraitSourceChips(state, send)
        // Episodes first: only a few shown until "Show all", so
        // Cast/More Like This stay reachable at the bottom even
        // on series with hundreds of episodes.
        // Episodes header
        if (state.episodes.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Episodes", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (state.episodes.size > 0) {
                    Text(
                        "${state.episodes.size}", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // Range dropdown (season) + filter field + sort toggle + numbers grid
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val seasonLabel = (state.episodesSelectedSeason ?: state.currentSeason)?.let { "Season $it \u25BE" } ?: "All \u25BE"
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))
                        .clickable { send(PlayerEvent.OnShowEpisodesPanel) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(seasonLabel, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                                if (filter.isEmpty()) {
                                    Text("Filter episodes\u2026", color = Color.White.copy(alpha = 0.5f), fontSize = 15.sp)
                                }
                                inner()
                            }
                        }
                    )
                }
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f))
                        .clickable { sortNewestFirst = !sortNewestFirst }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Text(
                        if (sortNewestFirst) "\u2193 Newest" else "\u2191 Oldest",
                        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium
                    )
                }
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (playerGridMode) PlayerFocusStyle.Selected else Color.White.copy(alpha = 0.08f))
                        .clickable { playerGridMode = !playerGridMode },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Apps, "Episode numbers grid", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            // Episode list (filter applied locally). Rows mirror the side-panel
            // episode list: thumbnail with S/E badge, title, air date and a
            // two-line overview. Tap plays the episode on the current server.
            val filtered = remember(state.episodes, filter, sortNewestFirst) {
                val filteredBase = if (filter.isBlank()) {
                    state.episodes
                } else {
                    state.episodes.filter { it.title.contains(filter, ignoreCase = true) }
                }
                if (sortNewestFirst) filteredBase.reversed() else filteredBase
            }
            val visibleEpisodes = if (episodesExpanded) filtered.take(200) else filtered.take(5)
            if (playerGridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(76.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleEpisodes, key = { "pgrid-" + it.id }) { ep ->
                        val isCurrent = ep.id == state.currentVideoId
                        Box(
                            Modifier.clip(RoundedCornerShape(10.dp))
                                .background(if (isCurrent) PlayerFocusStyle.Selected else Color.Transparent)
                                .clickable(enabled = !isCurrent) { onEpisodeClick(ep) }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = ep.episode?.toString() ?: "?",
                                color = if (isCurrent) accent else Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visibleEpisodes.forEach { ep ->
                    val isCurrent = ep.id == state.currentVideoId
                    val epDate = ep.released?.let { formatReleaseDate(it) }?.takeIf { it.isNotBlank() }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCurrent) PlayerFocusStyle.Selected else Color.Transparent)
                            .clickable(enabled = !isCurrent) { onEpisodeClick(ep) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            Modifier.width(130.dp).height(90.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                        ) {
                            val thumb = ep.thumbnail?.takeIf { it.isNotBlank() }
                            if (thumb != null) {
                                AsyncImage(
                                    model = thumb,
                                    contentDescription = ep.title,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            val code = if (ep.season != null && ep.episode != null) {
                                "S${ep.season} E${ep.episode}"
                            } else {
                                ep.episode?.let { "EP %03d".format(it) }
                            }
                            if (code != null) {
                                Box(
                                    Modifier.align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.75f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(code, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            if (isCurrent) {
                                Box(
                                    Modifier.align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.7f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.PlayArrow, "Now playing", tint = accent, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(ep.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            if (epDate != null) {
                                Text(epDate, color = Color.White.copy(alpha = 0.55f), fontSize = 13.sp)
                            }
                            val epOverview = ep.overview?.takeIf { it.isNotBlank() }
                            if (epOverview != null) {
                                Text(
                                    epOverview,
                                    color = Color.White.copy(alpha = 0.75f),
                                    fontSize = 13.sp,
                                    maxLines = 2
                                )
                            }
                            if (isCurrent) {
                                Text("Now playing", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            }
            if (!episodesExpanded && filtered.size > 5) {
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable { episodesExpanded = true }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Show all ${filtered.size} episodes",
                        color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        // Cast strip: below the episodes, near the bottom of
        // the panel (after the few shown episodes + Show all),
        // so big series don't bury it under a long list.
        // Movies and series both get it.
        run {
            val cast = remember(state.castMembers) { state.castMembers.take(12) }
            if (cast.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                Text("Cast", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    cast.forEach { member ->
                        Column(
                            Modifier.width(72.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                Modifier.size(72.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)),
                                contentAlignment = Alignment.Center
                            ) {
                                val photo = member.photo?.takeIf { it.isNotBlank() }
                                if (photo != null) {
                                    AsyncImage(
                                        model = photo,
                                        contentDescription = member.name,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Text(
                                        member.name.take(1).uppercase(),
                                        color = Color.White,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Text(
                                member.name,
                                color = Color.White,
                                fontSize = 12.sp,
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                            val character = member.character?.takeIf { it.isNotBlank() }
                            if (character != null) {
                                Text(
                                    character,
                                    color = Color.White.copy(alpha = 0.55f),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
        // "More Like This" suggestions: for movies these fill the
        // panel; for series they sit between the cast strip and the
        // episode list below.
        if (recommendations.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text("More Like This", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                recommendations.distinctBy { it.id }.take(12).forEach { rec ->
                    Column(
                        Modifier.width(110.dp).clickable { onRecommendationClick(rec) },
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            Modifier.width(110.dp).height(165.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                        ) {
                            val poster = rec.poster?.takeIf { it.isNotBlank() }
                            if (poster != null) {
                                AsyncImage(
                                    model = poster,
                                    contentDescription = rec.title,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                        Text(
                            rec.title,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2
                        )
                        val recMeta = listOfNotNull(
                            rec.releaseInfo?.takeIf { it.isNotBlank() },
                            rec.rating?.let { "\u2605 %.1f".format(it) }
                        ).joinToString("  \u00B7  ")
                        if (recMeta.isNotBlank()) {
                            Text(
                                recMeta,
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        if (recommendations.isNotEmpty()) {
            // Same suggestions as landscape backdrop cards, so the panel
            // keeps filling instead of ending in blank space.
            // Never repeat a title already shown in "More Like This" above:
            // the explore row starts after those first twelve distinct
            // recommendations (the controller now loads a pool of 30).
            val backdropRecs = recommendations
                .distinctBy { it.id }
                .drop(12)
                .filter { !it.backdrop.isNullOrBlank() }
            if (backdropRecs.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                Text("More to Explore", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    backdropRecs.forEach { rec ->
                        Column(
                            Modifier.width(200.dp).clickable { onRecommendationClick(rec) },
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                Modifier.width(200.dp).height(112.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                            ) {
                                AsyncImage(
                                    model = rec.backdrop,
                                    contentDescription = rec.title,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                            Text(
                                rec.title,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        if (showCastDetails) {
            PlayerCastDetailsDialog(state = state, onDismiss = { showCastDetails = false })
        }
    }
}

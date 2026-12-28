package com.nuvio.tv.ui.screens.player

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
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Close
import com.nuvio.tv.data.repository.SkipInterval
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.runtime.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.nuvio.tv.core.diagnostics.SessionRecorder
import com.nuvio.tv.core.player.normalizeOriginalAudioLanguageCode
import com.nuvio.tv.ui.screens.detail.formatReleaseDate
import com.nuvio.tv.ui.screens.stream.CinemaSource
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
import androidx.compose.ui.graphics.drawscope.Stroke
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

/**
 * Circular seek button flanking play/pause (AniLife placement): jumps by the
 * configured skip length, label shows the current value (e.g. "-30s").
 */
@Composable
private fun SeekCircleButton(
    label: String,
    compact: Boolean,
    tvBuild: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val hot = tvBuild && focused
    val scale by animateFloatAsState(if (hot) 1.15f else 1f, tween(120), label = "seekCircleScale")
    val controlsScale = com.nuvio.tv.ui.mobile.LocalPlayerControlsScale.current.coerceIn(0.7f, 2.0f)
    val iconScale = 1f + (controlsScale - 1f) * 0.45f
    Box(
        Modifier
            .size((if (compact) 48.dp else 56.dp) * controlsScale)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (hot) Color.White else Color(0xCC000000))
            .border(if (hot) 2.dp else 1.dp, if (hot) Color.Black else Color.White.copy(alpha = 0.22f), CircleShape)
            .onFocusChanged { focused = it.isFocused }
            .then(if (tvBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (hot) Color.Black else Color.White, fontSize = (if (compact) 11.sp else 13.sp) * iconScale, fontWeight = if (hot) FontWeight.Bold else FontWeight.SemiBold)
    }
}

/** Round icon button with a dark translucent fill (transport side buttons). */
@Composable
private fun RoundIconButton(
    icon: ImageVector,
    desc: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    tvBuild: Boolean = false,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val hot = tvBuild && focused && enabled
    val scale by animateFloatAsState(if (hot) 1.15f else 1f, tween(120), label = "roundIconScale")
    val controlsScale = com.nuvio.tv.ui.mobile.LocalPlayerControlsScale.current.coerceIn(0.7f, 2.0f)
    val iconScale = 1f + (controlsScale - 1f) * 0.45f
    val tint = when {
        hot -> Color.Black
        enabled -> Color.White
        else -> Color.White.copy(alpha = 0.35f)
    }
    Box(
        modifier
            .size(56.dp * controlsScale)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (hot) Color.White else Color(0xCC000000))
            .onFocusChanged { focused = it.isFocused }
            .then(if (tvBuild) Modifier.tvKeyClick(enabled = enabled, onClick = onClick) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(28.dp * iconScale))
    }
}

/** Large outlined play/pause (the reference center button): white ring, dark fill. */
@Composable
private fun BigPlayPause(playing: Boolean, buttonSize: androidx.compose.ui.unit.Dp = 84.dp, modifier: Modifier = Modifier, tvBuild: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val hot = tvBuild && focused
    val scale by animateFloatAsState(if (hot) 1.12f else 1f, tween(120), label = "bigPlayScale")
    val glyph = if (hot) Color.Black else Color.White
    Box(
        modifier.size(buttonSize)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(if (hot) Color.White else Color(0x99000000))
            .border(if (hot) 3.dp else 2.dp, if (hot) Color.Black else Color.White, CircleShape)
            .onFocusChanged { focused = it.isFocused }
            .then(if (tvBuild) Modifier.tvKeyClick(onClick = onClick) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (playing) {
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
                .background(Color(0xFF17171B))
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
                            Modifier.size(52.dp).clip(CircleShape).background(Color(0xFF2A2A2E)),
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
    val scale by animateFloatAsState(if (hot) 1.15f else 1f, tween(120), label = "barIconScale")
    val controlsScale = com.nuvio.tv.ui.mobile.LocalPlayerControlsScale.current.coerceIn(0.7f, 2.0f)
    val iconScale = 1f + (controlsScale - 1f) * 0.45f
    Box(
        modifier
            .size(48.dp * controlsScale)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(if (tvBuild) Modifier.clip(RoundedCornerShape(50)) else Modifier)
            .background(if (hot) Color.White else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .then(if (tvBuild) Modifier.tvKeyClick(enabled = enabled, onClick = onClick) else Modifier)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, desc,
            tint = when {
                hot -> Color.Black
                enabled -> Color.White
                else -> Color.White.copy(alpha = 0.38f)
            },
            modifier = Modifier.size(24.dp * iconScale)
        )
    }
}

/** Time pill under the seekbar (elapsed left, remaining right). */
@Composable
private fun ClipBarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 14.sp,
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

@Composable
private fun TimePill(text: String, emphasis: Float = 1f) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xB3000000))
            .padding(horizontal = 12.dp, vertical = 5.dp)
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
            drawCircle(Color.White, radius = thumbR + 1.5.dp.toPx(), center = Offset(tx, cy))
            drawCircle(accent, radius = thumbR, center = Offset(tx, cy))
        }
    }
}

@Composable
fun TouchPlayerControls(viewModel: PlayerViewModel, onExit: () -> Unit, windowed: Boolean = false, isFullscreen: Boolean = false, onToggleFullscreen: () -> Unit = {}, offlineStallVisible: Boolean = false, modifier: Modifier = Modifier.fillMaxSize()) {
    val state by viewModel.uiState.collectAsState()
    val timeline by viewModel.playbackTimeline.collectAsState()
    val view = LocalView.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    var visible by remember { mutableStateOf(false) }
    var pipDialogResult by remember { mutableStateOf<PipEntryResult?>(null) }
    // TV builds drive this touch chrome with D-pad/mouse instead of taps.
    val tvBuild = isTvFlavorBuild
    val rootFocusRequester = remember { FocusRequester() }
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
    // ClipBox-style chrome (touch fullscreen only): server pill + icon
    // row up top, labelled Subtitles/Audio/Quality/Brightness buttons
    // above the seekbar. TV and the compact portrait player keep the
    // classic layout.
    val clipLayout = !tvBuild && !compact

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
    // Locked: a tap briefly flashes the lock badge (with a shake), then fades.
    var lockFlashTick by remember { mutableIntStateOf(0) }
    var lockFlashShow by remember { mutableStateOf(false) }
    // Hold-to-unlock: a white arc sweeps around the lock circle while
    // held; completing the full circle unlocks. Releasing early
    // animates the arc back to zero.
    val unlockProgress = remember { Animatable(0f) }
    val lockShakeX = remember { Animatable(0f) }
    val haptics = LocalHapticFeedback.current
    var tvLockFocused by remember { mutableStateOf(false) }
    var tvUnlockJob: kotlinx.coroutines.Job? by remember { mutableStateOf(null) }
    val unlockScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(lockFlashTick) {
        if (lockFlashTick > 0) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            lockShakeX.animateTo(-7f, tween(60))
            lockShakeX.animateTo(6f, tween(70))
            lockShakeX.animateTo(-4f, tween(70))
            lockShakeX.animateTo(3f, tween(70))
            lockShakeX.animateTo(0f, tween(60))
            delay(900)
            lockFlashShow = false
        }
    }
    // ClipBox-style popup cards (touch builds): audio / quality /
    // brightness / subtitles, one at a time, inside the player box.
    var clipPopup by remember { mutableStateOf(ClipPopup.None) }
    LaunchedEffect(clipPopup != ClipPopup.None) {
        if (clipPopup != ClipPopup.None) visible = true
    }

    val panelOpen = state.showSubtitleOverlay || state.showAudioOverlay || state.showSourcesPanel ||
        state.showEpisodesPanel || state.showSubtitleStylePanel || state.showMoreDialog ||
        state.showSpeedDialog || state.showChaptersPanel || state.showPartyPanel ||
        state.showSubtitleTimingDialog
    // The system back gesture closes the player (or a settings panel first);
    // in true fullscreen it exits fullscreen first, like the reference.
    androidx.activity.compose.BackHandler(enabled = !panelOpen) {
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
                    .background(NuvioTheme.colors.BackgroundElevated)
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
                        color = NuvioTheme.colors.Primary,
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
        if (visible && state.isPlaying && drag == null && !rootChildFocused &&
            clipPopup == ClipPopup.None
        ) {
            delay(4000)
            visible = false
        }
    }
    // TV builds: anchor focus on the root so remote keys always land here,
    // and move focus to play whenever the controls are shown by remote or
    // a settings panel closes.
    LaunchedEffect(Unit) {
        if (tvBuild) runCatching { rootFocusRequester.requestFocus() }
    }
    LaunchedEffect(visible) {
        if (tvBuild && visible && showControlsForRemote) {
            showControlsForRemote = false
            playFocusRequester.requestFocusAfterFrames()
        }
    }
    LaunchedEffect(panelOpen) {
        if (tvBuild && !panelOpen && visible && !rootChildFocused) {
            playFocusRequester.requestFocusAfterFrames()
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
    // TV locked player: park remote focus on the centre lock circle so an
    // OK-hold can run the same 3-2-1 unlock countdown as the touch hold.
    LaunchedEffect(locked) {
        if (tvBuild && locked) runCatching { tvLockFocusRequester.requestFocusAfterFrames() }
        if (!locked && unlockProgress.value > 0f) unlockProgress.snapTo(0f)
    }
    val skipMs = state.skipButtonSeconds.coerceIn(5, 300) * 1000L
    val duration = timeline.duration
    val position = if (drag != null && duration > 0) {
        (drag!!.coerceIn(0f, 1f) * duration).toLong()
    } else {
        timeline.currentPosition
    }
    val shownFraction = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val accent = Color(0xFFE8112D) // ClipBox-style red seekbar accent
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

    // ---- ClipBox popup support (touch fullscreen only) ----
    val mediaInfo = remember(state.currentStreamUrl, state.audioTracks.size, state.isPlaying) {
        runCatching { viewModel.controller.playerMediaInfo() }.getOrNull()
    }
    val mediaInfoLine1 = mediaInfo?.let { info ->
        val res = if (info.videoWidth != null && info.videoHeight != null) {
            "${info.videoWidth}×${info.videoHeight}"
        } else {
            null
        }
        val hdr = info.hdr.firstOrNull() ?: "SDR"
        listOfNotNull(info.videoCodec, res, hdr).joinToString(" · ").takeIf { it.isNotBlank() }
    }
    val mediaInfoLine2 = mediaInfo?.let { info ->
        val channels = info.audioChannels?.let { ch ->
            when (ch) {
                1 -> "1.0"
                2 -> "2.0"
                6 -> "5.1"
                8 -> "7.1"
                else -> "$ch ch"
            }
        }
        listOfNotNull(info.audioCodec, channels).joinToString(" · ").takeIf { it.isNotBlank() }
    }
    val currentHeightLabel = mediaInfo?.videoHeight?.takeIf { it > 0 }
        ?.let { CinemaSource.heightLabel(it) }
    val qualityButtonLabel = if (currentHeightLabel != null) {
        stringResource(R.string.player_quality_auto) + " · " + currentHeightLabel
    } else {
        stringResource(R.string.player_quality_auto)
    }
    fun currentWindowBrightness(): Float {
        val b = activity?.window?.attributes?.screenBrightness ?: -1f
        return if (b < 0f) 0.5f else b.coerceIn(0.05f, 1f)
    }
    fun setWindowBrightness(value: Float) {
        val window = activity?.window ?: return
        val lp = window.attributes
        lp.screenBrightness = value
        window.attributes = lp
    }
    fun switchToQuality(height: Int?) {
        clipPopup = ClipPopup.None
        if (height == null) return
        val pool = state.sourceAllStreams
        fun isCurrentStream(stream: com.nuvio.tv.domain.model.Stream): Boolean =
            stream.addonName == state.currentStreamAddonName &&
                (stream.name ?: stream.addonName) == state.currentStreamName &&
                stream.getEffectiveInfoHash().equals(state.currentStreamInfoHash, ignoreCase = true)
        val sameAddon = pool.filter { it.addonName == state.currentStreamAddonName }
        val candidate = (sameAddon + pool).firstOrNull {
            it.qualityValue == height && !isCurrentStream(it)
        }
        if (candidate != null) {
            SessionRecorder.log(
                "play",
                "quality_switch height=$height to=${SessionRecorder.describe(candidate)}"
            )
            send(PlayerEvent.OnSourceStreamSelected(candidate))
        } else {
            val label = CinemaSource.heightLabel(height) ?: height.toString()
            Toast.makeText(
                context,
                context.getString(R.string.player_no_quality_server, label),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Box(
        modifier
            .then(
                if (tvBuild) Modifier
                    .focusGroup()
                    .focusRequester(rootFocusRequester)
                    .focusable()
                    .onFocusChanged { focusState ->
                        rootHasFocus = focusState.hasFocus
                        rootSelfFocused = focusState.isFocused
                        rootChildFocused = focusState.hasFocus && !focusState.isFocused
                        if (focusState.hasFocus) touches++
                    }
                    .onPreviewKeyEvent { event ->
                        // Any remote press while the chrome is up resets the
                        // auto-hide timer (arrow navigation alone must not
                        // let the controls vanish mid-browse).
                        if (event.type == KeyEventType.KeyDown && visible) touches++
                        when {
                            event.type != KeyEventType.KeyDown -> false
                            event.key == Key.Back -> false
                            state.showSubtitleDelayOverlay -> false
                            !visible -> {
                                if (locked) {
                                    // Locked on TV: stay locked and park focus
                                    // on the centre lock circle (hold OK to
                                    // run the unlock countdown).
                                    runCatching { tvLockFocusRequester.requestFocus() }
                                } else {
                                    visible = true
                                    showControlsForRemote = true
                                }
                                touches++
                                true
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
        // Next-episode tab (skip-pill spot): from 90% of the episode, first
        // 5 seconds on its own, then only while the controls are shown.
        // Placed before the controls-visibility early return so its timer
        // runs even while the chrome is hidden.
        val nextEpisodeTabReached = !windowed &&
            state.nextEpisode?.hasAired == true &&
            state.postPlayMode == null &&
            !state.playbackEnded &&
            !locked &&
            duration > 0L &&
            position * 10L >= duration * 9L
        NextEpisodeTouchTab(
            visible = nextEpisodeTabReached,
            controlsVisible = visible,
            episodeKey = state.nextEpisode?.videoId ?: state.currentVideoId,
            onClick = { send(PlayerEvent.OnPlayNextEpisode) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .displayCutoutPadding()
                .padding(end = 20.dp, bottom = if (visible) 192.dp else 24.dp)
        )
        if (!visible) {
            if (locked && (lockFlashShow || unlockProgress.value > 0f || tvBuild)) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .graphicsLayer { translationX = lockShakeX.value },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                        if (unlockProgress.value > 0f) {
                            Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                                drawArc(
                                    color = Color.White,
                                    startAngle = -90f,
                                    sweepAngle = 360f * unlockProgress.value,
                                    useCenter = false,
                                    style = Stroke(width = 3.dp.toPx())
                                )
                            }
                        }
                        Box(
                            Modifier.align(Alignment.Center).size(84.dp).clip(CircleShape)
                        .background(Color(0x99000000))
                        .border(if (tvBuild && tvLockFocused) 3.dp else 1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                        .then(
                            if (tvBuild) Modifier
                                .focusRequester(tvLockFocusRequester)
                                .focusable()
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
                                                unlockProgress.animateTo(1f, tween(950))
                                                if (unlockProgress.value >= 1f) {
                                                    tvUnlockJob = null
                                                    viewModel.onEvent(PlayerEvent.OnSetControlsLocked(false))
                                                }
                                            }
                                        }
                                        true
                                    } else {
                                        tvUnlockJob?.cancel()
                                        tvUnlockJob = null
                                        if (unlockProgress.value > 0f) {
                                            unlockScope.launch {
                                                unlockProgress.animateTo(0f, tween(160))
                                            }
                                        }
                                        true
                                    }
                                }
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
                                        unlockProgress.animateTo(1f, tween(950))
                                        if (unlockProgress.value >= 1f) {
                                            viewModel.onEvent(PlayerEvent.OnSetControlsLocked(false))
                                        }
                                    }
                                    var released = false
                                    while (!released && unlockJob.isActive) {
                                        val upEvent = awaitPointerEvent()
                                        val change = upEvent.changes.firstOrNull() ?: break
                                        if (!change.pressed && change.previousPressed) released = true
                                    }
                                    if (unlockJob.isActive) {
                                        unlockJob.cancel()
                                        unlockScope.launch {
                                            unlockProgress.animateTo(0f, tween(160))
                                        }
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Lock, "Locked", tint = Color.White, modifier = Modifier.size(36.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xB3000000))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.player_locked_hint),
                            color = Color.White,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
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
                    .background(if (tvBuild && backBtnFocused) Color.White else Color.Transparent)
                    .then(if (tvBuild && backBtnFocused) Modifier.border(2.dp, Color.Black, CircleShape) else Modifier)
                    .onFocusChanged { backBtnFocused = it.isFocused }
                    .then(if (tvBuild) Modifier.tvKeyClick { back?.onBackPressed() } else Modifier)
                    .clickable { back?.onBackPressed() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.ArrowBack, "Back", tint = if (tvBuild && backBtnFocused) Color.Black else Color.White, modifier = Modifier.size(26.dp))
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
        // ---- Top-right: ClipBox row (server pill + lock / fit / PiP /
        // fullscreen / episodes icons) on touch fullscreen; the classic
        // clock column stays on TV and in the compact player ----
        if (clipLayout) {
            val serverIndex = remember(
                state.sourceAllStreams,
                state.currentStreamInfoHash,
                state.currentStreamFileIdx,
                state.currentStreamAddonName,
                state.currentStreamUrl,
                state.currentStreamName,
                state.currentStreamDescription
            ) {
                findCurrentStreamIndex(
                    streams = state.sourceAllStreams,
                    currentStreamInfoHash = state.currentStreamInfoHash,
                    currentStreamFileIdx = state.currentStreamFileIdx,
                    currentStreamAddonName = state.currentStreamAddonName,
                    currentStreamUrl = state.currentStreamUrl,
                    currentStreamName = state.currentStreamName,
                    currentStreamDescription = state.currentStreamDescription,
                    currentFilename = viewModel.playerStreamFilename()
                )
            }
            Row(
                Modifier.align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .clickable { send(PlayerEvent.OnShowSourcesPanel) }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = if (serverIndex >= 0) {
                            stringResource(R.string.server_n, serverIndex + 1)
                        } else {
                            stringResource(R.string.sources_title)
                        },
                        color = Color.White,
                        fontSize = 14.sp,
                        maxLines = 1
                    )
                }
                if (state.currentSeason != null && !windowed) {
                    BarIcon(Icons.AutoMirrored.Filled.List, "Episodes", tvBuild = false) {
                        send(PlayerEvent.OnShowEpisodesPanel)
                    }
                }
                BarIcon(
                    if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    if (locked) "Unlock controls" else "Lock controls",
                    tvBuild = false
                ) {
                    viewModel.onEvent(PlayerEvent.OnSetControlsLocked(!locked))
                }
                BarIcon(Icons.Filled.AspectRatio, "Fit screen", tvBuild = false) {
                    send(PlayerEvent.OnToggleAspectRatio)
                }
                if (isPipFlavorBuild && TouchUiBridge.pipEnabled.value) {
                    BarIcon(PipGlyph, "Picture-in-picture", tvBuild = false) {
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
                    tvBuild = false
                ) { onToggleFullscreen() }
            }
        } else {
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
                Modifier.clip(RoundedCornerShape(50))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    "${wallClockNow()} — ${wallClockEndsIn(remainingMs, state.playbackSpeed)}",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium
                )
            }
            // Episodes overlay button: hidden while windowed (the panel
            // below already lists episodes); shown in fullscreen touch/TV.
            if (state.currentSeason != null && !windowed) {
                Box(
                    Modifier.size(48.dp)
                        .clip(CircleShape)
                        .background(if (tvBuild && episodesBtnFocused) Color.White else Color.Transparent)
                        .then(if (tvBuild && episodesBtnFocused) Modifier.border(2.dp, Color.Black, CircleShape) else Modifier)
                        .onFocusChanged { episodesBtnFocused = it.isFocused }
                        .then(if (tvBuild) Modifier.tvKeyClick { send(PlayerEvent.OnShowEpisodesPanel) } else Modifier)
                        .clickable { send(PlayerEvent.OnShowEpisodesPanel) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.List, "Episodes", tint = if (tvBuild && episodesBtnFocused) Color.Black else Color.White, modifier = Modifier.size(26.dp))
                }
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
            RoundIconButton(Icons.Filled.SkipPrevious, "Previous episode", enabled = hasPrevious, tvBuild = tvBuild) {
                send(PlayerEvent.OnPreviousEpisode)
            }
            if (state.skipButtonEnabled) {
                SeekCircleButton("-10s", compact, tvBuild = tvBuild) {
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
            BigPlayPause(displayedPlaying, buttonSize = (if (compact) 64.dp else 84.dp) * state.playerControlsScale.coerceIn(0.7f, 2.0f), modifier = Modifier.then(if (tvBuild) Modifier.focusRequester(playFocusRequester) else Modifier), tvBuild = tvBuild) { send(PlayerEvent.OnPlayPause) }
            if (state.skipButtonEnabled) {
                SeekCircleButton("+10s", compact, tvBuild = tvBuild) {
                    send(PlayerEvent.OnSeekBy(10_000L))
                }
            }
            RoundIconButton(Icons.Filled.SkipNext, "Next episode", enabled = hasNext, tvBuild = tvBuild) {
                send(PlayerEvent.OnNextEpisode)
            }
        }

        // Seekbar row shared by the ClipBox layout (labelled buttons
        // above the bar) and the classic layout (bar on top).
        val seekBarRow: @Composable () -> Unit = {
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
                        modifier = Modifier.then(
                            if (tvBuild) Modifier
                                .focusable()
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
                            else Modifier
                        )
                    )
                }
                if (state.skipButtonEnabled) {
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .border(if (tvBuild && skipPillFocused) 2.dp else 1.dp, if (tvBuild && skipPillFocused) Color.Black else Color.White.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                            .background(if (tvBuild && skipPillFocused) Color.White else Color.Black.copy(alpha = 0.35f))
                            .onFocusChanged { skipPillFocused = it.isFocused }
                            .then(if (tvBuild) Modifier.tvKeyClick { send(PlayerEvent.OnSeekBy(skipMs)) } else Modifier)
                            .clickable { send(PlayerEvent.OnSeekBy(skipMs)) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "+${state.skipButtonSeconds.coerceIn(5, 300)}s",
                            color = if (tvBuild && skipPillFocused) Color.Black else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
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
                        Modifier.clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.92f))
                            .then(if (tvBuild && skipIntroFocused) Modifier.border(3.dp, Color.Black, RoundedCornerShape(10.dp)) else Modifier)
                            .onFocusChanged { skipIntroFocused = it.isFocused }
                            .then(if (tvBuild) Modifier.tvKeyClick { send(PlayerEvent.OnSkipIntro) } else Modifier)
                            .clickable { send(PlayerEvent.OnSkipIntro) }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Filled.SkipNext, null, tint = Color.Black, modifier = Modifier.size(18.dp))
                            Text(
                                touchSkipLabel(activeSegment.type, state.activeSkipTargetsPostCredits),
                                color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (tvBuild && skipDismissFocused) Color.White else Color.White.copy(alpha = 0.18f))
                            .onFocusChanged { skipDismissFocused = it.isFocused }
                            .then(if (tvBuild) Modifier.tvKeyClick { send(PlayerEvent.OnDismissSkipIntro) } else Modifier)
                            .clickable { send(PlayerEvent.OnDismissSkipIntro) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Close, "Dismiss", tint = if (tvBuild && skipDismissFocused) Color.Black else Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            if (clipLayout) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ClipBarButton(Icons.Filled.Subtitles, stringResource(R.string.player_btn_subtitles)) {
                        clipPopup = ClipPopup.Subtitles
                    }
                    ClipBarButton(Icons.Filled.Audiotrack, stringResource(R.string.player_btn_audio)) {
                        clipPopup = ClipPopup.Audio
                    }
                    ClipBarButton(Icons.Filled.Tv, qualityButtonLabel) {
                        clipPopup = ClipPopup.Quality
                    }
                    ClipBarButton(Icons.Filled.BrightnessHigh, stringResource(R.string.player_btn_brightness)) {
                        clipPopup = ClipPopup.Brightness
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { send(PlayerEvent.OnShowSpeedDialog) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            formatSpeedLabel(state.playbackSpeed),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(clock(position), color = Color.White, fontSize = 13.sp)
                    Text(clock(duration), color = Color.White, fontSize = 13.sp)
                }
                Spacer(Modifier.height(6.dp))
                seekBarRow()
            } else {
                seekBarRow()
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
            Row(
                Modifier.fillMaxWidth(),
                // TV mirrors the phone layout on the left: lock + settings
                // cluster together instead of splitting to the far right.
                horizontalArrangement = if (tvBuild) Arrangement.Start else Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Lock toggle (phone/tablet and TV alike). On TV the remote
                // hold-to-unlock runs on the centre lock circle.
                    BarIcon(
                        if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                        if (locked) "Unlock controls" else "Lock controls",
                        tvBuild = tvBuild
                    ) {
                        // Lock toggle: local state drives tap blocking; persisted flag mirrors it.
                        viewModel.onEvent(PlayerEvent.OnSetControlsLocked(!locked))
                    }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BarIcon(Icons.Filled.Subtitles, "Subtitles", tvBuild = tvBuild) { send(PlayerEvent.OnShowSubtitleOverlay) }
                    // Playback speed chip: shows the current rate, opens the
                    // speed picker (0.25x-2x) shared with the audio settings.
                    Box(
                        Modifier.size(48.dp)
                            .clip(CircleShape)
                            .background(if (tvBuild && speedChipFocused) Color.White else Color.Transparent)
                            .then(if (tvBuild && speedChipFocused) Modifier.border(2.dp, Color.Black, CircleShape) else Modifier)
                            .onFocusChanged { speedChipFocused = it.isFocused }
                            .then(if (tvBuild) Modifier.tvKeyClick { send(PlayerEvent.OnShowSpeedDialog) } else Modifier)
                            .clickable { send(PlayerEvent.OnShowSpeedDialog) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            formatSpeedLabel(state.playbackSpeed),
                            color = if (tvBuild && speedChipFocused) Color.Black else Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    // Audio-track symbol (not volume, not a gear): this
                    // button only opens the audio settings panel.
                    BarIcon(Icons.Filled.Audiotrack, "Audio", tvBuild = tvBuild) { send(PlayerEvent.OnShowAudioOverlay) }
                    // Sources/servers button: opens the same source panel
                    // as the portrait pill, so the source can be changed
                    // from fullscreen too. Hidden in the windowed portrait
                    // player, where the source chips sit below the video.
                    if (!windowed) {
                        BarIcon(Icons.Filled.Dns, "Sources", tvBuild = tvBuild) { send(PlayerEvent.OnShowSourcesPanel) }
                    }
                    // Fit button: cycles the video resize mode (Fit / Fit
                    // Height / Cinema Zoom...), kept separate from fullscreen.
                    BarIcon(Icons.Filled.AspectRatio, "Fit screen", tvBuild = tvBuild) { send(PlayerEvent.OnToggleAspectRatio) }
                    // Fullscreen button (far right, like the reference):
                    // expands the windowed box to fill the whole screen.
                    if (!tvBuild) {
                        // PiP button (mobiletest flavor, master switch on):
                        // floats the playing video in a resizable PiP window.
                        if (isPipFlavorBuild && TouchUiBridge.pipEnabled.value) {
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
            }
        }

        if (!tvBuild && clipPopup != ClipPopup.None) {
            ClipPopupScrim(onDismiss = { clipPopup = ClipPopup.None }) {
                when (clipPopup) {
                    ClipPopup.Audio -> ClipAudioPopup(
                        state = state,
                        originalCode = normalizeOriginalAudioLanguageCode(
                            viewModel.controller.contentLanguage
                        ),
                        onSelectTrack = { index ->
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnSelectAudioTrack(index))
                        },
                        onSelectDesired = { label ->
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnSelectDesiredAudioLanguage(label))
                        },
                        onAdvanced = {
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnShowAudioOverlay)
                        }
                    )
                    ClipPopup.Quality -> ClipQualityPopup(
                        state = state,
                        mediaInfoLine1 = mediaInfoLine1,
                        mediaInfoLine2 = mediaInfoLine2,
                        currentQualityLabel = currentHeightLabel,
                        onPickQuality = { height -> switchToQuality(height) }
                    )
                    ClipPopup.Brightness -> ClipBrightnessPopup(
                        initialBrightness = currentWindowBrightness(),
                        onBrightnessChange = { setWindowBrightness(it) },
                        onSystemBrightness = { setWindowBrightness(-1f) },
                        onClose = { clipPopup = ClipPopup.None }
                    )
                    ClipPopup.Subtitles -> ClipSubtitlesPopup(
                        state = state,
                        onToggleSubtitles = { turnOn ->
                            clipPopup = ClipPopup.None
                            if (turnOn) {
                                viewModel.controller.selectInternalSubtitleByUser(0)
                            } else {
                                viewModel.controller.disableSubtitlesByUser()
                            }
                        },
                        onOpenOverlay = {
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnShowSubtitleOverlay)
                        },
                        onOpenAutoSync = {
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnOpenSubtitleSyncPanel)
                        },
                        onOpenAppearance = {
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnOpenSubtitleStylePanel)
                        },
                        onOpenTiming = {
                            clipPopup = ClipPopup.None
                            send(PlayerEvent.OnShowSubtitleDelayOverlay)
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
                    .background(Color(0xFF2A2A2E))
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
                    .background(Color(0xFF2A2A2E))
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
    // Cast strip is for movies (series panels are filled by Episodes);
    // tapping the series-name row opens the cast screen, series only.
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
                    Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF3A3A3E)),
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
        // Cast strip (movies only): directly under the source chips,
        // above suggestions, so it fills the panel bottom space.
        if (!panelIsSeries) {
            // Cast row fills the movie panel below the suggestions.
            val cast = state.castMembers.take(12)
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
                                Modifier.size(72.dp).clip(CircleShape).background(Color(0xFF2A2A2E)),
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
        // Movie suggestions ("More Like This"): fills the panel for movies,
        // which have no episode list below.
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
                                .background(Color(0xFF2A2A2E))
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
                                    .background(Color(0xFF2A2A2E))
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
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2A2E))
                        .clickable { send(PlayerEvent.OnShowEpisodesPanel) }
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(seasonLabel, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2A2E))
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
                    Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2A2E))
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
                        .background(if (playerGridMode) Color(0xFF3A3320) else Color(0xFF2A2A2E))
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
            val filteredBase = if (filter.isBlank()) state.episodes else state.episodes.filter {
                it.title.contains(filter, ignoreCase = true)
            }
            val filtered = if (sortNewestFirst) filteredBase.reversed() else filteredBase
            if (playerGridMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(76.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { "pgrid-" + it.id }) { ep ->
                        val isCurrent = ep.id == state.currentVideoId
                        Box(
                            Modifier.clip(RoundedCornerShape(10.dp))
                                .background(if (isCurrent) Color(0xFF3A3320) else Color(0xFF1C1C1F))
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
                filtered.take(100).forEach { ep ->
                    val isCurrent = ep.id == state.currentVideoId
                    val epDate = ep.released?.let { formatReleaseDate(it) }?.takeIf { it.isNotBlank() }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCurrent) Color(0xFF3A3320) else Color(0xFF1C1C1F))
                            .clickable(enabled = !isCurrent) { onEpisodeClick(ep) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            Modifier.width(130.dp).height(90.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF2A2A2E))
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
        }
        if (showCastDetails) {
            PlayerCastDetailsDialog(state = state, onDismiss = { showCastDetails = false })
        }
    }
}

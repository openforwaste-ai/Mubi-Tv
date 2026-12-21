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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun clock(ms: Long): String {
    val s = ms.coerceAtLeast(0L) / 1000
    return "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
}

@Composable
private fun Key(label: String, size: Int = 15, onClick: () -> Unit) {
    Text(label, color = Color.White, fontSize = size.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x66000000))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp))
}

@Composable
private fun PlayPause(playing: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(76.dp).clip(CircleShape).background(Color(0x77000000)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(34.dp)) {
            if (playing) {
                drawRect(Color.White, Offset(size.width * 0.12f, 0f), Size(size.width * 0.28f, size.height))
                drawRect(Color.White, Offset(size.width * 0.60f, 0f), Size(size.width * 0.28f, size.height))
            } else {
                val p = Path().apply {
                    moveTo(size.width * 0.18f, 0f); lineTo(size.width, size.height / 2f)
                    lineTo(size.width * 0.18f, size.height); close()
                }
                drawPath(p, Color.White)
            }
        }
    }
}

@Composable
fun TouchPlayerControls(viewModel: PlayerViewModel, onExit: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    val timeline by viewModel.playbackTimeline.collectAsState()
    val view = LocalView.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    var visible by remember { mutableStateOf(false) }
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

    // Video only: hide the status and navigation bars while the player is open.
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val savedBrightness = window?.attributes?.screenBrightness
        if (window != null && Build.VERSION.SDK_INT >= 28) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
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

    val panelOpen = state.showSubtitleOverlay || state.showAudioOverlay || state.showSourcesPanel ||
        state.showEpisodesPanel || state.showSubtitleStylePanel || state.showMoreDialog ||
        state.showSpeedDialog || state.showChaptersPanel || state.showPartyPanel ||
        state.showSubtitleTimingDialog
    // The system back gesture closes the player (or a settings panel first).
    androidx.activity.compose.BackHandler(enabled = !panelOpen) { onExit() }
    if (panelOpen) {
        // Tap outside the settings panel to go back to the video.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { back?.onBackPressed() } })
        return
    }
    if (state.showLoadingOverlay || state.error != null) return

    LaunchedEffect(visible, state.isPlaying, touches, drag != null) {
        if (visible && state.isPlaying && drag == null) {
            delay(4000)
            visible = false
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

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { visible = !visible },
                    onDoubleTap = {
                        // Like VLC: left third = back 10s, middle = play/pause, right third = forward 10s.
                        val third = size.width / 3f
                        when {
                            it.x < third -> send(PlayerEvent.OnSeekBy(-10_000L))
                            it.x > third * 2 -> send(PlayerEvent.OnSeekBy(10_000L))
                            else -> send(PlayerEvent.OnPlayPause)
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                // Swipe up/down: left half = brightness, right half = volume.
                detectVerticalDragGestures { change, dy ->
                    change.consume()
                    val d = -dy / size.height * 1.5f
                    if (change.position.x < size.width / 2f) brightness(d) else volume(d)
                }
            }
    ) {
        if (hudShow) {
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
        if (!visible) return@Box
        Row(Modifier.align(Alignment.TopStart).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Key("Back") { back?.onBackPressed() }
            Spacer(Modifier.width(12.dp))
            Text(state.title, color = Color.White, fontSize = 16.sp, maxLines = 1)
        }
        Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(36.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Key("-10", 18) { send(PlayerEvent.OnSeekBy(-10_000L)) }
            PlayPause(state.isPlaying) { send(PlayerEvent.OnPlayPause) }
            Key("+10", 18) { send(PlayerEvent.OnSeekBy(10_000L)) }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp)) {
            val duration = timeline.duration
            val shown = drag ?: if (duration > 0) timeline.currentPosition.toFloat() / duration else 0f
            Text(clock((shown * duration).toLong()) + " / " + clock(duration), color = Color.White, fontSize = 13.sp)
            Box(
                Modifier.fillMaxWidth().height(32.dp)
                    .pointerInput(duration) {
                        detectTapGestures { send(PlayerEvent.OnSeekTo((it.x / size.width * duration).toLong())) }
                    }
                    .pointerInput(duration) {
                        detectHorizontalDragGestures(
                            onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                            onDragEnd = {
                                drag?.let { send(PlayerEvent.OnSeekTo((it * duration).toLong())) }
                                drag = null
                            },
                            onDragCancel = { drag = null }
                        ) { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f) }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Box(Modifier.fillMaxWidth().height(5.dp).background(Color(0x66FFFFFF)))
                Box(Modifier.fillMaxWidth(shown.coerceIn(0f, 1f)).height(5.dp).background(Color.White))
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key("Subtitles") { send(PlayerEvent.OnShowSubtitleOverlay) }
                Key("Audio") { send(PlayerEvent.OnShowAudioOverlay) }
                Key("Sources") { send(PlayerEvent.OnShowSourcesPanel) }
                if (state.currentSeason != null) Key("Episodes") { send(PlayerEvent.OnShowEpisodesPanel) }
                Key("Resize") { send(PlayerEvent.OnToggleAspectRatio) }
            }
        }
    }
}

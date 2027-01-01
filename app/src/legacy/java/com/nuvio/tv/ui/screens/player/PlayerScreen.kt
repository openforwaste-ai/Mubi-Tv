@file:OptIn(
    ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class
)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.theme.CinemaGlyphs

import com.nuvio.tv.ui.theme.CinemaTokens
import com.nuvio.tv.ui.theme.LocalCinemaStyle
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.SolidColor
import com.nuvio.tv.ui.components.cinemaPopIn
import com.nuvio.tv.ui.components.cinemaFill
import com.nuvio.tv.ui.components.overVideoPanel
import com.nuvio.tv.ui.util.towardEnd
import com.nuvio.tv.ui.util.isRtlLayout
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.boundsInWindow
import android.graphics.RectF
import com.nuvio.tv.ui.screens.detail.formatPlaybackTime
import com.nuvio.tv.ui.theme.NuvioMotion
import kotlinx.coroutines.delay

import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.accentBrush

import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nuvio.tv.ui.components.NuvioDialogWindow
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Tracks
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.party.PartyAction
import com.nuvio.tv.core.party.PartyMedia
import com.nuvio.tv.core.party.PartyNotice
import com.nuvio.tv.core.party.PartySync
import com.nuvio.tv.core.network.isNetworkOnline
import com.nuvio.tv.core.network.observeNetworkOnline
import com.nuvio.tv.ui.screens.party.ConfirmDialog
import com.nuvio.tv.ui.screens.party.PartyPanel
import com.nuvio.tv.ui.screens.party.PartyStatusPill
import com.nuvio.tv.core.player.PlayerWindowBackdrop
import com.nuvio.tv.ui.util.keepLtr
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import com.nuvio.tv.data.local.InternalPlayerEngine
import com.nuvio.tv.data.local.LibassRenderMode
import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.domain.model.StreamBadge
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.components.LoadingIndicator
import android.text.format.DateFormat
import com.nuvio.tv.ui.util.rememberRawSvgPainter
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.libass.media.widget.AssSubtitleSurfaceView
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private const val PLAYER_CONTROLS_FADE_DURATION_MS = 250

private fun PlayerUiState.returnFocusSeasonEpisode(completed: Boolean): Pair<Int?, Int?> {
    val next = nextEpisode?.takeIf {
        it.hasAired && !(it.released.isNullOrBlank() && it.available == false)
    }
    return if (completed && next != null) {
        next.season to next.episode
    } else {
        currentSeason to currentEpisode
    }
}

internal fun playerBackTreatsSkipAsAutoPlay(
    streamAutoPlayMode: StreamAutoPlayMode,
    preferBingeGroupForNextEpisode: Boolean
): Boolean = streamAutoPlayMode != StreamAutoPlayMode.MANUAL || preferBingeGroupForNextEpisode

internal fun playerBackOpensCurrentEpisodeStreams(
    episodeChangedInPlace: Boolean,
    autoPlayEnabled: Boolean
): Boolean = episodeChangedInPlace && !autoPlayEnabled

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel = hiltViewModel(),
    onBackPress: (currentVideoId: String?, currentSeason: Int?, currentEpisode: Int?, autoPlayEnabled: Boolean, playbackCompleted: Boolean) -> Unit,
    onPlaybackErrorBack: () -> Unit = { onBackPress(null, null, null, false, false) },
    onPlaybackEnded: ((nextVideoId: String?, nextSeason: Int?, nextEpisode: Int?, exitReason: PlayerExitReason?) -> Unit)? = null,
    onPlayRecommendation: (PostPlayRecommendation, manualSelection: Boolean) -> Unit = { _, _ -> },
    onOpenRecommendationDetails: (PostPlayRecommendation) -> Unit = {},
    onResumeTitle: (com.nuvio.tv.domain.model.WatchProgress) -> Unit,
    onOpenPartyMedia: (PartyMedia) -> Unit = {}
) {
    // Everything the player draws, popups included, shares one look. Touch gets no ripple or
    // tint; TV keeps the default as a fallback so no focused row can become invisible.
    val indication = if (com.nuvio.tv.BuildConfig.IS_TV_BUILD) {
        androidx.compose.foundation.LocalIndication.current
    } else {
        NoPlayerIndication
    }
    androidx.compose.runtime.CompositionLocalProvider(
        com.nuvio.tv.ui.components.LocalPlayerChrome provides true,
        androidx.compose.foundation.LocalIndication provides indication
    ) {
        PlayerScreenContent(
            viewModel = viewModel,
            onBackPress = onBackPress,
            onPlaybackErrorBack = onPlaybackErrorBack,
            onPlaybackEnded = onPlaybackEnded,
            onPlayRecommendation = onPlayRecommendation,
            onOpenRecommendationDetails = onOpenRecommendationDetails,
            onResumeTitle = onResumeTitle,
            onOpenPartyMedia = onOpenPartyMedia
        )
    }
}

@Composable
private fun PlayerScreenContent(
    viewModel: PlayerViewModel,
    onBackPress: (currentVideoId: String?, currentSeason: Int?, currentEpisode: Int?, autoPlayEnabled: Boolean, playbackCompleted: Boolean) -> Unit,
    onPlaybackErrorBack: () -> Unit = { onBackPress(null, null, null, false, false) },
    onPlaybackEnded: ((nextVideoId: String?, nextSeason: Int?, nextEpisode: Int?, exitReason: PlayerExitReason?) -> Unit)? = null,
    onPlayRecommendation: (PostPlayRecommendation, manualSelection: Boolean) -> Unit = { _, _ -> },
    onOpenRecommendationDetails: (PostPlayRecommendation) -> Unit = {},
    onResumeTitle: (com.nuvio.tv.domain.model.WatchProgress) -> Unit,
    onOpenPartyMedia: (PartyMedia) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val playerBadges = rememberPlayerBadges(viewModel, uiState)
    val partyState by viewModel.party.state.collectAsState()
    val partyPlayback by viewModel.party.playback.collectAsState()
    val partyAvailable by viewModel.party.available.collectAsState()
    val partyCanUse by viewModel.party.canUse.collectAsState()
    val partyProfile by viewModel.party.profile.collectAsState()
    var partyNotice by remember { mutableStateOf<PartyNotice?>(null) }
    LaunchedEffect(Unit) {
        viewModel.party.notices.collectLatest { next ->
            partyNotice = next
            kotlinx.coroutines.delay(3000)
            partyNotice = null
        }
    }
    val postPlayRecommendationState by viewModel.postPlayRecommendationUiState.collectAsState()
    val panelRecommendations by viewModel.panelRecommendations.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadPanelRecommendations() }
    val effectiveAutoplayEnabled by viewModel.effectiveAutoplayEnabled.collectAsState(initial = false)
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val isRtl = isRtlLayout()
    // Offline playback: cached/buffered playback keeps going without a
    // network; once it stalls (or errors) with no connectivity, the
    // player shows a connect-to-network popup instead of a dead buffer.
    var isNetworkOnline by remember { mutableStateOf(context.isNetworkOnline()) }
    LaunchedEffect(context) {
        context.observeNetworkOnline().collect { isNetworkOnline = it }
    }
    // Connection lost mid-playback: the error popup stays until the
    // network returns, then the SAME stream restarts in place (OnRetry
    // replays the current source) instead of searching for a new one.
    var wasOfflineWithError by remember { mutableStateOf(false) }
    LaunchedEffect(isNetworkOnline, uiState.error) {
        if (!isNetworkOnline && uiState.error != null) {
            wasOfflineWithError = true
        } else if (isNetworkOnline && wasOfflineWithError && uiState.error != null) {
            wasOfflineWithError = false
            viewModel.onEvent(PlayerEvent.OnRetry)
        } else if (isNetworkOnline) {
            wasOfflineWithError = false
        }
    }
    var hasReachedPlayback by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        viewModel.playbackTimeline.collect { timeline ->
            if (timeline.currentPosition > 0L) hasReachedPlayback = true
        }
    }
    var showOfflineStallDialog by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.isBuffering, isNetworkOnline, uiState.error, hasReachedPlayback) {
        if (uiState.isBuffering && !isNetworkOnline && uiState.error == null && hasReachedPlayback) {
            delay(8_000L)
            showOfflineStallDialog = true
        } else {
            showOfflineStallDialog = false
        }
    }
    val containerFocusRequester = remember { FocusRequester() }
    val tvChrome = remember { TvChromeHandle() }
    var tvPlayerHasFocus by remember { mutableStateOf(false) }
    val tvControlsFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val progressBarFocusRequester = remember { FocusRequester() }
    val episodesFocusRequester = remember { FocusRequester() }
    val chaptersFocusRequester = remember { FocusRequester() }
    val subtitleSyncFocusRequester = remember { FocusRequester() }
    val streamsFocusRequester = remember { FocusRequester() }
    val sourceStreamsFocusRequester = remember { FocusRequester() }
    val skipIntroFocusRequester = remember { FocusRequester() }
    val streamInfoFocusRequester = remember { FocusRequester() }
    val postPlayRecommendationFocusRequester = remember { FocusRequester() }
    val postPlayRecommendationPlayerWindowFocusRequester = remember { FocusRequester() }
    var skipButtonActuallyVisible by remember { mutableStateOf(false) }
    var restoreStreamInfoFocus by remember { mutableStateOf(false) }
    val cinemaStyle = LocalCinemaStyle.current
    val controlsFadeMs = if (cinemaStyle) 300 else PLAYER_CONTROLS_FADE_DURATION_MS
    val controlsFade = if (cinemaStyle) CinemaTokens.playerFade else tween<Float>(controlsFadeMs)
    val trackMenuWasOpen = remember { booleanArrayOf(false) }
    var focusPlayAfterMoreBack by remember { mutableStateOf(false) }
    var hideControlsAfterStreamInfo by remember { mutableStateOf(false) }
    val nextEpisodeFocusRequester = remember { FocusRequester() }
    var subtitleDelayFocusTarget by remember { mutableStateOf(SubtitleDelayFocusTarget.SLIDER) }
    val subtitleDelayResetFocusRequester = remember { FocusRequester() }
    val subtitleDelaySyncLineFocusRequester = remember { FocusRequester() }
    var subtitleTimingConsumeNextConfirmKeyUp by remember { mutableStateOf(false) }
    var reportCodeVisible by remember { mutableStateOf(false) }
    var exitDispatched by remember { mutableStateOf(false) }
    var externalHandoffInProgress by remember { mutableStateOf(false) }
    // Touch true-fullscreen (reference-style): the windowed box expands to
    // fill the screen and the below-box panel hides. Back exits it first.
    var touchFullscreen by remember { mutableStateOf(false) }
    val autoPlayEnabledForBack = playerBackTreatsSkipAsAutoPlay(
        streamAutoPlayMode = uiState.streamAutoPlayMode,
        preferBingeGroupForNextEpisode = uiState.streamAutoPlayPreferBingeGroupForNextEpisode
    )

    val exitPlayer: () -> Unit = exitPlayer@{
        if (exitDispatched) return@exitPlayer
        exitDispatched = true
        val timeline = viewModel.playbackTimeline.value
        viewModel.stopAndRelease()
        val completed = postPlayRecommendationState.isVisible || uiState.playbackEnded ||
            (!timeline.isLive &&
                timeline.duration > 0L &&
                (timeline.currentPosition.toFloat() / timeline.duration.toFloat()) >= WatchProgress.COMPLETED_THRESHOLD)
        val (focusSeason, focusEpisode) = uiState.returnFocusSeasonEpisode(completed)
        onBackPress(
            uiState.currentVideoId,
            focusSeason,
            focusEpisode,
            autoPlayEnabledForBack,
            completed
        )
    }
    val exitPlayerFromError: () -> Unit = exitPlayerFromError@{
        if (exitDispatched) return@exitPlayerFromError
        exitDispatched = true
        viewModel.stopAndRelease()
        onPlaybackErrorBack()
    }
    val dismissStreamInfoOverlay = {
        viewModel.onEvent(PlayerEvent.OnDismissStreamInfo)
    }
    val returnToPlayerFromPostPlay = {
        viewModel.returnToPlayerFromPostPlay()
    }

    val currentOnPlaybackEnded by rememberUpdatedState(onPlaybackEnded)
    // Episode prev/next transport buttons: the VM sets nextEpisodeNavTarget; the
    // screen dispatches the host exit (same shape as natural playback-end autoplay).
    LaunchedEffect(uiState.nextEpisodeNavTarget) {
        val target = uiState.nextEpisodeNavTarget ?: return@LaunchedEffect
        viewModel.clearNextEpisodeNavTarget()
        if (!exitDispatched) {
            exitDispatched = true
            viewModel.stopAndRelease()
            currentOnPlaybackEnded?.invoke(
                target.videoId,
                target.season,
                target.episode,
                null
            ) ?: onBackPress(target.videoId, target.season, target.episode, autoPlayEnabledForBack, false)
        }
    }
    val currentOnBackPress by rememberUpdatedState(onBackPress)
    val currentOnPlayRecommendation by rememberUpdatedState(onPlayRecommendation)
    val currentOnOpenRecommendationDetails by rememberUpdatedState(onOpenRecommendationDetails)
    val nextEpisodeForEndPrompt = uiState.nextEpisode?.takeIf {
        it.hasAired && !(it.released.isNullOrBlank() && it.available == false)
    }
    val shouldConfirmNextEpisodeOnEnd =
        uiState.playbackEnded &&
            uiState.error == null &&
            (uiState.streamAutoPlayMode != StreamAutoPlayMode.MANUAL ||
                uiState.streamAutoPlayPreferBingeGroupForNextEpisode) &&
            !uiState.streamAutoPlayNextEpisodeEnabled &&
            nextEpisodeForEndPrompt != null
    val returnToDetailsFromEndPrompt = {
        viewModel.stopAndRelease()
        val (focusSeason, focusEpisode) = uiState.returnFocusSeasonEpisode(completed = true)
        currentOnBackPress(
            uiState.currentVideoId,
            focusSeason,
            focusEpisode,
            true,
            true
        )
    }
    val continueToNextEpisodeFromEndPrompt = {
        val next = nextEpisodeForEndPrompt
        if (next != null) {
            viewModel.stopAndRelease()
            val cb = currentOnPlaybackEnded
            if (cb != null) {
                cb(next.videoId, next.season, next.episode, null)
            } else {
                val (focusSeason, focusEpisode) = uiState.returnFocusSeasonEpisode(completed = true)
                currentOnBackPress(
                    uiState.currentVideoId,
                    focusSeason,
                    focusEpisode,
                    false,
                    true
                )
            }
        }
    }

    LaunchedEffect(uiState.playbackIssueReportStatus, uiState.playbackIssueReportId) {
        if (uiState.playbackIssueReportStatus == PlaybackIssueReportStatus.Sent &&
            !uiState.playbackIssueReportId.isNullOrBlank()
        ) {
            reportCodeVisible = true
            viewModel.scheduleHideControls()
            viewModel.onUserInteraction()
            delay(5000)
            reportCodeVisible = false
        } else if (uiState.playbackIssueReportStatus != PlaybackIssueReportStatus.Sent) {
            reportCodeVisible = false
        }
    }

    val handleBackPress = handleBackPress@{
        if (externalHandoffInProgress) return@handleBackPress
        if (postPlayRecommendationState.canReturnToPlayer && !uiState.playbackEnded) {
            returnToPlayerFromPostPlay()
            viewModel.hideControls()
        } else if (postPlayRecommendationState.isVisible || postPlayRecommendationState.isLoadingRecommendation) {
            exitPlayer()
        } else if (shouldConfirmNextEpisodeOnEnd) {
            returnToDetailsFromEndPrompt()
        } else if (uiState.error != null) {
            exitPlayerFromError()
        } else if (showOfflineStallDialog) {
            // The no-connection popup: back leaves the player instead of being
            // swallowed by the touch player's fullscreen handling.
            exitPlayerFromError()
        } else if (uiState.subtitleSyncPanel != null) {
            viewModel.onEvent(PlayerEvent.OnDismissSubtitleSyncPanel)
        } else if (uiState.showAudioOverlay || uiState.showSubtitleOverlay) {
            viewModel.onEvent(PlayerEvent.OnDismissTransientOverlay)
        } else if (uiState.showStreamInfoOverlay) {
            dismissStreamInfoOverlay()
            if (hideControlsAfterStreamInfo) {
                viewModel.hideControls()
            } else if (uiState.showControls) {
                restoreStreamInfoFocus = true
                if (!cinemaStyle && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) viewModel.onEvent(PlayerEvent.OnShowMoreDialog)
            }
            hideControlsAfterStreamInfo = false
        } else if (uiState.showPauseOverlay && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
            viewModel.onEvent(PlayerEvent.OnDismissPauseOverlay)
        } else if (uiState.showMoreDialog) {
            // The Cinema controls put focus back on the button the menu came from.
            focusPlayAfterMoreBack = !cinemaStyle
            viewModel.onEvent(PlayerEvent.OnDismissMoreDialog)
        } else if (uiState.showSubtitleTimingDialog) {
            viewModel.onEvent(PlayerEvent.OnDismissSubtitleTimingDialog)
        } else if (uiState.showSubtitleDelayOverlay) {
            viewModel.onEvent(PlayerEvent.OnHideSubtitleDelayOverlay)
        } else if (uiState.showSubtitleStylePanel) {
            viewModel.onEvent(PlayerEvent.OnDismissSubtitleStylePanel)
        } else if (uiState.showPartyPanel) {
            viewModel.onEvent(PlayerEvent.OnDismissPartyPanel)
        } else if (uiState.showSourcesPanel) {
            if (uiState.currentStreamUrl.isNullOrBlank()) {
                exitPlayer()
            } else {
                viewModel.onEvent(PlayerEvent.OnDismissSourcesPanel)
            }
        } else if (uiState.showChaptersPanel) {
            viewModel.onEvent(PlayerEvent.OnDismissChaptersPanel)
        } else if (uiState.showEpisodesPanel) {
            if (uiState.showEpisodeStreams) {
                viewModel.onEvent(PlayerEvent.OnBackFromEpisodeStreams)
            } else {
                viewModel.onEvent(PlayerEvent.OnDismissEpisodesPanel)
            }
        } else if (uiState.postPlayMode is PostPlayMode.AutoPlay &&
            postPlayRecommendationState.recommendation == null
        ) {
            viewModel.onEvent(PlayerEvent.OnDismissNextEpisodeCard)
            if (skipButtonActuallyVisible) {
                runCatching { skipIntroFocusRequester.requestFocus() }
            } else {
                runCatching { containerFocusRequester.requestFocus() }
            }
        } else if (skipButtonActuallyVisible && !uiState.showControls) {
            viewModel.onEvent(PlayerEvent.OnDismissSkipIntro)
        } else if (uiState.postPlayMode is PostPlayMode.StillWatching) {
            viewModel.onEvent(PlayerEvent.OnDismissStillWatchingPrompt)
        } else if (touchFullscreen) {
            // Safety net (TouchPlayerControls' BackHandler normally claims
            // back first): leave fullscreen, never exit the player from here.
            touchFullscreen = false
        } else if (com.nuvio.tv.ui.mobile.isTvFlavorBuild && tvChrome.dismiss()) {
            // TV: the controls (or the skip offer) closed; the next Back leaves.
        } else if (uiState.showControls && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
            viewModel.hideControls()
        } else {
            exitPlayer()
        }
    }

    BackHandler {
        handleBackPress()
    }

    LaunchedEffect(
        uiState.playbackEnded,
        uiState.error,
        uiState.pendingExitReason,
        shouldConfirmNextEpisodeOnEnd,
        postPlayRecommendationState.blocksNaturalCompletion
    ) {
        val explicitReason = uiState.pendingExitReason
        val shouldDispatchNatural = uiState.playbackEnded &&
            uiState.error == null &&
            uiState.postPlayMode?.blocksNaturalCompletion() != true &&
            !postPlayRecommendationState.blocksNaturalCompletion &&
            !shouldConfirmNextEpisodeOnEnd &&
            explicitReason == null
        when {
            explicitReason == PlayerExitReason.StillWatchingPrompt -> {
                viewModel.stopAndRelease()
                val cb = currentOnPlaybackEnded
                if (cb != null) {
                    cb(null, null, null, PlayerExitReason.StillWatchingPrompt)
                } else {
                    val (focusSeason, focusEpisode) = uiState.returnFocusSeasonEpisode(completed = true)
                    currentOnBackPress(
                        uiState.currentVideoId,
                        focusSeason,
                        focusEpisode,
                        autoPlayEnabledForBack,
                        true
                    )
                }
                viewModel.consumePendingExitReason()
            }
            shouldDispatchNatural -> {
                viewModel.stopAndRelease()
                val next = uiState.nextEpisode?.takeIf {
                    it.hasAired && !(it.released.isNullOrBlank() && it.available == false)
                }
                val cb = currentOnPlaybackEnded
                if (cb != null) {
                    cb(next?.videoId, next?.season, next?.episode, null)
                } else {
                    val (focusSeason, focusEpisode) = uiState.returnFocusSeasonEpisode(completed = true)
                    currentOnBackPress(
                        uiState.currentVideoId,
                        focusSeason,
                        focusEpisode,
                        autoPlayEnabledForBack,
                        true
                    )
                }
            }
        }
    }

    // Handle lifecycle events
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    // In picture-in-picture (mobiletest flavor only) the
                    // activity pauses while the video keeps playing in
                    // the PiP window — don't pause there.
                    val hostActivity = context as? androidx.activity.ComponentActivity
                    if (!com.nuvio.tv.ui.mobile.isPipFlavorBuild || hostActivity?.isInPictureInPictureMode != true) {
                        viewModel.pauseForLifecycle()
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    // This back stack entry also stops when the player is navigated away from or
                    // exited, where the normal release has to run; only act when the app itself
                    // left the foreground.
                    val hostActivity = context as? androidx.activity.ComponentActivity
                    // Never release the player for a background stop
                    // while actually in PiP: some OEMs deliver stop
                    // inside the PiP window, and releasing there
                    // kills the floating video.
                    val inPip = com.nuvio.tv.ui.mobile.isPipFlavorBuild &&
                        hostActivity?.isInPictureInPictureMode == true
                    if (
                        hostActivity != null && !inPip &&
                        isAppBackgroundStop(
                            isFinishing = hostActivity.isFinishing,
                            isChangingConfigurations = hostActivity.isChangingConfigurations,
                            hostState = hostActivity.lifecycle.currentState
                        )
                    ) {
                        viewModel.releaseForBackground()
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    // Re-create the MediaSession so media controls work in foreground.
                    // Don't auto-resume playback — let the user press play.
                    viewModel.resumeForLifecycle()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Bump UI thread priority to THREAD_PRIORITY_DISPLAY (-4) while the player is active.
    // The Linux scheduler favors the thread under CPU pressure (background addon prefetch,
    // Trakt sync, image decode), reducing dropped frames at scene cuts and during decoder
    // spin-up. Restored on dispose so non-player screens stay at default priority.
    DisposableEffect(Unit) {
        val tid = android.os.Process.myTid()
        val previousPriority = runCatching { android.os.Process.getThreadPriority(tid) }.getOrDefault(0)
        runCatching {
            android.os.Process.setThreadPriority(tid, android.os.Process.THREAD_PRIORITY_DISPLAY)
        }
        onDispose {
            runCatching {
                android.os.Process.setThreadPriority(tid, previousPriority)
            }
        }
    }

    // Frame rate matching lifecycle.
    val activity = LocalContext.current as? android.app.Activity
    LaunchedEffect(activity) {
        viewModel.attachHostActivity(activity)
        viewModel.startInitialPlaybackIfNeeded()
    }
    DisposableEffect(activity) {
        onDispose {
            viewModel.attachHostActivity(null)
        }
    }
    LaunchedEffect(uiState.frameRateMatchingMode) {
        if (activity != null &&
            uiState.frameRateMatchingMode == com.nuvio.tv.data.local.FrameRateMatchingMode.OFF
        ) {
            com.nuvio.tv.core.player.FrameRateUtils.restoreOriginalDisplayMode(activity)
        }
    }
    // Restore original display mode when leaving the player
    val currentFrameRateMatchingMode by rememberUpdatedState(uiState.frameRateMatchingMode)
    DisposableEffect(activity) {
        onDispose {
            if (activity != null) {
                if (currentFrameRateMatchingMode == com.nuvio.tv.data.local.FrameRateMatchingMode.START_STOP) {
                    com.nuvio.tv.core.player.FrameRateUtils.restoreOriginalDisplayMode(activity)
                } else {
                    com.nuvio.tv.core.player.FrameRateUtils.cleanupDisplayListener()
                    com.nuvio.tv.core.player.FrameRateUtils.clearOriginalDisplayMode()
                }
            }
        }
    }

    // Request focus for key events when controls visibility or panel state changes
    LaunchedEffect(
        uiState.showControls,
        uiState.showEpisodesPanel,
        uiState.showSourcesPanel,
        uiState.showChaptersPanel,
        uiState.showPartyPanel,
        uiState.showSubtitleStylePanel,
        uiState.showSubtitleDelayOverlay,
        uiState.showSubtitleTimingDialog,
        uiState.showAudioOverlay,
        uiState.showSubtitleOverlay,
        (uiState.showSpeedDialog || uiState.showDiscTitlesDialog),
        shouldConfirmNextEpisodeOnEnd,
        postPlayRecommendationState.isVisible,
    ) {
        val trackMenuOpen = uiState.showAudioOverlay || uiState.showSubtitleOverlay
        val leavingTrackMenu = cinemaStyle && trackMenuWasOpen[0] && !trackMenuOpen
        trackMenuWasOpen[0] = trackMenuOpen
        if (shouldConfirmNextEpisodeOnEnd || postPlayRecommendationState.isVisible) return@LaunchedEffect
        if (uiState.error != null) return@LaunchedEffect
        // TV: the touch controls own the remote focus; only recover it if a closed
        // overlay left nothing focused, never pull it off the button in use.
        if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
            kotlinx.coroutines.delay(250)
            if (!tvPlayerHasFocus) runCatching { containerFocusRequester.requestFocus() }
            return@LaunchedEffect
        }
        if (uiState.showPartyPanel) return@LaunchedEffect
        // The menu's own button takes focus back.
        if (leavingTrackMenu && uiState.showControls) return@LaunchedEffect
        if (uiState.showControls && !uiState.showEpisodesPanel && !uiState.showSourcesPanel && !uiState.showChaptersPanel &&
            !uiState.showAudioOverlay && !uiState.showSubtitleOverlay &&
            !uiState.showSubtitleStylePanel && !uiState.showSubtitleDelayOverlay &&
            !uiState.showSubtitleTimingDialog &&
            !(uiState.showSpeedDialog || uiState.showDiscTitlesDialog)
        ) {
            // Wait for AnimatedVisibility animation to complete before focusing play/pause button
            kotlinx.coroutines.delay(250)
            try {
                playPauseFocusRequester.requestFocus()
            } catch (e: Exception) {
                // Focus requester may not be ready yet
            }
        } else if (!uiState.showControls) {
            // When controls are hidden, let skip intro button take focus if visible
            val skipVisible = uiState.activeSkipInterval != null && !uiState.skipIntervalDismissed
            val nextEpisodeVisible = uiState.postPlayMode is PostPlayMode.AutoPlay
            if (!skipVisible && !nextEpisodeVisible) {
                try {
                    containerFocusRequester.requestFocus()
                } catch (e: Exception) {
                    // Focus requester may not be ready yet
                }
            }
            // If skip or next episode card is visible, their own LaunchedEffect will request focus
        }
    }

    // TV: whatever layer just closed, never leave the remote with nothing focused.
    if (com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
        val tvLayerOpen = uiState.showEpisodesPanel || uiState.showSourcesPanel || uiState.showPartyPanel ||
            uiState.showChaptersPanel || uiState.showAudioOverlay || uiState.showSubtitleOverlay ||
            uiState.showSubtitleStylePanel || uiState.showSpeedDialog || uiState.showDiscTitlesDialog ||
            uiState.showSubtitleTimingDialog || uiState.showStreamInfoOverlay || uiState.showMoreDialog ||
            shouldConfirmNextEpisodeOnEnd || postPlayRecommendationState.isVisible ||
            uiState.postPlayMode is PostPlayMode.StillWatching || uiState.error != null
        LaunchedEffect(tvPlayerHasFocus, tvLayerOpen) {
            if (!tvPlayerHasFocus && !tvLayerOpen) {
                kotlinx.coroutines.delay(400)
                runCatching { containerFocusRequester.requestFocus() }
            }
        }
    }

    // Initial focus on container - the LaunchedEffect above will handle focusing controls
    LaunchedEffect(Unit) {
        if (uiState.error == null) {
            containerFocusRequester.requestFocus()
        }
    }
    LaunchedEffect(uiState.showSubtitleDelayOverlay) {
        subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SLIDER
    }
    LaunchedEffect(uiState.showSubtitleTimingDialog) {
        if (!uiState.showSubtitleTimingDialog) {
            subtitleTimingConsumeNextConfirmKeyUp = false
        }
    }
    LaunchedEffect(uiState.showStreamInfoOverlay, uiState.showControls, uiState.showMoreDialog) {
        if (!uiState.showStreamInfoOverlay && uiState.showControls && restoreStreamInfoFocus) {
            delay(250)
            // Opened from the info panel, its button is no longer on screen: go back to play.
            val target = if (uiState.showMoreDialog) streamInfoFocusRequester else playPauseFocusRequester
            runCatching { target.requestFocus() }
            restoreStreamInfoFocus = false
        }
    }
    val moreDialogOpen by rememberUpdatedState(uiState.showMoreDialog)
    val controlsVisibleForMoreBack by rememberUpdatedState(uiState.showControls)
    val playerHasError by rememberUpdatedState(uiState.error != null)
    LaunchedEffect(focusPlayAfterMoreBack) {
        if (!focusPlayAfterMoreBack) return@LaunchedEffect
        runCatching { playPauseFocusRequester.requestFocus() }
        delay(200)
        if (!moreDialogOpen && controlsVisibleForMoreBack && !playerHasError) {
            playPauseFocusRequester.requestFocusAfterFrames(frames = 0)
        }
        focusPlayAfterMoreBack = false
    }

    val transparentLetterbox = uiState.transparentLetterbox &&
        uiState.internalPlayerEngine != InternalPlayerEngine.MVP_PLAYER
    DisposableEffect(transparentLetterbox) {
        if (!transparentLetterbox) {
            return@DisposableEffect onDispose {}
        }
        PlayerWindowBackdrop.acquireTransparent()
        onDispose { PlayerWindowBackdrop.releaseTransparent() }
    }

    // Controls and menus drawn over HDR video get the HDR brightness when the user enables it;
    // the video surface and its subtitles are never inside this layer.
    val playerControlsDim = Modifier.playerControlsBrightness(uiState.playerControlsBrightness)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (transparentLetterbox) Modifier else Modifier.background(Color.Black))
            .focusRequester(containerFocusRequester)
            .onFocusChanged {
                tvPlayerHasFocus = it.hasFocus
                // TV: the remote is handled by the player controls. Focus parked on
                // this container would leave every button deaf, so pass it on.
                if (com.nuvio.tv.ui.mobile.isTvFlavorBuild && it.isFocused) {
                    runCatching { tvControlsFocusRequester.requestFocus() }
                }
            }
            .focusable(enabled = uiState.error == null)
            .onPreviewKeyEvent { keyEvent ->
                // Consume the confirm KEY_UP that opened the subtitle timing dialog before
                // the newly focused "Sync" button can treat it as a second click. Preview
                // is required: after open, focus moves into the dialog so onKeyEvent on
                // this container no longer receives the release.
                if (subtitleTimingConsumeNextConfirmKeyUp &&
                    keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_UP &&
                    (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
                        keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER ||
                        keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)
                ) {
                    subtitleTimingConsumeNextConfirmKeyUp = false
                    return@onPreviewKeyEvent true
                }

                val postPlayHandlesBack = postPlayRecommendationState.isVisible ||
                    postPlayRecommendationState.isLoadingRecommendation ||
                    postPlayRecommendationState.isTrailerPlaying
                if (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ESCAPE ||
                    (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK && !postPlayHandlesBack)
                ) {
                    return@onPreviewKeyEvent when (keyEvent.nativeKeyEvent.action) {
                        KeyEvent.ACTION_DOWN -> true
                        KeyEvent.ACTION_UP -> {
                            handleBackPress()
                            true
                        }
                        else -> true
                    }
                }

                val keyCode = keyEvent.nativeKeyEvent.keyCode
                if (keyCode != KeyEvent.KEYCODE_CAPTIONS && keyCode != KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK) {
                    return@onPreviewKeyEvent false
                }

                if (keyEvent.nativeKeyEvent.action != KeyEvent.ACTION_UP) {
                    return@onPreviewKeyEvent true
                }

                if (keyCode == KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK) {
                    if (
                        !uiState.showSubtitleDelayOverlay &&
                        !uiState.showEpisodesPanel &&
                        !uiState.showSourcesPanel && !uiState.showChaptersPanel &&
                        !uiState.showPartyPanel &&
                        !uiState.showAudioOverlay &&
                        !uiState.showSubtitleOverlay &&
                        !uiState.showSubtitleStylePanel &&
                        !uiState.showSubtitleTimingDialog &&
                        !(uiState.showSpeedDialog || uiState.showDiscTitlesDialog)
                    ) {
                        viewModel.onEvent(PlayerEvent.OnShowAudioOverlay)
                    }
                    return@onPreviewKeyEvent true
                }

                if (uiState.showSubtitleDelayOverlay) {
                    viewModel.onEvent(PlayerEvent.OnHideSubtitleDelayOverlay)
                } else if (
                    !uiState.showEpisodesPanel &&
                    !uiState.showSourcesPanel && !uiState.showChaptersPanel &&
                    !uiState.showPartyPanel &&
                    !uiState.showAudioOverlay &&
                    !uiState.showSubtitleOverlay &&
                    !uiState.showSubtitleStylePanel &&
                    !uiState.showSubtitleTimingDialog &&
                    !(uiState.showSpeedDialog || uiState.showDiscTitlesDialog)
                ) {
                    viewModel.onEvent(PlayerEvent.OnShowSubtitleOverlay)
                }
                true
            }
            .onKeyEvent { keyEvent ->
                // KEY_UP confirm for Sync Line is consumed in onPreviewKeyEvent so it still
                // runs after focus moves into the timing dialog.
                if (uiState.showSubtitleDelayOverlay) {
                    if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                        when (subtitleDelayFocusTarget) {
                            SubtitleDelayFocusTarget.SLIDER -> {
                                when (keyEvent.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        viewModel.onEvent(PlayerEvent.OnAdjustSubtitleDelay(-SUBTITLE_DELAY_STEP_MS))
                                        return@onKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        viewModel.onEvent(PlayerEvent.OnAdjustSubtitleDelay(SUBTITLE_DELAY_STEP_MS))
                                        return@onKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                                        subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SYNC_LINE
                                        return@onKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_DPAD_CENTER,
                                    KeyEvent.KEYCODE_ENTER,
                                    KeyEvent.KEYCODE_NUMPAD_ENTER,
                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                        return@onKeyEvent true
                                    }
                                }
                            }
                            SubtitleDelayFocusTarget.RESET -> {
                                val towardSyncLine = if (isRtl) {
                                    KeyEvent.KEYCODE_DPAD_LEFT
                                } else {
                                    KeyEvent.KEYCODE_DPAD_RIGHT
                                }
                                val awayFromSyncLine = if (isRtl) {
                                    KeyEvent.KEYCODE_DPAD_RIGHT
                                } else {
                                    KeyEvent.KEYCODE_DPAD_LEFT
                                }
                                when (keyEvent.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_CENTER,
                                    KeyEvent.KEYCODE_ENTER,
                                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                        viewModel.onEvent(PlayerEvent.OnResetSubtitleDelay())
                                        subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SLIDER
                                        return@onKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                        subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SLIDER
                                        return@onKeyEvent true
                                    }
                                    towardSyncLine -> {
                                        subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SYNC_LINE
                                        return@onKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_DPAD_DOWN,
                                    awayFromSyncLine -> {
                                        return@onKeyEvent true
                                    }
                                }
                            }
                            SubtitleDelayFocusTarget.SYNC_LINE -> {
                                val towardReset = if (isRtl) {
                                    KeyEvent.KEYCODE_DPAD_RIGHT
                                } else {
                                    KeyEvent.KEYCODE_DPAD_LEFT
                                }
                                val awayFromReset = if (isRtl) {
                                    KeyEvent.KEYCODE_DPAD_LEFT
                                } else {
                                    KeyEvent.KEYCODE_DPAD_RIGHT
                                }
                                when (keyEvent.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_CENTER,
                                    KeyEvent.KEYCODE_ENTER,
                                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                        subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SLIDER
                                        // KEY_DOWN open: swallow the trailing KEY_UP so the
                                        // dialog's Sync control does not treat it as a click.
                                        subtitleTimingConsumeNextConfirmKeyUp = true
                                        viewModel.onEvent(PlayerEvent.OnShowSubtitleTimingDialog)
                                        return@onKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                        subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SLIDER
                                        return@onKeyEvent true
                                    }
                                    towardReset -> {
                                        subtitleDelayFocusTarget = SubtitleDelayFocusTarget.RESET
                                        return@onKeyEvent true
                                    }
                                    KeyEvent.KEYCODE_DPAD_DOWN,
                                    awayFromReset -> {
                                        return@onKeyEvent true
                                    }
                                }
                            }
                        }
                    }
                    if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_UP &&
                        (keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                            keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
                    ) {
                        return@onKeyEvent true
                    }
                    if (keyEvent.nativeKeyEvent.keyCode != KeyEvent.KEYCODE_BACK) {
                        // While open, consume all non-back keys to avoid accidental dismissal.
                        return@onKeyEvent true
                    }
                }

                // When a side panel or dialog is open, let it handle all keys
                val panelOrDialogOpen = uiState.showEpisodesPanel || uiState.showSourcesPanel || uiState.showPartyPanel ||
                        uiState.showChaptersPanel ||
                        uiState.showAudioOverlay || uiState.showSubtitleOverlay ||
                        uiState.showSubtitleStylePanel || (uiState.showSpeedDialog || uiState.showDiscTitlesDialog) ||
                        uiState.showSubtitleDelayOverlay || uiState.showSubtitleTimingDialog ||
                        uiState.showMoreDialog ||
                        shouldConfirmNextEpisodeOnEnd ||
                        uiState.postPlayMode is PostPlayMode.StillWatching ||
                        postPlayRecommendationState.isVisible ||
                        uiState.error != null
                if (panelOrDialogOpen) return@onKeyEvent false
                // TV builds use the custom touch player, which handles D-pad keys itself.
                if (com.nuvio.tv.ui.mobile.isTvFlavorBuild && keyEvent.nativeKeyEvent.keyCode in intArrayOf(
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER
                    )) return@onKeyEvent false

                if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_UP) {
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (!uiState.showControls) {
                                viewModel.onEvent(PlayerEvent.OnCommitPreviewSeek)
                                return@onKeyEvent true
                            }
                        }
                    }
                    return@onKeyEvent false
                }

                if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    if (uiState.showPauseOverlay && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
                        when (keyEvent.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_CENTER,
                            KeyEvent.KEYCODE_ENTER,
                            KeyEvent.KEYCODE_NUMPAD_ENTER,
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                // Resume directly from pause overlay in one click.
                                viewModel.onEvent(PlayerEvent.OnSetPlaybackPaused(paused = false))
                            }
                            KeyEvent.KEYCODE_MEDIA_PAUSE,
                            KeyEvent.KEYCODE_MEDIA_STOP -> {
                            }
                            else -> {
                                viewModel.onEvent(PlayerEvent.OnDismissPauseOverlay)
                            }
                        }
                        return@onKeyEvent true
                    }
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (!uiState.showControls) {
                                viewModel.onEvent(PlayerEvent.OnPlayPause)
                                true
                            } else {
                                // Let the focused button handle it
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            val overlayButtonsCoexist = skipButtonActuallyVisible &&
                                uiState.postPlayMode is PostPlayMode.AutoPlay
                            if (!uiState.showControls && !overlayButtonsCoexist) {
                                val isLeft =
                                    keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                                val deltaMs = PlayerScrubRates.deltaMsForKeyRepeat(
                                    repeatCount = keyEvent.nativeKeyEvent.repeatCount,
                                    forward = !isLeft
                                )
                                viewModel.onEvent(PlayerEvent.OnPreviewSeekBy(deltaMs))
                                true
                            } else {
                                // Let focus system handle navigation when controls are visible
                                // or both skip and next-episode buttons are on screen
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                                if (!uiState.showControls) {
                                    viewModel.onEvent(PlayerEvent.OnToggleControls)
                                } else {
                                    try {
                                        progressBarFocusRequester.requestFocus()
                                    } catch (_: Exception) {
                                        val skipVisible = skipButtonActuallyVisible
                                        if (skipVisible) {
                                            try {
                                                skipIntroFocusRequester.requestFocus()
                                            } catch (_: Exception) {
                                            }
                                        } else if (uiState.postPlayMode is PostPlayMode.AutoPlay) {
                                            try {
                                                nextEpisodeFocusRequester.requestFocus()
                                            } catch (_: Exception) {
                                            }
                                        } else {
                                            viewModel.hideControls()
                                        }
                                    }
                                }
                                true
                            }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (!uiState.showControls) {
                                viewModel.onEvent(PlayerEvent.OnToggleControls)
                                true
                            } else {
                                // Let focus system handle navigation when controls are visible
                                false
                            }
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                            viewModel.onEvent(PlayerEvent.OnPlayPause)
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY -> {
                            viewModel.onEvent(PlayerEvent.OnSetPlaybackPaused(paused = false))
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                            viewModel.onEvent(PlayerEvent.OnSetPlaybackPaused(paused = true))
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_STOP -> {
                            viewModel.onEvent(PlayerEvent.OnPlayPause)
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_NEXT,
                        KeyEvent.KEYCODE_CHANNEL_UP,
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                        KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                            if (uiState.chapters.isEmpty()) {
                                false
                            } else {
                                val forward = keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT ||
                                    keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_CHANNEL_UP
                                viewModel.onEvent(PlayerEvent.OnSkipChapter(forward))
                                true
                            }
                        }
                        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                            viewModel.onEvent(
                                PlayerEvent.OnSeekBy(
                                    PlayerScrubRates.deltaMsForKeyRepeat(
                                        repeatCount = keyEvent.nativeKeyEvent.repeatCount,
                                        forward = true
                                    )
                                )
                            )
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_REWIND -> {
                            viewModel.onEvent(
                                PlayerEvent.OnSeekBy(
                                    PlayerScrubRates.deltaMsForKeyRepeat(
                                        repeatCount = keyEvent.nativeKeyEvent.repeatCount,
                                        forward = false
                                    )
                                )
                            )
                            true
                        }
                        KeyEvent.KEYCODE_INFO -> {
                            if (uiState.showStreamInfoOverlay) {
                                viewModel.onEvent(PlayerEvent.OnDismissStreamInfo)
                                if (hideControlsAfterStreamInfo) {
                                    viewModel.hideControls()
                                } else if (uiState.showControls && !com.nuvio.tv.ui.mobile.isTvFlavorBuild) {
                                    restoreStreamInfoFocus = true
                                    viewModel.onEvent(PlayerEvent.OnShowMoreDialog)
                                }
                                hideControlsAfterStreamInfo = false
                            } else {
                                hideControlsAfterStreamInfo = !uiState.showControls
                                viewModel.onEvent(PlayerEvent.OnShowStreamInfo)
                            }
                            true
                        }
                        else -> false
                    }
                } else false
            }
    ) {
        val postPlayRecommendationPlayerWidth by animateFloatAsState(
            targetValue = if (postPlayRecommendationState.isVisible) 0.32f else 1f,
            animationSpec = tween(durationMillis = POST_PLAY_RECOMMENDATION_TRANSITION_MS),
            label = "postPlayRecommendationPlayerWidth"
        )
        val postPlayRecommendationPlayerPadding by animateDpAsState(
            targetValue = if (postPlayRecommendationState.isVisible) NuvioTheme.spacing.xxl else 0.dp,
            animationSpec = tween(durationMillis = POST_PLAY_RECOMMENDATION_TRANSITION_MS),
            label = "postPlayRecommendationPlayerPadding"
        )
        val postPlayRecommendationPlayerCornerRadius by animateDpAsState(
            targetValue = if (postPlayRecommendationState.isVisible) 12.dp else 0.dp,
            animationSpec = tween(durationMillis = POST_PLAY_RECOMMENDATION_TRANSITION_MS),
            label = "postPlayRecommendationPlayerCornerRadius"
        )
        val postPlayRecommendationPlayerBorderAlpha by animateFloatAsState(
            targetValue = if (postPlayRecommendationState.isVisible) 0.2f else 0f,
            animationSpec = tween(durationMillis = POST_PLAY_RECOMMENDATION_TRANSITION_MS),
            label = "postPlayRecommendationPlayerBorderAlpha"
        )
        val playerSurfaceShape = RoundedCornerShape(postPlayRecommendationPlayerCornerRadius)
        val playerSurfaceIsFullscreen = !postPlayRecommendationState.isVisible &&
            postPlayRecommendationPlayerWidth >= 0.999f
        var subtitleControlsClearancePx by remember { mutableFloatStateOf(0f) }
        var progressBarSubtitleClearancePx by remember { mutableFloatStateOf(0f) }
        var controlsTitleRightPx by remember { mutableFloatStateOf(0f) }
        var subtitleTextMetrics by remember { mutableStateOf<SubtitleTextMetrics?>(null) }
        var skipClearancePx by remember { mutableFloatStateOf(0f) }
        var postPlayClearancePx by remember { mutableFloatStateOf(0f) }
        var seekClearancePx by remember { mutableFloatStateOf(0f) }
        val subtitleClearanceGapPx = with(LocalDensity.current) { SUBTITLE_CONTROLS_GAP.toPx() }
        val postPlayOverlayMode = uiState.postPlayMode.takeIf {
            uiState.error == null &&
                !postPlayRecommendationState.isVisible &&
                postPlayRecommendationState.recommendation == null &&
                !shouldConfirmNextEpisodeOnEnd &&
                !uiState.showLoadingOverlay &&
                !uiState.showPauseOverlay &&
                !uiState.showStreamInfoOverlay &&
                !uiState.showEpisodesPanel &&
                !uiState.showSourcesPanel && !uiState.showChaptersPanel &&
                !uiState.showPartyPanel &&
                !uiState.showAudioOverlay &&
                !uiState.showSubtitleOverlay &&
                !uiState.showSubtitleStylePanel &&
                !uiState.showSubtitleDelayOverlay &&
                !uiState.showSubtitleTimingDialog &&
                !(uiState.showSpeedDialog || uiState.showDiscTitlesDialog) &&
                !uiState.showMoreDialog
        }
        val seekOverlayVisible = uiState.showSeekOverlay && !uiState.showControls && uiState.error == null &&
            !uiState.showLoadingOverlay && !uiState.showPauseOverlay &&
            !uiState.showSubtitleDelayOverlay && !uiState.showSubtitleTimingDialog &&
            !uiState.showMoreDialog &&
            !uiState.isLive
        val playerControlsVisible = uiState.showControls && uiState.error == null &&
            !uiState.showLoadingOverlay && !uiState.showPauseOverlay &&
            !uiState.showStreamInfoOverlay &&
            !uiState.showSubtitleStylePanel &&
            !uiState.showSubtitleDelayOverlay &&
            !uiState.showEpisodesPanel &&
            !uiState.showSourcesPanel && !uiState.showChaptersPanel &&
            !uiState.showPartyPanel &&
            // Cinema menus open above their button, with the controls still there.
            (cinemaStyle || !uiState.showAudioOverlay) &&
            (cinemaStyle || !uiState.showSubtitleOverlay) &&
            !(uiState.showSpeedDialog || uiState.showDiscTitlesDialog) &&
            !postPlayRecommendationState.isVisible &&
            uiState.postPlayMode !is PostPlayMode.StillWatching
        val latestPlayerControlsVisible by rememberUpdatedState(playerControlsVisible)
        LaunchedEffect(playerControlsVisible) {
            if (!playerControlsVisible) {
                subtitleControlsClearancePx = 0f
                progressBarSubtitleClearancePx = 0f
                controlsTitleRightPx = 0f
            }
        }
        val fallbackSubtitleLiftPx = with(LocalDensity.current) { SUBTITLE_CONTROLS_LIFT.toPx() }
        // Touch (phone/tablet, NOT TV) windowed mode, like the reference
        // player, in portrait AND landscape: a 16:9 video box at the top of
        // the screen with the detail/episodes panel below it. Portrait: the
        // box spans the full width. Landscape: the box height is capped at
        // 60% of the screen height (width follows the 16:9 ratio, centred).
        // TV (leanback) and the post-play shrink keep existing behaviour.
        // Touch-capable includes leanback TVs with a touchscreen:
        // they get the phone touch player (bottom bar,
        // sources button, touch panels), not the old TV layout.
        val isTouchUi = com.nuvio.tv.ui.mobile.isTouchCapableDevice()
        // TV builds mirror the phone/tablet app: same custom touch player,
        // always fullscreen (never the windowed portrait mode).
        val tvBuild = com.nuvio.tv.ui.mobile.isTvFlavorBuild
        val useCustomPlayer = isTouchUi || tvBuild
        val windowedConfig = androidx.compose.ui.platform.LocalConfiguration.current
        val windowedIsPortrait = windowedConfig.orientation ==
            android.content.res.Configuration.ORIENTATION_PORTRAIT
        val windowedBoxWidthDp = if (windowedIsPortrait) {
            windowedConfig.screenWidthDp.dp
        } else {
            minOf(
                windowedConfig.screenWidthDp.toFloat(),
                windowedConfig.screenHeightDp * 0.60f * (16f / 9f)
            ).dp
        }
        val windowedBoxHeightDp = windowedBoxWidthDp * 9f / 16f
        // True fullscreen (touch): sensor-landscape, surface fills the
        // screen and the panel hides; leaving restores unspecified.
        DisposableEffect(touchFullscreen) {
            if (isTouchUi) {
                activity?.requestedOrientation = if (touchFullscreen) {
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
            onDispose {
                if (isTouchUi) {
                    activity?.requestedOrientation =
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
        val touchWindowed = isTouchUi && !touchFullscreen && !tvBuild &&
            !postPlayRecommendationState.isVisible &&
            postPlayRecommendationPlayerWidth >= 0.999f
        // Confines full-screen popups (audio/subtitles/settings) to the video
        // box while windowed; plain fillMaxSize otherwise.
        val windowedOverlayBox = if (touchWindowed) {
            Modifier.align(Alignment.TopCenter)
                .width(windowedBoxWidthDp)
                .height(windowedBoxHeightDp)
                .clipToBounds()
        } else {
            Modifier.fillMaxSize()
        }
        // Bottom-section counterpart: popups opened from the panel below
        // the video box (sources/episodes) stay below the box while
        // windowed instead of sliding over the whole screen.
        val windowedBottomOverlayBox = if (touchWindowed) {
            Modifier.align(Alignment.TopStart)
                .padding(top = windowedBoxHeightDp)
                .fillMaxSize()
                .clipToBounds()
        } else {
            Modifier.fillMaxSize()
        }
        // Large settings panels (audio/subtitles/style) are far taller and
        // wider than the windowed video box on a phone: confining them to
        // it clips most controls off-screen. On touch they present
        // full-screen instead; the panels themselves scroll/adapt.
        val panelOverlayBox = if (isTouchUi) Modifier.fillMaxSize() else windowedOverlayBox
        val playerSurfaceModifier = if (touchWindowed) {
            Modifier.align(Alignment.TopCenter)
                .width(windowedBoxWidthDp)
                .height(windowedBoxHeightDp)
                .clip(playerSurfaceShape)
                .then(
                    if (transparentLetterbox) Modifier else Modifier.background(Color.Black)
                )
                .zIndex(0f)
        } else if (touchFullscreen && !postPlayRecommendationState.isVisible &&
            postPlayRecommendationPlayerWidth >= 0.999f) {
            // True fullscreen: surface fills the whole screen (no panel).
            Modifier.fillMaxSize()
                .clip(playerSurfaceShape)
                .then(
                    if (transparentLetterbox) Modifier else Modifier.background(Color.Black)
                )
                .zIndex(0f)
        } else {
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = postPlayRecommendationPlayerPadding, top = postPlayRecommendationPlayerPadding)
                .fillMaxWidth(postPlayRecommendationPlayerWidth)
                .aspectRatio(16f / 9f)
                .clip(playerSurfaceShape)
                .border(
                    BorderStroke(1.dp, Color.White.copy(alpha = postPlayRecommendationPlayerBorderAlpha)),
                    playerSurfaceShape
                )
                .then(
                    if (transparentLetterbox && playerSurfaceIsFullscreen) Modifier
                    else Modifier.background(Color.Black)
                )
                .zIndex(
                    if (postPlayRecommendationState.isVisible || postPlayRecommendationPlayerWidth < 0.999f) {
                        2.2f
                    } else {
                        0f
                    }
                )
        }

        if (!exitDispatched &&
            !postPlayRecommendationState.isTrailerPlaying &&
            (!postPlayRecommendationState.isVisible || !postPlayRecommendationState.hasAutoPlayedTrailer)
        ) {
            LaunchedEffect(postPlayRecommendationState.isVisible) {
                val playerView = viewModel.controller.exoPlayerView
                val vis = if (postPlayRecommendationState.isVisible) {
                    android.view.View.GONE
                } else {
                    android.view.View.VISIBLE
                }
                playerView?.subtitleView?.visibility = vis
                playerView?.setAssOverlayVisibility(vis)
            }

            Box(modifier = playerSurfaceModifier) {
                val previewConfiguredSubtitlePosition = uiState.showSubtitleOverlay || uiState.showSubtitleStylePanel
                val subtitleCueState by viewModel.controller.subtitleCueTracker.state.collectAsState()
                val prescannedSubtitleTexts by viewModel.controller.subtitleCueTracker.prescannedTexts.collectAsState()
                val renderedSubtitleStyle = uiState.effectiveSubtitleStyle
                val styledSubtitleTypeface = rememberSubtitleTypeface(renderedSubtitleStyle.fontId)
                val measuredSubtitleTextMetrics = remember(
                    subtitleTextMetrics,
                    renderedSubtitleStyle.usesStyledRenderer,
                    styledSubtitleTypeface
                ) {
                    subtitleTextMetrics?.let { metrics ->
                        if (renderedSubtitleStyle.usesStyledRenderer) metrics.forStyledRenderer(styledSubtitleTypeface) else metrics
                    }
                }
                val subtitleWidthKey = listOf(uiState.selectedSubtitleTrackIndex, uiState.selectedAddonSubtitle, measuredSubtitleTextMetrics)
                var widestSubtitleBlockPx by remember(subtitleWidthKey) { mutableStateOf<Float?>(null) }
                val subtitleMeasurePaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
                LaunchedEffect(subtitleWidthKey, prescannedSubtitleTexts) {
                    val metrics = measuredSubtitleTextMetrics ?: return@LaunchedEffect
                    val texts = prescannedSubtitleTexts
                    val widest = withContext(Dispatchers.Default) {
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                        texts.maxOfOrNull { measureSubtitleBlockPx(paint, it, metrics) }
                    } ?: return@LaunchedEffect
                    widestSubtitleBlockPx = maxOf(widestSubtitleBlockPx ?: 0f, widest)
                }
                LaunchedEffect(subtitleWidthKey, subtitleCueState) {
                    val metrics = measuredSubtitleTextMetrics ?: return@LaunchedEffect
                    if (!subtitleCueState.visible) return@LaunchedEffect
                    val width = if (subtitleCueState.hasBitmap) {
                        Float.MAX_VALUE
                    } else {
                        measureSubtitleBlockPx(subtitleMeasurePaint, subtitleCueState.text, metrics)
                    }
                    widestSubtitleBlockPx = maxOf(widestSubtitleBlockPx ?: 0f, width)
                }
                val subtitleTitleMarginPx = with(LocalDensity.current) { SUBTITLE_TITLE_MARGIN.toPx() }
                val subtitleClearsControlsTitle = measuredSubtitleTextMetrics?.let {
                    subtitleClearsTitle(widestSubtitleBlockPx, it.centerXPx, controlsTitleRightPx, subtitleTitleMarginPx)
                } == true
                val effectiveControlsClearancePx = effectiveSubtitleControlsClearancePx(
                    fullClearancePx = subtitleControlsClearancePx,
                    progressBarClearancePx = progressBarSubtitleClearancePx,
                    clearsTitle = subtitleClearsControlsTitle
                )
                var heldControlsClearancePx by remember { mutableFloatStateOf(0f) }
                val controlsClearanceMeasured = playerControlsVisible && subtitleControlsClearancePx > 0f
                LaunchedEffect(controlsClearanceMeasured, effectiveControlsClearancePx) {
                    heldControlsClearancePx = if (controlsClearanceMeasured) {
                        maxOf(heldControlsClearancePx, effectiveControlsClearancePx)
                    } else {
                        0f
                    }
                }
                val targetSubtitleLiftPx = computeSubtitleLiftPx(
                    previewConfiguredPosition = previewConfiguredSubtitlePosition,
                    controlsVisible = controlsClearanceMeasured,
                    controlsClearancePx = maxOf(heldControlsClearancePx, effectiveControlsClearancePx),
                    fallbackControlsLiftPx = fallbackSubtitleLiftPx,
                    skipVisible = skipButtonActuallyVisible,
                    skipClearancePx = skipClearancePx,
                    postPlayVisible = postPlayOverlayMode != null,
                    postPlayClearancePx = postPlayClearancePx,
                    seekVisible = seekOverlayVisible,
                    seekClearancePx = seekClearancePx
                )
                var subtitleLiftPx by remember { mutableFloatStateOf(0f) }
                var pendingDropCueVersion by remember { mutableStateOf<Long?>(null) }
                var subtitleDropTimedOut by remember { mutableStateOf(false) }
                var controlsHideAnimationFinished by remember { mutableStateOf(false) }
                LaunchedEffect(playerControlsVisible) {
                    controlsHideAnimationFinished = false
                    if (!playerControlsVisible) {
                        delay(controlsFadeMs.toLong())
                        controlsHideAnimationFinished = true
                    }
                }
                val applySubtitleLiftImmediately = shouldApplySubtitleLiftImmediately(
                    isPlaying = uiState.isPlaying,
                    previewConfiguredPosition = previewConfiguredSubtitlePosition,
                    controlsVisible = playerControlsVisible || !controlsHideAnimationFinished
                )
                LaunchedEffect(
                    targetSubtitleLiftPx,
                    subtitleCueState,
                    applySubtitleLiftImmediately,
                    subtitleDropTimedOut
                ) {
                    val decision = nextSubtitleLift(
                        targetLiftPx = targetSubtitleLiftPx,
                        appliedLiftPx = subtitleLiftPx,
                        cueVersion = subtitleCueState.version,
                        cueVisible = subtitleCueState.visible,
                        applyImmediately = applySubtitleLiftImmediately,
                        pendingDropCueVersion = pendingDropCueVersion,
                        dropTimedOut = subtitleDropTimedOut
                    )
                    subtitleLiftPx = decision.appliedLiftPx
                    pendingDropCueVersion = decision.pendingDropCueVersion
                    if (decision.pendingDropCueVersion == null) subtitleDropTimedOut = false
                }
                LaunchedEffect(pendingDropCueVersion) {
                    if (pendingDropCueVersion != null) {
                        delay(SUBTITLE_LIFT_DROP_TIMEOUT_MS)
                        subtitleDropTimedOut = true
                    }
                }
                if (uiState.internalPlayerEngine == InternalPlayerEngine.MVP_PLAYER) {
                    MpvPlayerSurface(
                        viewModel = viewModel,
                        isPlaying = uiState.isPlaying,
                        isBuffering = uiState.isBuffering,
                        aspectMode = uiState.aspectMode,
                        subtitleStyle = uiState.effectiveSubtitleStyle,
                        assSubtitleStyle = uiState.effectiveAssSubtitleStyle,
                        subtitleLiftPx = subtitleLiftPx,
                        subtitleTrackKey = subtitleWidthKey.take(2),
                        onSubtitleTextMetricsChanged = { subtitleTextMetrics = it },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    viewModel.exoPlayer?.let { player ->
                        ExoPlayerSurface(
                            player = player,
                            controller = viewModel.controller,
                            isPlaying = uiState.isPlaying,
                            isBuffering = uiState.isBuffering,
                            aspectMode = uiState.aspectMode,
                            tunnelingEnabled = uiState.tunnelingEnabled,
                            tunneledSurfaceFill = uiState.tunneledSurfaceFill,
                            useLibass = uiState.useLibass,
                            libassRenderMode = uiState.libassRenderMode,
                            letterboxMaskEnabled = !(transparentLetterbox && playerSurfaceIsFullscreen),
                            subtitleStyle = uiState.effectiveSubtitleStyle,
                            assSubtitleStyle = uiState.effectiveAssSubtitleStyle,
                            subtitleLiftPx = subtitleLiftPx,
                            onBindSubtitleView = viewModel::bindExoSubtitleView,
                            onSubtitleTextMetricsChanged = { subtitleTextMetrics = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                if (!postPlayRecommendationState.isVisible) {
                    val styledSubtitleCues by viewModel.controller.styledSubtitles.cues.collectAsState()
                    val fallbackSubtitleTextSizePx = with(LocalDensity.current) {
                        val basePx = (SUBTITLE_BASE_TEXT_SP * renderedSubtitleStyle.size / 100f).sp.toPx()
                        // Mirror the native path's height scaling so the
                        // styled (MPV) cues match in windowed and
                        // fullscreen boxes.
                        val shortSideDp = minOf(
                            windowedConfig.screenWidthDp,
                            windowedConfig.screenHeightDp
                        ).toFloat()
                        val heightFactor = if (touchWindowed && shortSideDp > 0f) {
                            (windowedBoxHeightDp.value / shortSideDp).coerceIn(0.3f, 1f)
                        } else {
                            1f
                        }
                        basePx * heightFactor
                    }
                    StyledSubtitleOverlay(
                        cues = styledSubtitleCues,
                        style = renderedSubtitleStyle,
                        textSizePx = subtitleTextMetrics?.textSizePx ?: fallbackSubtitleTextSizePx,
                        liftPx = subtitleLiftPx,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (postPlayRecommendationState.canReturnToPlayer) {
                    PostPlayRecommendationPlayerWindow(
                        focusRequester = postPlayRecommendationPlayerWindowFocusRequester,
                        downFocusRequester = postPlayRecommendationFocusRequester,
                        onBack = handleBackPress,
                        onClick = {
                            returnToPlayerFromPostPlay()
                            if (!uiState.showControls) {
                                viewModel.onEvent(PlayerEvent.OnToggleControls)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        if (!exitDispatched) {
            PostPlayRecommendationOverlay(
                state = postPlayRecommendationState,
                currentTitle = uiState.contentName ?: uiState.title,
                showManualPlayOption = effectiveAutoplayEnabled,
                playFocusRequester = postPlayRecommendationFocusRequester,
                playerWindowFocusRequester = postPlayRecommendationPlayerWindowFocusRequester,
                onBack = handleBackPress,
                onForceExit = { exitPlayer() },
                onStopTrailer = viewModel::onPostPlayTrailerEnded,
                onPlay = { recommendation ->
                    if (!exitDispatched) {
                        exitDispatched = true
                        viewModel.stopAndRelease()
                        currentOnPlayRecommendation(recommendation, false)
                    }
                },
                onPlayManually = { recommendation ->
                    if (!exitDispatched) {
                        exitDispatched = true
                        viewModel.stopAndRelease()
                        currentOnPlayRecommendation(recommendation, true)
                    }
                },
                onOpenDetails = { recommendation ->
                    if (!exitDispatched) {
                        exitDispatched = true
                        viewModel.stopAndRelease()
                        currentOnOpenRecommendationDetails(recommendation)
                    }
                },
                onPlayTrailer = viewModel::playPostPlayTrailer,
                onTrailerEnded = viewModel::onPostPlayTrailerEnded,
                onPreviousRecommendation = viewModel::showPreviousPostPlayRecommendation,
                onNextRecommendation = viewModel::showNextPostPlayRecommendation,
                mdbListRatingOrder = postPlayRecommendationState.mdbListRatingOrder,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
            )
        }

        // TV: once this title has been playing, a reload (a skip into a part
        // that never arrives restarts the stream) shows only a spinner.
        val playingContent = listOf(uiState.currentVideoId, uiState.currentSeason, uiState.currentEpisode, uiState.title)
        var playedContent by remember { mutableStateOf<List<Any?>?>(null) }
        LaunchedEffect(playingContent, uiState.showLoadingOverlay, uiState.isPlaying) {
            if (!uiState.showLoadingOverlay && uiState.isPlaying) {
                delay(1_000)
                playedContent = playingContent
            }
        }
        val reloadingSameContent = tvBuild && playedContent == playingContent &&
            uiState.showLoadingOverlay && !uiState.showEpisodeAutoPlayLoadingOverlay
        if (reloadingSameContent && uiState.error == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
        }

        LoadingOverlay(
            // Windowed: the streams panel lives below the box, so the box
            // still shows its spinner/message while a source is searched,
            // picked, or the next episode prepares.
            visible = (uiState.showLoadingOverlay || uiState.showEpisodeAutoPlayLoadingOverlay) &&
                uiState.error == null &&
                // Fullscreen next-episode taps run a manual-selection
                // search that sets showEpisodeStreams=true while the
                // episodes panel itself stays closed — without this
                // exemption the overlay hid and the released surface
                // showed bare black for the whole search/prepare. When
                // the panel really is open it keeps its own loading UI.
                (!uiState.showEpisodeStreams || touchWindowed || !uiState.showEpisodesPanel) &&
                !reloadingSameContent &&
                !postPlayRecommendationState.isVisible,
            backdropUrl = uiState.backdrop,
            logoUrl = uiState.logo,
            title = uiState.title,
            message = if (uiState.isEpisodeAutoPlaySearching) {
                stringResource(R.string.stream_finding_source).takeIf { touchWindowed || touchFullscreen || uiState.showPlayerLoadingStatus }
            } else {
                // Windowed (half-screen) player: the "Preparing stream..."
                // message and spinner live inside the video box, not below it.
                uiState.loadingMessage.takeIf { touchWindowed || touchFullscreen || uiState.showPlayerLoadingStatus || uiState.isTorrentStream }
            },
            // Touch fullscreen follows the windowed (AniLife-style) progress
            // UI — spinner + status message — instead of a bare black
            // surface while the next episode's source is searched/prepared.
            // TV keeps the minimal overlay (setting-gated message only).
            spinner = touchWindowed || touchFullscreen,
            progress = uiState.loadingProgress.takeUnless { uiState.isEpisodeAutoPlaySearching },
            // While windowed the loading page stays inside the video box;
            // the panel below (incl. the Now playing row) remains visible.
            modifier = if (touchWindowed) {
                windowedOverlayBox.zIndex(2f)
            } else {
                Modifier.fillMaxSize().zIndex(2f)
            }
        )

        if (uiState.playbackIssueReportsEnabled &&
            uiState.showLoadingOverlay &&
            uiState.error == null &&
            uiState.loadingIssueReportVisible &&
            !postPlayRecommendationState.isVisible
        ) {
            LoadingIssueReportAction(
                elapsedMs = uiState.loadingIssueElapsedMs,
                reportStatus = uiState.playbackIssueReportStatus,
                reportId = uiState.playbackIssueReportId,
                reportError = uiState.playbackIssueReportError,
                onReport = { viewModel.onEvent(PlayerEvent.OnReportPlaybackIssue) },
                modifier = if (touchWindowed) {
                    Modifier.align(Alignment.TopCenter)
                        .padding(top = windowedBoxHeightDp - 64.dp)
                        .zIndex(2.4f)
                } else {
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 72.dp)
                        .zIndex(2.4f)
                }
            )
        }

        if (useCustomPlayer) {
            // AniLife-style windowed player (phones/tablets, portrait AND
            // landscape): touch chrome confined to the 16:9 video box at the
            // top, detail/episodes panel laid out below it in normal flow
            // (always visible, independently scrollable). TV: full-screen only.
            LaunchedEffect(Unit) { viewModel.loadEpisodes() }
            CompositionLocalProvider(
                com.nuvio.tv.ui.mobile.LocalPlayerControlsScale provides
                    uiState.playerControlsScale.coerceIn(0.7f, 2.0f)
            ) {
            TouchPlayerControls(
                viewModel = viewModel,
                onExit = { exitPlayer() },
                offlineStallVisible = showOfflineStallDialog,
                tvRootFocusRequester = tvControlsFocusRequester,
                tvChrome = tvChrome,
                tvOverlayUp = shouldConfirmNextEpisodeOnEnd || postPlayRecommendationState.isVisible ||
                    uiState.postPlayMode is PostPlayMode.StillWatching || showOfflineStallDialog ||
                    uiState.showStreamInfoOverlay,
                windowed = touchWindowed,
                isFullscreen = touchFullscreen,
                onToggleFullscreen = { touchFullscreen = !touchFullscreen },
                modifier = if (touchWindowed) {
                    Modifier.align(Alignment.TopCenter)
                        .width(windowedBoxWidthDp)
                        .height(windowedBoxHeightDp)
                        .clipToBounds()
                } else {
                    Modifier.fillMaxSize()
                }
            )
            }
            if (touchWindowed && uiState.error == null) {
                Column(
                    Modifier.align(Alignment.TopStart)
                        .padding(top = windowedBoxHeightDp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    PortraitPlayerPanel(
                        state = uiState,
                        send = { ev -> viewModel.onEvent(ev) },
                        onEpisodeClick = { video -> viewModel.playEpisodeFromPanel(video) },
                        recommendations = panelRecommendations,
                        onRecommendationClick = { rec -> onPlayRecommendation(rec, false) }
                    )
                    Spacer(Modifier.height(32.dp))
                }
            }
        }

        PauseOverlay(
            visible = !com.nuvio.tv.ui.mobile.isTouchDevice() && !tvBuild && uiState.showPauseOverlay && uiState.error == null &&
                !uiState.showLoadingOverlay && !postPlayRecommendationState.isVisible,
            onClose = { viewModel.onEvent(PlayerEvent.OnDismissPauseOverlay) },
            title = uiState.title,
            logo = uiState.logo,
            episodeTitle = uiState.currentEpisodeTitle,
            season = uiState.currentSeason,
            episode = uiState.currentEpisode,
            year = uiState.releaseYear,
            type = uiState.contentType,
            description = uiState.description,
            cast = uiState.castMembers,
            showClock = !uiState.isLive,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2.5f)
                .then(playerControlsDim)
        )

        StreamInfoOverlay(
            visible = uiState.showStreamInfoOverlay && uiState.error == null &&
                !uiState.showLoadingOverlay && !postPlayRecommendationState.isVisible,
            onClose = dismissStreamInfoOverlay,
            data = uiState.streamInfoData,
            hudEnabled = uiState.playerStatsHudEnabled,
            hudButtonShown = uiState.playerStatsHudButtonAvailable,
            onToggleHud = { viewModel.onEvent(PlayerEvent.OnTogglePlayerStatsHud) },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(2.6f)
                .then(playerControlsDim)
        )

        if (uiState.playerStatsHudEnabled && uiState.playerStatsHudButtonAvailable && uiState.error == null) {
            PlayerDebugStatsOverlay(
                viewModel = viewModel,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = NuvioTheme.spacing.xl, top = NuvioTheme.spacing.xl)
                    .zIndex(2.75f)
                    .then(playerControlsDim)
            )
        }

        // Torrent stats overlay (top-right corner)
        TorrentOverlay(
            visible = uiState.isTorrentStream && uiState.showTorrentStats &&
                !uiState.hideTorrentStats && uiState.error == null && !postPlayRecommendationState.isVisible,
            downloadSpeed = uiState.torrentDownloadSpeed,
            uploadSpeed = uiState.torrentUploadSpeed,
            peers = uiState.torrentPeers,
            seeds = uiState.torrentSeeds,
            totalProgress = uiState.torrentTotalProgress,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg)
                .zIndex(2.7f)
                .then(playerControlsDim)
        )

        // Buffering indicator — isolated in its own composable scope so that
        // isBuffering state changes only recompose this small subtree instead
        // of the entire PlayerScreen.
        PlayerBufferingIndicator(
            isBuffering = uiState.isBuffering && !postPlayRecommendationState.isVisible,
            // TV: a skip into a part still loading shows the spinner at once.
            suppressForSeek = uiState.isSeekBuffering && !tvBuild,
            showLoadingOverlay = uiState.showLoadingOverlay,
            isTorrentStream = uiState.isTorrentStream,
            torrentBufferingMessage = uiState.torrentBufferingMessage,
            torrentBufferingProgress = uiState.torrentBufferingProgress,
            // Buffering spinner stays inside the video box while windowed.
            modifier = if (touchWindowed) windowedOverlayBox.then(playerControlsDim) else playerControlsDim
        )

        // Error state
        if (uiState.error != null) {
            ErrorOverlay(
                message = uiState.error!!,
                offline = !isNetworkOnline,
                showPlayWithoutAudioAction = uiState.canPlayWithoutAudio,
                onPlayWithoutAudio = { viewModel.onEvent(PlayerEvent.OnPlayWithoutAudio) },
                showSwitchToMpvAction = uiState.showSwitchToMpvErrorAction &&
                    uiState.internalPlayerEngine != InternalPlayerEngine.MVP_PLAYER,
                onSwitchToMpv = { viewModel.onEvent(PlayerEvent.OnSwitchToMpvPlayer) },
                showReportAction = uiState.playbackIssueReportsEnabled,
                reportStatus = uiState.playbackIssueReportStatus,
                reportId = uiState.playbackIssueReportId,
                reportError = uiState.playbackIssueReportError,
                onReport = { viewModel.onEvent(PlayerEvent.OnReportPlaybackIssue) },
                onBack = exitPlayerFromError
            )
        } else if (showOfflineStallDialog) {
            ErrorOverlay(
                message = "",
                offline = true,
                showReportAction = false,
                reportStatus = PlaybackIssueReportStatus.Idle,
                reportId = null,
                reportError = null,
                onReport = {},
                onBack = exitPlayerFromError
            )
        }

        val endPromptEpisode = nextEpisodeForEndPrompt.takeIf { shouldConfirmNextEpisodeOnEnd }
        if (endPromptEpisode != null) {
            NextEpisodeEndPromptOverlay(
                nextEpisode = endPromptEpisode,
                onContinue = continueToNextEpisodeFromEndPrompt,
                onReturnToDetails = returnToDetailsFromEndPrompt,
                modifier = playerControlsDim
            )
        }

        // Skip sits on the right, and steps aside to the left while the next-episode card is there.
        val skipOnRight = cinemaStyle && uiState.postPlayMode !is PostPlayMode.AutoPlay
        val skipButtonBottomPadding by animateDpAsState(
            targetValue = when {
                !uiState.showControls -> if (cinemaStyle) 55.dp else 30.dp
                cinemaStyle -> CinemaPillLift
                else -> 122.dp
            },
            animationSpec = tween(durationMillis = NuvioMotion.tokens.durations.fast),
            label = "skipButtonBottomPadding"
        )

        // Skip Intro button (bottom-left, lifted when controls are visible)
        val skipIntroCanFocus = isSkipIntroCanFocus(
            subtitleOverlayVisible = uiState.showSubtitleOverlay,
        )
        SkipIntroButton(
            interval = if (com.nuvio.tv.ui.mobile.isTouchDevice() || tvBuild || uiState.showPauseOverlay || uiState.showLoadingOverlay || postPlayRecommendationState.isVisible ||
                // Cinema menus open where the pill is.
                cinemaStyle && (uiState.showMoreDialog || uiState.showAudioOverlay || uiState.showSubtitleOverlay)
            ) {
                null
            } else {
                uiState.activeSkipInterval
            },
            dismissed = uiState.skipIntervalDismissed,
            targetsPostCredits = uiState.activeSkipTargetsPostCredits,
            controlsVisible = uiState.showControls,
            // Autoplay next-episode card owns focus; subtitle menu must keep D-pad focus (#2874).
            suppressFocus = (uiState.postPlayMode is PostPlayMode.AutoPlay &&
                postPlayRecommendationState.recommendation == null) || !skipIntroCanFocus,
            canFocus = skipIntroCanFocus,
            onSkip = {
                if (uiState.showControls) {
                    runCatching { playPauseFocusRequester.requestFocus() }
                }
                viewModel.onEvent(PlayerEvent.OnSkipIntro)
            },
            onDismiss = { viewModel.onEvent(PlayerEvent.OnDismissSkipIntro) },
            onVisibilityChanged = { skipButtonActuallyVisible = it },
            onFocused = { viewModel.scheduleHideControls() },
            focusRequester = skipIntroFocusRequester,
            downFocusRequester = if (uiState.showControls) progressBarFocusRequester else null,
            upFocusRequester = if (uiState.showSubtitleDelayOverlay || uiState.showSubtitleTimingDialog) {
                if (subtitleDelayFocusTarget == SubtitleDelayFocusTarget.RESET) {
                    subtitleDelayResetFocusRequester
                } else {
                    subtitleDelaySyncLineFocusRequester
                }
            } else {
                null
            },
            rightFocusRequester = if (uiState.postPlayMode is PostPlayMode.AutoPlay) nextEpisodeFocusRequester else null,
            onHideControls = {
                if (uiState.showControls) viewModel.hideControls()
                else viewModel.onEvent(PlayerEvent.OnToggleControls)
            },
            modifier = Modifier
                .align(if (skipOnRight) Alignment.BottomEnd else Alignment.BottomStart)
                .padding(horizontal = if (cinemaStyle) CinemaTokens.SideMargin else NuvioTheme.spacing.xxl)
                .padding(bottom = skipButtonBottomPadding)
                .zIndex(2.1f)
                .then(playerControlsDim)
                .reportSubtitleClearance(subtitleClearanceGapPx) { skipClearancePx = it }
        )
        // Next-episode tab where the skip pill sits: from 90% of the episode,
        // visible for the first 5 seconds, then only with the control panel.
        val nextEpisodeTabTimeline = viewModel.playbackTimeline.value
        val nextEpisodeTabReached = !com.nuvio.tv.ui.mobile.isTouchDevice() && !tvBuild &&
            uiState.nextEpisode?.hasAired == true &&
            uiState.postPlayMode == null &&
            !uiState.playbackEnded &&
            !uiState.showPauseOverlay &&
            !uiState.showLoadingOverlay &&
            !postPlayRecommendationState.isVisible &&
            !(cinemaStyle && (uiState.showMoreDialog || uiState.showAudioOverlay || uiState.showSubtitleOverlay)) &&
            nextEpisodeTabTimeline.duration > 0L &&
            nextEpisodeTabTimeline.currentPosition * 10L >= nextEpisodeTabTimeline.duration * 9L
        NextEpisodeTabButton(
            visible = nextEpisodeTabReached,
            controlsVisible = uiState.showControls,
            episodeKey = uiState.nextEpisode?.videoId ?: uiState.currentVideoId,
            suppressFocus = uiState.postPlayMode is PostPlayMode.AutoPlay,
            onClick = { viewModel.onEvent(PlayerEvent.OnPlayNextEpisode) },
            modifier = Modifier
                .align(if (skipOnRight) Alignment.BottomEnd else Alignment.BottomStart)
                .padding(horizontal = if (cinemaStyle) CinemaTokens.SideMargin else NuvioTheme.spacing.xxl)
                .padding(bottom = skipButtonBottomPadding + if (skipButtonActuallyVisible) 64.dp else 0.dp)
                .zIndex(2.1f)
                .then(playerControlsDim)
        )
        PostPlayOverlay(
            mode = postPlayOverlayMode,
            // TV: the next-episode card takes the remote whenever the TV controls are away.
            controlsVisible = if (tvBuild) tvChrome.shown else uiState.showControls,
            blurUnwatchedEpisodes = uiState.blurUnwatchedEpisodes,
            nextEpisodeFocusRequester = nextEpisodeFocusRequester,
            progressBarFocusRequester = if (uiState.showControls && !tvBuild) progressBarFocusRequester else null,
            leftFocusRequester = if (skipButtonActuallyVisible) skipIntroFocusRequester else null,
            onPlayNext = { viewModel.onEvent(PlayerEvent.OnPlayNextEpisode) },
            onContinueStillWatching = { viewModel.onEvent(PlayerEvent.OnStillWatchingContinue) },
            onDismissStillWatching = { viewModel.onEvent(PlayerEvent.OnDismissStillWatchingPrompt) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = if (cinemaStyle) CinemaTokens.SideMargin else 26.dp,
                    bottom = when {
                        !uiState.showControls -> 30.dp
                        cinemaStyle -> CinemaPillLift
                        else -> 122.dp
                    }
                )
                .zIndex(2.1f)
                .then(playerControlsDim)
                .reportSubtitleClearance(subtitleClearanceGapPx) { postPlayClearancePx = it },
        )

        // Parental guide overlay (shows when video first starts playing)
        ParentalGuideOverlay(
            warnings = uiState.parentalWarnings,
            isVisible = uiState.showParentalGuide,
            onAnimationComplete = {
                viewModel.onEvent(PlayerEvent.OnParentalGuideHide)
            },
            modifier = Modifier
                .align(Alignment.TopStart)
                .then(playerControlsDim)
        )

        DisplayModeOverlay(
            info = uiState.displayModeInfo,
            isVisible = uiState.showDisplayModeInfo,
            onAnimationComplete = {
                viewModel.onEvent(PlayerEvent.OnHideDisplayModeInfo)
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .zIndex(2.2f)
                .then(playerControlsDim)
        )

        val showClockOverlay = uiState.showControls &&
            uiState.osdClockEnabled &&
            !isTouchUi && !tvBuild &&
            uiState.error == null &&
            !uiState.showLoadingOverlay &&
            !uiState.showPauseOverlay &&
            !uiState.showEpisodesPanel &&
            !uiState.showSourcesPanel && !uiState.showChaptersPanel &&
            !uiState.showPartyPanel &&
            !uiState.showAudioOverlay &&
            !uiState.showSubtitleOverlay &&
            !uiState.showSubtitleStylePanel &&
            !(uiState.showSpeedDialog || uiState.showDiscTitlesDialog) &&
            !uiState.showMoreDialog &&
            !uiState.showDisplayModeInfo &&
            !postPlayRecommendationState.isVisible

        AnimatedVisibility(
            visible = showClockOverlay,
            enter = fadeIn(animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 28.dp, top = NuvioTheme.spacing.xl)
                .zIndex(2.15f)
                .then(playerControlsDim)
        ) {
            PlayerClockOverlayHost(
                viewModel = viewModel,
                playbackSpeed = uiState.playbackSpeed
            )
        }

        // Controls overlay
        AnimatedVisibility(
            visible = playerControlsVisible && !com.nuvio.tv.ui.mobile.isTouchDevice() && !tvBuild,
            enter = fadeIn(animationSpec = controlsFade),
            exit = fadeOut(animationSpec = controlsFade),
            modifier = playerControlsDim
        ) {
            val context = LocalContext.current
            PlayerControlsOverlay(
                onResumeTitle = { progress ->
                    viewModel.stopAndRelease()
                    onResumeTitle(progress)
                },
                uiState = uiState,
                playerBadges = playerBadges,
                viewModel = viewModel,
                subtitleReportingActive = playerControlsVisible,
                onSubtitleClearanceChanged = {
                    if (latestPlayerControlsVisible) subtitleControlsClearancePx = it
                },
                onSubtitleTitleBoundsChanged = { progressBarClearance, titleRight ->
                    if (latestPlayerControlsVisible) {
                        progressBarSubtitleClearancePx = progressBarClearance
                        controlsTitleRightPx = titleRight
                    }
                },
                playPauseFocusRequester = playPauseFocusRequester,
                progressBarFocusRequester = progressBarFocusRequester,
                streamInfoFocusRequester = streamInfoFocusRequester,
                reportCodeVisible = reportCodeVisible,
                progressBarUpFocusRequester = when {
                    skipButtonActuallyVisible -> skipIntroFocusRequester
                    uiState.postPlayMode is PostPlayMode.AutoPlay -> nextEpisodeFocusRequester
                    else -> null
                },
                onPlayPause = { viewModel.onEvent(PlayerEvent.OnPlayPause) },
                onPlayNextEpisode = { viewModel.onEvent(PlayerEvent.OnPlayNextEpisode) },
                onSeekForward = { viewModel.onEvent(PlayerEvent.OnSeekForward) },
                onSeekBackward = { viewModel.onEvent(PlayerEvent.OnSeekBackward) },
                onSeekTo = { viewModel.onEvent(PlayerEvent.OnSeekTo(it)) },
                onShowChaptersPanel = { viewModel.onEvent(PlayerEvent.OnShowChaptersPanel) },
                onShowEpisodesPanel = { viewModel.onEvent(PlayerEvent.OnShowEpisodesPanel) },
                onShowSourcesPanel = { viewModel.onEvent(PlayerEvent.OnShowSourcesPanel) },
                onShowPartyPanel = if (partyAvailable && viewModel.canUseParty) {
                    { viewModel.onEvent(PlayerEvent.OnShowPartyPanel) }
                } else {
                    null
                },
                partyActive = partyState.party != null,
                onShowAudioDialog = { viewModel.onEvent(PlayerEvent.OnShowAudioOverlay) },
                onShowSubtitleDialog = { viewModel.onEvent(PlayerEvent.OnShowSubtitleOverlay) },
                onToggleSubtitles = { viewModel.onEvent(PlayerEvent.OnToggleSubtitles) },
                onShowSpeedDialog = { viewModel.onEvent(PlayerEvent.OnShowSpeedDialog) },
                onShowDiscTitles = { viewModel.onEvent(PlayerEvent.OnShowDiscTitles) },
                onToggleAspectRatio = {
                    Log.d("PlayerScreen", "onToggleAspectRatio called - dispatching event")
                    viewModel.onEvent(PlayerEvent.OnToggleAspectRatio)
                },
                onSwitchPlayerEngine = { viewModel.onEvent(PlayerEvent.OnSwitchInternalPlayerEngine) },
                onReportPlaybackIssue = { viewModel.onEvent(PlayerEvent.OnReportPlaybackIssue) },
                onToggleMoreActions = {
                    if (uiState.showMoreDialog) {
                        viewModel.onEvent(PlayerEvent.OnDismissMoreDialog)
                    } else {
                        viewModel.onEvent(PlayerEvent.OnShowMoreDialog)
                    }
                },
                onOpenInExternalPlayer = {
                    if (!externalHandoffInProgress) {
                        externalHandoffInProgress = true
                        val timeline = viewModel.playbackTimeline.value
                        val completed = !timeline.isLive &&
                            timeline.duration > 0L &&
                            (timeline.currentPosition.toFloat() / timeline.duration.toFloat()) >= WatchProgress.COMPLETED_THRESHOLD
                        viewModel.launchInExternalPlayer(context, timeline.currentPosition) { launched ->
                            externalHandoffInProgress = false
                            if (launched && !exitDispatched) {
                                exitDispatched = true
                                val (focusSeason, focusEpisode) = uiState.returnFocusSeasonEpisode(completed)
                                currentOnBackPress(
                                    uiState.currentVideoId,
                                    focusSeason,
                                    focusEpisode,
                                    autoPlayEnabledForBack,
                                    completed
                                )
                            }
                        }
                    }
                }.takeUnless { uiState.isServerStream },
                onShowStreamInfo = {
                    restoreStreamInfoFocus = true
                    viewModel.onEvent(PlayerEvent.OnShowStreamInfo)
                },
                onResetHideTimer = {
                    viewModel.scheduleHideControls()
                    viewModel.onUserInteraction()
                },
                onHideControls = { viewModel.hideControls() },
                onBack = { exitPlayer() },
                skipButtonVisible = skipButtonActuallyVisible
            )
        }

        // Aspect ratio indicator (floating pill)
        AnimatedVisibility(
            visible = uiState.showAspectRatioIndicator,
            enter = fadeIn(animationSpec = tween(200)),
            exit = fadeOut(animationSpec = tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 80.dp)
                .then(playerControlsDim)
        ) {
            AspectRatioIndicator(text = uiState.aspectRatioIndicatorText)
        }

        AnimatedVisibility(
            visible = uiState.showStreamSourceIndicator,
            enter = fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
            exit = fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 128.dp)
                .then(playerControlsDim)
        ) {
            StreamSourceIndicator(text = uiState.streamSourceIndicatorText)
        }

        partyState.party?.let { party ->
            val waitingNames = if (partyPlayback?.paused == true && partyPlayback?.waiting == true) {
                PartySync.waitingMemberIds(party, emptySet())
                    .filter { it != party.memberId }
                    .mapNotNull { id -> party.member(id)?.displayName }
            } else {
                emptyList()
            }
            val noticeText = partyNotice?.let { notice -> partyNoticeText(notice) }
            val partyPausedBehind = uiState.partyBehind && !uiState.isPlaying && !uiState.isBuffering
            PartyStatusPill(
                visible = (uiState.showControls || waitingNames.isNotEmpty() || !party.connected || noticeText != null || partyPausedBehind) &&
                    !uiState.showPartyPanel && uiState.error == null,
                members = party.members,
                message = when {
                    !party.connected -> stringResource(R.string.party_reconnecting)
                    waitingNames.isNotEmpty() -> stringResource(R.string.party_waiting_for, waitingNames.joinToString())
                    partyPlayback?.waiting == true -> stringResource(R.string.party_waiting)
                    noticeText != null -> noticeText
                    partyPausedBehind -> stringResource(R.string.party_paused_for_you)
                    uiState.partyBehind -> uiState.partyBehindMs?.let { stringResource(R.string.party_behind, formatPlaybackTime(it)) }
                    else -> null
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 28.dp)
                    .then(playerControlsDim)
            )
        }

        AnimatedVisibility(
            visible = uiState.showPlayerEngineSwitchInfo && uiState.error == null,
            enter = fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
            exit = fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
            modifier = Modifier
                .align(Alignment.Center)
                .zIndex(2.35f)
                .then(playerControlsDim)
        ) {
            PlayerEngineSwitchIndicator(
                title = stringResource(R.string.player_engine_switching_title),
                message = uiState.playerEngineSwitchInfoText
            )
        }

        // Seek-only overlay (progress bar + time) when controls are hidden
        AnimatedVisibility(
            visible = uiState.showSubtitleDelayOverlay &&
                !uiState.showControls &&
                uiState.error == null &&
                !uiState.showLoadingOverlay &&
                !uiState.showPauseOverlay &&
                !uiState.showSubtitleStylePanel &&
                !uiState.showEpisodesPanel &&
                !uiState.showSourcesPanel && !uiState.showChaptersPanel &&
                !uiState.showPartyPanel &&
                !uiState.showAudioOverlay &&
                !uiState.showSubtitleOverlay &&
                !uiState.showSubtitleTimingDialog &&
                !(uiState.showSpeedDialog || uiState.showDiscTitlesDialog),
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 44.dp)
                .zIndex(2.3f)
                .then(playerControlsDim)
        ) {
            SubtitleDelayOverlay(
                subtitleDelayMs = uiState.subtitleDelayMs,
                isResetButtonFocused = subtitleDelayFocusTarget == SubtitleDelayFocusTarget.RESET,
                isSyncLineButtonFocused = subtitleDelayFocusTarget == SubtitleDelayFocusTarget.SYNC_LINE,
                isSliderFocused = subtitleDelayFocusTarget == SubtitleDelayFocusTarget.SLIDER,
                resetFocusRequester = subtitleDelayResetFocusRequester,
                syncLineFocusRequester = subtitleDelaySyncLineFocusRequester,
                onResetFocused = { subtitleDelayFocusTarget = SubtitleDelayFocusTarget.RESET },
                onSyncLineFocused = { subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SYNC_LINE },
                onDelayChange = { targetMs ->
                    viewModel.onEvent(PlayerEvent.OnAdjustSubtitleDelay(targetMs - uiState.subtitleDelayMs))
                },
                onResetDelay = {
                    viewModel.onEvent(PlayerEvent.OnResetSubtitleDelay())
                    subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SLIDER
                },
                onOpenSyncByLine = {
                    subtitleDelayFocusTarget = SubtitleDelayFocusTarget.SLIDER
                    // Card onClick already runs on confirm KEY_UP — no trailing release
                    // to swallow. KEY_DOWN open (SYNC_LINE branch above) sets the flag.
                    viewModel.onEvent(PlayerEvent.OnShowSubtitleTimingDialog)
                }
            )
        }

        AnimatedVisibility(
            visible = seekOverlayVisible && !com.nuvio.tv.ui.mobile.isTouchDevice() && !tvBuild,
            enter = fadeIn(animationSpec = tween(150)),
            exit = fadeOut(animationSpec = tween(150)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .reportSubtitleClearance(subtitleClearanceGapPx) { seekClearancePx = it }
                .then(playerControlsDim)
        ) {
            if (cinemaStyle) {
                CinemaSeekTimeline(viewModel, uiState.chapters, uiState.showChapterTitle)
            } else {
                SeekOverlayHost(
                    viewModel = viewModel,
                    chapters = uiState.chapters,
                    showChapterTitle = uiState.showChapterTitle
                )
            }
        }

        // Chapters side panel (slides in from right, over a scrim)
        AnimatedVisibility(
            visible = uiState.showChaptersPanel && uiState.chapters.isNotEmpty() && uiState.error == null,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120))
        ) {
            Box(
                modifier = panelOverlayBox
                    .background(Color.Black.copy(alpha = 0.45f))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { viewModel.onEvent(PlayerEvent.OnDismissChaptersPanel) })
                    }
            )
        }
        AnimatedVisibility(
            visible = uiState.showChaptersPanel && uiState.chapters.isNotEmpty() && uiState.error == null,
            enter = slideInHorizontally(animationSpec = tween(220), initialOffsetX = { it.towardEnd(isRtl) }),
            exit = slideOutHorizontally(animationSpec = tween(220), targetOffsetX = { it.towardEnd(isRtl) }),
            modifier = playerControlsDim
        ) {
            val chaptersTimeline by viewModel.playbackTimeline.collectAsState()
            Box(modifier = panelOverlayBox) {
                ChaptersSidePanel(
                    chapters = uiState.chapters,
                    positionMs = chaptersTimeline.currentPosition,
                    durationMs = chaptersTimeline.duration,
                    focusRequester = chaptersFocusRequester,
                    onChapterSelected = { viewModel.onEvent(PlayerEvent.OnSelectChapter(it)) },
                    onClose = { viewModel.onEvent(PlayerEvent.OnDismissChaptersPanel) },
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }

        // Keep the focus hierarchy inside the sheet while it rises over playback.
        val sheetEnter = if (cinemaStyle) {
            fadeIn(CinemaTokens.menuOpen) + slideInHorizontally(
                tween(220, easing = CinemaTokens.easeOut)
            ) { (it / 12).towardEnd(isRtl) }
        } else slideInHorizontally(tween(220)) { it.towardEnd(isRtl) }
        val sheetExit = if (cinemaStyle) {
            fadeOut(CinemaTokens.menuClose) + slideOutHorizontally(
                tween(200, easing = CinemaTokens.easeIn)
            ) { (it / 12).towardEnd(isRtl) }
        } else slideOutHorizontally(tween(220)) { it.towardEnd(isRtl) }

        // Episodes/streams side panel (slides in from right)
        AnimatedVisibility(
            visible = uiState.showEpisodesPanel && uiState.error == null &&
                !uiState.showEpisodeAutoPlayLoadingOverlay,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120))
        ) {
            // Scrim (fades in/out, no slide)
            Box(
                modifier = windowedBottomOverlayBox
                    .background(Color.Black.copy(alpha = 0.45f))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { viewModel.onEvent(PlayerEvent.OnDismissEpisodesPanel) })
                    }
            )
        }

        // Panel itself (slides in from right)
        AnimatedVisibility(
            visible = uiState.showEpisodesPanel && uiState.error == null &&
                !uiState.showEpisodeAutoPlayLoadingOverlay,
            enter = sheetEnter,
            exit = sheetExit,
            modifier = playerControlsDim
        ) {
            Box(modifier = windowedBottomOverlayBox) {
                com.nuvio.tv.ui.components.CinemaMenuScroll {
                EpisodesSidePanel(
                    uiState = uiState,
                    episodesFocusRequester = episodesFocusRequester,
                    streamsFocusRequester = streamsFocusRequester,
                    onClose = { viewModel.onEvent(PlayerEvent.OnDismissEpisodesPanel) },
                    onBackToEpisodes = { viewModel.onEvent(PlayerEvent.OnBackFromEpisodeStreams) },
                    onReloadEpisodeStreams = { viewModel.onEvent(PlayerEvent.OnReloadEpisodeStreams) },
                    onSeasonSelected = { viewModel.onEvent(PlayerEvent.OnEpisodeSeasonSelected(it)) },
                    onAddonFilterSelected = { viewModel.onEvent(PlayerEvent.OnEpisodeAddonFilterSelected(it)) },
                    onEpisodeSelected = { viewModel.onEvent(PlayerEvent.OnEpisodeSelected(it)) },
                    onEpisodeManualPlay = {
                        viewModel.onEvent(PlayerEvent.OnEpisodeSelected(it, manualSelection = true))
                    },
                    onStreamSelected = { viewModel.onEvent(PlayerEvent.OnEpisodeStreamSelected(it)) },
                    bottomAnchored = touchWindowed,
                    touchControls = useCustomPlayer,
                    modifier = if (touchWindowed) Modifier.align(Alignment.BottomCenter)
                        else Modifier.align(Alignment.CenterEnd)
                )
                }
            }
        }

        // Sources panel scrim
        AnimatedVisibility(
            visible = uiState.showSourcesPanel && uiState.error == null,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120))
) {
    Box(
        modifier = windowedBottomOverlayBox
                    .background(Color.Black.copy(alpha = 0.45f))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { viewModel.onEvent(PlayerEvent.OnDismissSourcesPanel) })
                    }
            )
        }

        // Sources panel (slides in from right)
        AnimatedVisibility(
            visible = uiState.showSourcesPanel && uiState.error == null,
            enter = sheetEnter,
            exit = sheetExit,
            modifier = playerControlsDim
        ) {
            Box(modifier = windowedBottomOverlayBox) {
                com.nuvio.tv.ui.components.CinemaMenuScroll {
                StreamSourcesSidePanel(
                    uiState = uiState,
                    currentFilename = viewModel.playerStreamFilename(),
                    streamsFocusRequester = sourceStreamsFocusRequester,
                    onClose = {
                        if (uiState.currentStreamUrl.isNullOrBlank()) {
                            exitPlayer()
                        } else {
                            viewModel.onEvent(PlayerEvent.OnDismissSourcesPanel)
                        }
                    },
                    onReload = { viewModel.onEvent(PlayerEvent.OnReloadSourceStreams) },
                    onAddonFilterSelected = { viewModel.onEvent(PlayerEvent.OnSourceAddonFilterSelected(it)) },
                    onStreamSelected = { viewModel.onEvent(PlayerEvent.OnSourceStreamSelected(it)) },
                    onExpandStreams = { viewModel.controller.expandSourceFilteredStreamsIfNeeded() },
                    onPlayNextBestSource = { viewModel.onEvent(PlayerEvent.OnForgetRememberedStream) },
                    modifier = if (touchWindowed) Modifier.align(Alignment.BottomEnd)
                        else Modifier.align(Alignment.CenterEnd)
                )
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.showPartyPanel && uiState.error == null,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120))
        ) {
            Box(
                modifier = panelOverlayBox
                    .background(Color.Black.copy(alpha = 0.45f))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { viewModel.onEvent(PlayerEvent.OnDismissPartyPanel) })
                    }
            )
        }

        AnimatedVisibility(
            visible = uiState.showPartyPanel && uiState.error == null,
            enter = slideInHorizontally(
                animationSpec = tween(220),
                initialOffsetX = { it.towardEnd(isRtl) }
            ),
            exit = slideOutHorizontally(
                animationSpec = tween(220),
                targetOffsetX = { it.towardEnd(isRtl) }
            ),
            modifier = playerControlsDim
        ) {
            Box(modifier = panelOverlayBox) {
                PartyPanel(
                    state = partyState,
                    profile = partyProfile,
                    playerMedia = viewModel.partyMedia,
                    isSupported = partyAvailable,
                    canStart = partyCanUse,
                    canShareStream = viewModel.currentPartyStream() != null,
                    onStart = { viewModel.startParty() },
                    onSwitchParty = { viewModel.switchParty() },
                    onWatchWithParty = {
                        partyState.party?.media?.let { media ->
                            viewModel.onEvent(PlayerEvent.OnDismissPartyPanel)
                            viewModel.stopAndRelease()
                            onOpenPartyMedia(media)
                        }
                    },
                    onLeave = {
                        viewModel.onEvent(PlayerEvent.OnDismissPartyPanel)
                        viewModel.party.leave()
                    },
                    onEnd = {
                        viewModel.onEvent(PlayerEvent.OnDismissPartyPanel)
                        viewModel.party.end()
                    },
                    onRemove = { member -> viewModel.party.removeMember(member.id) },
                    onHostOnlyChange = { enabled -> viewModel.party.setHostOnly(enabled) },
                    onSharingChange = { enabled -> viewModel.party.setSharing(enabled) },
                    behindMs = if (uiState.partyBehind) uiState.partyBehindMs ?: 0L else null,
                    onCatchUp = {
                        viewModel.catchUpParty()
                        viewModel.onEvent(PlayerEvent.OnDismissPartyPanel)
                    },
                    onClose = { viewModel.onEvent(PlayerEvent.OnDismissPartyPanel) },
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }
        }

        // Subtitle style panel scrim
        AnimatedVisibility(
            visible = uiState.showSubtitleStylePanel && uiState.error == null,
            enter = fadeIn(animationSpec = tween(120)),
            exit = fadeOut(animationSpec = tween(120))
        ) {
            Box(
                modifier = panelOverlayBox
                    .background(Color.Black.copy(alpha = 0.35f))
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { viewModel.onEvent(PlayerEvent.OnDismissSubtitleStylePanel) })
                    }
            )
        }

        // Subtitle style panel
        AnimatedVisibility(
            visible = uiState.showSubtitleStylePanel && uiState.error == null,
            enter = slideInVertically(
                animationSpec = tween(220),
                initialOffsetY = { -it }
            ),
            exit = slideOutVertically(
                animationSpec = tween(220),
                targetOffsetY = { -it }
            ),
            modifier = playerControlsDim
        ) {
            Box(
                modifier = panelOverlayBox
            ) {
                val isUsingMpv = uiState.internalPlayerEngine == InternalPlayerEngine.MVP_PLAYER
                val supportsAssStyleCustomization = uiState.isAssSubtitleSelected && isUsingMpv
                val isAssStyleRestricted = uiState.isAssSubtitleStyleActive &&
                    !(supportsAssStyleCustomization && uiState.editableSubtitleStyle.customizeAss)

                SubtitleStyleSidePanel(
                    subtitleStyle = uiState.editableSubtitleStyle,
                    isEditingHdrStyle = uiState.isEditingHdrSubtitleStyle,
                    onEvent = { event ->
                        val allowed = !isAssStyleRestricted ||
                            event is PlayerEvent.OnSetSubtitleSize ||
                            (supportsAssStyleCustomization && event is PlayerEvent.OnSetSubtitleCustomizeAss)
                        if (allowed) viewModel.onEvent(event)
                    },
                    isStyleDisabledByLibass = isAssStyleRestricted,
                    supportsAssStyleCustomization = supportsAssStyleCustomization,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                )
            }
        }

        // Audio track dialog
        if (cinemaStyle) {
            val menuPlacement = panelOverlayBox
                .zIndex(2.6f)
                .then(playerControlsDim)
            CinemaAudioMenu(uiState, { viewModel.onEvent(it) }, menuPlacement)
            CinemaSubtitleMenu(uiState, { viewModel.onEvent(it) }, menuPlacement)
        } else {
            AudioSelectionOverlay(
                visible = uiState.showAudioOverlay,
                tracks = uiState.serverAudioTracks.ifEmpty { uiState.audioTracks },
                selectedIndex = uiState.serverAudioTracks.firstOrNull { it.isSelected }?.index ?: uiState.selectedAudioTrackIndex,
                audioDelayMs = uiState.audioDelayMs,
                audioAmplificationDb = uiState.audioAmplificationDb,
                isAmplificationAvailable = uiState.isAudioAmplificationAvailable,
                persistAmplification = uiState.persistAudioAmplification,
                centerMixLevelDb = uiState.centerMixLevelDb,
                isCenterMixAvailable = uiState.isCenterMixAvailable,
                nightMode = uiState.nightMode,
                isNightModeAvailable = uiState.isNightModeAvailable,
                onTrackSelected = { viewModel.onEvent(PlayerEvent.OnSelectAudioTrack(it)) },
                desiredLanguages = if (uiState.showAllAudioLanguages) {
                    uiState.allAudioLanguageOptions.ifEmpty { uiState.desiredAudioLanguageOptions }
                } else {
                    uiState.desiredAudioLanguageOptions
                },
                selectedDesiredLanguage = uiState.playingAudioLanguageLabel,
                onDesiredLanguageSelected = { viewModel.onEvent(PlayerEvent.OnSelectDesiredAudioLanguage(it)) },
                showAllAudioLanguages = uiState.showAllAudioLanguages,
                onHideAllAudioLanguages = { viewModel.onEvent(PlayerEvent.OnHideAllAudioLanguages) },
                onAudioDelayChange = { viewModel.onEvent(PlayerEvent.OnSetAudioDelayMs(it)) },
                onAmplificationChange = { viewModel.onEvent(PlayerEvent.OnSetAudioAmplificationDb(it)) },
                onPersistAmplificationChange = {
                    viewModel.onEvent(PlayerEvent.OnSetPersistAudioAmplification(it))
                },
                onCenterMixLevelChange = {
                    viewModel.onEvent(PlayerEvent.OnSetCenterMixLevelDb(it))
                },
                onNightModeChange = { viewModel.onEvent(PlayerEvent.OnSetNightMode(it)) },
                currentSpeed = uiState.playbackSpeed,
                onSpeedClick = { viewModel.onEvent(PlayerEvent.OnShowSpeedDialog) },
                onDismiss = { viewModel.onEvent(PlayerEvent.OnDismissTransientOverlay) },
                modifier = panelOverlayBox
                    .zIndex(2.6f)
                    .then(playerControlsDim)
            )

            SubtitleSelectionOverlay(
                visible = uiState.showSubtitleOverlay,
                internalTracks = uiState.serverSubtitleTracks.ifEmpty { uiState.subtitleTracks },
                selectedInternalIndex = if (uiState.serverSubtitleTracks.isEmpty()) {
                    uiState.selectedSubtitleTrackIndex
                } else {
                    uiState.serverSubtitleTracks.firstOrNull { it.isSelected }?.index ?: -1
                },
                addonSubtitles = uiState.addonSubtitles,
                selectedAddonSubtitle = uiState.selectedAddonSubtitle,
                subtitleStyle = uiState.editableSubtitleStyle,
                isEditingHdrStyle = uiState.isEditingHdrSubtitleStyle,
                subtitleDelayMs = uiState.subtitleDelayMs,
                installedSubtitleAddonOrder = uiState.installedSubtitleAddonOrder,
                isLoadingAddons = uiState.isLoadingAddonSubtitles,
                useLibass = uiState.useLibass,
                isUsingMpv = uiState.internalPlayerEngine == InternalPlayerEngine.MVP_PLAYER,
                onInternalTrackSelected = { viewModel.onEvent(PlayerEvent.OnSelectSubtitleTrack(it)) },
                onAddonSubtitleSelected = { viewModel.onEvent(PlayerEvent.OnSelectAddonSubtitle(it)) },
                onDisableSubtitles = { viewModel.onEvent(PlayerEvent.OnDisableSubtitles) },
                isSyncPanelOpen = uiState.subtitleSyncPanel != null,
                onOpenSyncPanel = { viewModel.onEvent(PlayerEvent.OnOpenSubtitleSyncPanel) },
                onEvent = { viewModel.onEvent(it) },
                onDismiss = { viewModel.onEvent(PlayerEvent.OnDismissTransientOverlay) },
                modifier = panelOverlayBox
                    .zIndex(2.6f)
                    .then(playerControlsDim)
            )
        }

        var lastSubtitleSyncPanel by remember { mutableStateOf<SubtitleSyncPanelState?>(null) }
        uiState.subtitleSyncPanel?.let { lastSubtitleSyncPanel = it }
        AnimatedVisibility(
            visible = uiState.subtitleSyncPanel != null && uiState.error == null,
            enter = slideInHorizontally(animationSpec = tween(220), initialOffsetX = { it.towardEnd(isRtl) }),
            exit = slideOutHorizontally(animationSpec = tween(220), targetOffsetX = { it.towardEnd(isRtl) }),
            modifier = Modifier
                .zIndex(2.7f)
                .then(playerControlsDim)
        ) {
            val subtitleSyncTimeline by viewModel.playbackTimeline.collectAsState()
            Box(modifier = panelOverlayBox) {
                // Tap empty space to close just this panel, back to the
                // subtitle overlay (same as its close button).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = {
                                viewModel.onEvent(PlayerEvent.OnDismissSubtitleSyncPanel)
                            })
                        }
                )
                lastSubtitleSyncPanel?.let { panel ->
                    SubtitleSyncSidePanel(
                        panel = panel,
                        positionMs = subtitleSyncTimeline.currentPosition,
                        userDelayMs = uiState.subtitleDelayMs,
                        isOpen = uiState.subtitleSyncPanel != null,
                        focusRequester = subtitleSyncFocusRequester,
                        onAction = { viewModel.onEvent(PlayerEvent.OnApplySubtitleSyncAction(it)) },
                        onClose = { viewModel.onEvent(PlayerEvent.OnDismissSubtitleSyncPanel) },
                        modifier = Modifier.align(Alignment.CenterEnd)
                    )
                }
            }
        }

        PlayerOverlayScaffold(
            visible = uiState.showSubtitleTimingDialog &&
                uiState.error == null &&
                !uiState.showLoadingOverlay &&
                !uiState.showPauseOverlay &&
                !uiState.showEpisodesPanel &&
                !uiState.showSourcesPanel && !uiState.showChaptersPanel &&
                !uiState.showPartyPanel &&
                !uiState.showAudioOverlay &&
                !uiState.showSubtitleOverlay &&
                !uiState.showSubtitleStylePanel &&
                !uiState.showSubtitleDelayOverlay &&
                !(uiState.showSpeedDialog || uiState.showDiscTitlesDialog) &&
                !uiState.showMoreDialog,
            onDismiss = { viewModel.onEvent(PlayerEvent.OnDismissSubtitleTimingDialog) },
            modifier = panelOverlayBox
                .zIndex(2.35f)
                .then(playerControlsDim),
            captureKeys = false,
            dismissOnBackgroundClick = true,
            contentPadding = PaddingValues(top = 44.dp)
        ) {
            SubtitleTimingDialogHost(
                viewModel = viewModel,
                modifier = Modifier.align(Alignment.TopCenter),
                subtitleDelayMs = uiState.subtitleDelayMs,
                selectedAddonSubtitle = uiState.selectedAddonSubtitle,
                cues = uiState.subtitleAutoSyncCues,
                capturedVideoMs = uiState.subtitleAutoSyncCapturedVideoMs,
                statusMessage = uiState.subtitleAutoSyncStatus,
                errorMessage = uiState.subtitleAutoSyncError,
                isLoadingCues = uiState.subtitleAutoSyncLoading,
                onCaptureNow = { viewModel.onEvent(PlayerEvent.OnCaptureSubtitleAutoSyncTime) },
                onCueSelected = { cue ->
                    viewModel.onEvent(PlayerEvent.OnApplySubtitleAutoSyncCue(cue.startTimeMs))
                }
            )
        }

        if (uiState.showDiscTitlesDialog) {
            DiscTitlesDialog(
                titles = uiState.discTitles,
                currentTitle = uiState.currentDiscTitle,
                onTitleSelected = { viewModel.onEvent(PlayerEvent.OnSelectDiscTitle(it)) },
                onDismiss = { viewModel.onEvent(PlayerEvent.OnDismissTransientOverlay) },
                windowedOverlayModifier = if (touchWindowed) panelOverlayBox else null,
                windowedMaxWidth = if (touchWindowed) windowedConfig.screenWidthDp.dp else windowedBoxWidthDp,
                windowedMaxHeight = if (touchWindowed) windowedConfig.screenHeightDp.dp else windowedBoxHeightDp
            )
        }

        if (uiState.showSpeedDialog) {
            SpeedSelectionDialog(
                currentSpeed = uiState.playbackSpeed,
                onSpeedSelected = { viewModel.onEvent(PlayerEvent.OnSetPlaybackSpeed(it)) },
                onDismiss = { viewModel.onEvent(PlayerEvent.OnDismissTransientOverlay) },
                brightness = uiState.playerControlsBrightness,
                windowedOverlayModifier = if (touchWindowed) panelOverlayBox else null,
                windowedMaxWidth = if (touchWindowed) windowedConfig.screenWidthDp.dp else windowedBoxWidthDp,
                windowedMaxHeight = if (touchWindowed) windowedConfig.screenHeightDp.dp else windowedBoxHeightDp
            )
        }
    }
}

@Composable
private fun MpvPlayerSurface(
    viewModel: PlayerViewModel,
    isPlaying: Boolean,
    isBuffering: Boolean,
    aspectMode: AspectMode,
    subtitleStyle: SubtitleStyleSettings,
    assSubtitleStyle: SubtitleStyleSettings,
    subtitleLiftPx: Float,
    subtitleTrackKey: Any?,
    onSubtitleTextMetricsChanged: (SubtitleTextMetrics?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val latestAspectMode by rememberUpdatedState(aspectMode)
    val latestSubtitleStyle by rememberUpdatedState(subtitleStyle)
    val latestMetricsCallback by rememberUpdatedState(onSubtitleTextMetricsChanged)
    val mpvView = remember(context) {
        NuvioMpvSurfaceView(context).apply {
            isFocusable = false
            isFocusableInTouchMode = false
        }
    }

    AndroidView(
        factory = { mpvView },
        modifier = modifier.focusProperties { canFocus = false }
    )

    DisposableEffect(viewModel, mpvView) {
        viewModel.attachMpvView(mpvView)
        onDispose {
            viewModel.attachMpvView(null)
        }
    }

    DisposableEffect(mpvView) {
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            mpvView.applyAspectMode(latestAspectMode)
            latestMetricsCallback(mpvView.subtitleTextMetrics(latestSubtitleStyle))
        }
        mpvView.addOnLayoutChangeListener(listener)
        onDispose {
            mpvView.removeOnLayoutChangeListener(listener)
        }
    }

    LaunchedEffect(mpvView, isPlaying, isBuffering) {
        val shouldKeepScreenOn = isPlaying || isBuffering
        if (mpvView.keepScreenOn != shouldKeepScreenOn) {
            mpvView.keepScreenOn = shouldKeepScreenOn
        }
    }

    LaunchedEffect(mpvView, aspectMode) {
        mpvView.applyAspectMode(aspectMode)
    }

    LaunchedEffect(mpvView, subtitleStyle, assSubtitleStyle, subtitleLiftPx) {
        val height = mpvView.height
        mpvView.subtitleLiftFraction = if (subtitleLiftPx > 0f && height > 0) {
            (subtitleLiftPx / height).toDouble()
        } else {
            0.0
        }
        mpvView.applySubtitleStyle(subtitleStyle, assSubtitleStyle)
    }

    LaunchedEffect(mpvView, subtitleStyle, subtitleTrackKey) {
        latestMetricsCallback(mpvView.subtitleTextMetrics(subtitleStyle))
    }
}

@Composable
private fun ExoPlayerSurface(
    player: ExoPlayer,
    controller: PlayerRuntimeController,
    isPlaying: Boolean,
    isBuffering: Boolean,
    aspectMode: AspectMode,
    tunnelingEnabled: Boolean,
    tunneledSurfaceFill: Boolean,
    useLibass: Boolean,
    libassRenderMode: LibassRenderMode,
    letterboxMaskEnabled: Boolean,
    subtitleStyle: SubtitleStyleSettings,
    assSubtitleStyle: SubtitleStyleSettings,
    subtitleLiftPx: Float,
    onBindSubtitleView: (androidx.media3.ui.SubtitleView?) -> Unit = {},
    onSubtitleTextMetricsChanged: (SubtitleTextMetrics?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val latestAspectMode by rememberUpdatedState(aspectMode)
    val latestTunnelingEnabled by rememberUpdatedState(tunnelingEnabled)
    val latestTunneledSurfaceFill by rememberUpdatedState(tunneledSurfaceFill)
    val latestBindSubtitleView by rememberUpdatedState(onBindSubtitleView)
    val latestSubtitleStyle by rememberUpdatedState(subtitleStyle)
    val latestAssSubtitleStyle by rememberUpdatedState(assSubtitleStyle)
    val latestSubtitleLiftPx by rememberUpdatedState(subtitleLiftPx)
    val latestMetricsCallback by rememberUpdatedState(onSubtitleTextMetricsChanged)
    val playerView = remember(context, player) {
        PlayerView(context).apply {
            useController = false
            isFocusable = false
            isFocusableInTouchMode = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            keepScreenOn = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
            enableComposeSurfaceSyncWorkaroundIfAvailable()
            this.player = player
        }
    }

    AndroidView(
        factory = { playerView },
        modifier = modifier.focusProperties { canFocus = false },
        update = {
            it.syncLibassOverlay(
                player = player,
                enabled = useLibass,
                renderMode = libassRenderMode
            )
            it.syncLetterboxMask(
                letterboxMaskEnabled && useLibass && libassRenderMode == LibassRenderMode.OVERLAY
            )
            latestBindSubtitleView(it.subtitleView)
        }
    )

    DisposableEffect(playerView, player) {
        if (playerView.player !== player) {
            playerView.player = player
        }
        latestBindSubtitleView(playerView.subtitleView)
        onDispose {
            latestBindSubtitleView(null)
            if (playerView.player === player) {
                playerView.player = null
            }
        }
    }

    DisposableEffect(playerView) {
        controller.exoPlayerView = playerView
        onDispose {
            if (controller.exoPlayerView === playerView) {
                controller.exoPlayerView = null
            }
        }
    }

    DisposableEffect(player, playerView) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                controller.videoAspectRatio = if (videoSize.width > 0 && videoSize.height > 0) {
                    videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio / videoSize.height.toFloat()
                } else {
                    0f
                }
                playerView.post {
                    playerView.syncExoSurfaceLayout(
                        tunnelingEnabled = latestTunnelingEnabled,
                        tunneledSurfaceFill = latestTunneledSurfaceFill,
                        aspectMode = latestAspectMode
                    )
                }
            }

            override fun onRenderedFirstFrame() {
                playerView.post {
                    playerView.syncExoSurfaceLayout(
                        tunnelingEnabled = latestTunnelingEnabled,
                        tunneledSurfaceFill = latestTunneledSurfaceFill,
                        aspectMode = latestAspectMode
                    )
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                // Re-apply subtitle style when tracks change so style is applied
                // even when subtitles are enabled after initial player setup.
                playerView.post {
                    playerView.applySubtitleStyleIfNeeded(
                        latestSubtitleStyle,
                        latestAssSubtitleStyle,
                        latestSubtitleLiftPx,
                        force = true
                    )
                }
            }
        }
        player.addListener(listener)
        playerView.post {
            playerView.syncExoSurfaceLayout(
                tunnelingEnabled = latestTunnelingEnabled,
                tunneledSurfaceFill = latestTunneledSurfaceFill,
                aspectMode = latestAspectMode
            )
        }
        onDispose {
            player.removeListener(listener)
        }
    }

    DisposableEffect(playerView) {
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            playerView.post {
                playerView.syncExoSurfaceLayout(
                    tunnelingEnabled = latestTunnelingEnabled,
                    tunneledSurfaceFill = latestTunneledSurfaceFill,
                    aspectMode = latestAspectMode
                )
            }
        }
        val removeListener = addExoAspectLayoutChangeListener(playerView, listener)
        onDispose {
            removeListener()
        }
    }

    LaunchedEffect(playerView, isPlaying, isBuffering) {
        val shouldKeepScreenOn = isPlaying || isBuffering
        if (playerView.keepScreenOn != shouldKeepScreenOn) {
            playerView.keepScreenOn = shouldKeepScreenOn
        }
    }

    LaunchedEffect(playerView, aspectMode, tunnelingEnabled, tunneledSurfaceFill) {
        playerView.syncExoSurfaceLayout(
            tunnelingEnabled = tunnelingEnabled,
            tunneledSurfaceFill = tunneledSurfaceFill,
            aspectMode = aspectMode
        )
    }

    LaunchedEffect(playerView, player, useLibass, libassRenderMode) {
        playerView.syncLibassOverlay(
            player = player,
            enabled = useLibass,
            renderMode = libassRenderMode
        )
    }

    DisposableEffect(playerView) {
        val callback: (SubtitleTextMetrics?) -> Unit = { latestMetricsCallback(it) }
        playerView.setTag(R.id.player_view_subtitle_metrics_callback_tag, callback)
        // Windowed <-> fullscreen resizes change the subtitle height
        // factor without touching style keys, so re-apply on layout.
        val layoutListener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            playerView.applySubtitleStyleIfNeeded(
                latestSubtitleStyle,
                latestAssSubtitleStyle,
                latestSubtitleLiftPx
            )
        }
        playerView.addOnLayoutChangeListener(layoutListener)
        onDispose {
            playerView.removeOnLayoutChangeListener(layoutListener)
            playerView.setTag(R.id.player_view_subtitle_metrics_callback_tag, null)
        }
    }

    LaunchedEffect(playerView, subtitleStyle, assSubtitleStyle, subtitleLiftPx) {
        playerView.applySubtitleStyleIfNeeded(subtitleStyle, assSubtitleStyle, subtitleLiftPx)
    }
}

private fun PlayerView.enableComposeSurfaceSyncWorkaroundIfAvailable() {
    runCatching {
        javaClass
            .getMethod("setEnableComposeSurfaceSyncWorkaround", java.lang.Boolean.TYPE)
            .invoke(this, false)
    }
}

private fun PlayerView.applyExoAspectMode(mode: AspectMode) {
    setTag(R.id.player_view_aspect_mode_tag, mode)
    applyExoAspectMode(this, mode)
}

private fun PlayerView.syncExoSurfaceLayout(
    tunnelingEnabled: Boolean,
    tunneledSurfaceFill: Boolean,
    aspectMode: AspectMode
) {
    val targetResizeMode = PlayerDisplayModeUtils.exoSurfaceResizeMode(
        tunnelingEnabled = tunnelingEnabled,
        tunneledSurfaceFill = tunneledSurfaceFill
    )
    if (resizeMode != targetResizeMode) {
        resizeMode = targetResizeMode
    }
    val appliedAspectMode = aspectModeAppliedToExoSurface(tunnelingEnabled, aspectMode)
    applyExoAspectMode(appliedAspectMode)
    setTag(
        R.id.player_view_libass_geometry_context_tag,
        LibassOverlayGeometryContext(
            requestedAspectMode = aspectMode,
            appliedAspectMode = appliedAspectMode,
            tunnelingEnabled = tunnelingEnabled,
            tunneledSurfaceFill = tunneledSurfaceFill
        )
    )
    syncLibassOverlayGeometry()
    reportSubtitleTextMetrics()
}

private data class LibassOverlayGeometryContext(
    val requestedAspectMode: AspectMode,
    val appliedAspectMode: AspectMode,
    val tunnelingEnabled: Boolean,
    val tunneledSurfaceFill: Boolean
)

private const val LIBASS_OVERLAY_GEOMETRY_TAG = "LibassOverlayGeometry"

private fun PlayerView.syncLibassOverlayGeometry() {
    val overlay = findViewById<android.widget.FrameLayout>(R.id.libass_overlay_container_gl)
    val assOverlayView = overlay?.findAssOverlayChild()
    val contentFrame = findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
    val exoPlayer = player as? ExoPlayer
    val assHandler = exoPlayer?.getAssHandlerCompat()
    val context = getTag(R.id.player_view_libass_geometry_context_tag) as? LibassOverlayGeometryContext
    val videoSize = exoPlayer?.videoSize
    val overlayWidth = overlay?.width ?: 0
    val overlayHeight = overlay?.height ?: 0
    val videoBounds = contentFrame?.let(::transformedChildBoundsInParent)
    val margins = videoBounds?.let { libassOverlayMargins(overlayWidth, overlayHeight, it) }

    if (assOverlayView == null || assHandler == null || margins == null) {
        logLibassOverlayGeometry(
            "event=skip overlay=${overlayWidth}x${overlayHeight} hasOverlay=${assOverlayView != null} " +
                "handler=${assHandler != null} videoBounds=$videoBounds"
        )
        return
    }

    assHandler.setMargins(margins.top, margins.bottom, margins.left, margins.right)
    assHandler.setUseMargins(false)
    assOverlayView.invalidateSubtitles()
    logLibassOverlayGeometry(
        "event=apply requested=${context?.requestedAspectMode} applied=${context?.appliedAspectMode} " +
            "tunneling=${context?.tunnelingEnabled} tunneledFill=${context?.tunneledSurfaceFill} " +
            "overlay=${overlayWidth}x${overlayHeight} video=${videoSize?.width}x${videoSize?.height} " +
            "par=${videoSize?.pixelWidthHeightRatio} content=${describeRect(videoBounds)} " +
            "margins=top:${margins.top},bottom:${margins.bottom},left:${margins.left},right:${margins.right}"
    )
}

private fun PlayerView.logLibassOverlayGeometry(message: String) {
    if (!BuildConfig.IS_DEBUG_BUILD) return
    if (getTag(R.id.player_view_libass_geometry_snapshot_tag) == message) return
    setTag(R.id.player_view_libass_geometry_snapshot_tag, message)
    Log.d(LIBASS_OVERLAY_GEOMETRY_TAG, message)
}

private fun describeRect(rect: RectF?): String =
    rect?.let { "${it.left},${it.top},${it.right},${it.bottom}" } ?: "null"

private data class SubtitleAppliedConfig(
    val style: SubtitleStyleSettings,
    val assSize: Int,
    val isAss: Boolean,
    val liftPx: Float,
    // Rendered player height the size was computed for: windowed and
    // fullscreen boxes must re-apply when the height changes.
    val heightPx: Int = 0
)

/**
 * Subtitle text scales with the rendered player height instead of a
 * fixed SP size, so the same percentage looks proportionally identical
 * in the windowed (half-screen) and fullscreen boxes. The reference is
 * the fullscreen player height (screen short side): fullscreen keeps
 * the familiar size (factor 1), smaller boxes shrink proportionally.
 */
private fun subtitleHeightScaleFactor(viewHeightPx: Int, displayMetrics: android.util.DisplayMetrics): Float {
    if (viewHeightPx <= 0) return 1f
    val referencePx = minOf(displayMetrics.widthPixels, displayMetrics.heightPixels)
    if (referencePx <= 0) return 1f
    return (viewHeightPx.toFloat() / referencePx.toFloat()).coerceIn(0.3f, 1f)
}

private val SUBTITLE_CONTROLS_LIFT = 130.dp
private val SUBTITLE_CONTROLS_GAP = 8.dp
private val SUBTITLE_TITLE_MARGIN = 16.dp
private const val EXO_SUBTITLE_INNER_PADDING_RATIO = 0.125f

@Composable
private fun Modifier.reportRightEdge(key: String, rights: MutableMap<String, Float>): Modifier {
    DisposableEffect(key, rights) {
        onDispose { rights.remove(key) }
    }
    return onGloballyPositioned { rights[key] = it.boundsInWindow().right }
}

private fun Modifier.reportSubtitleClearance(gapPx: Float, onClearance: (Float) -> Unit): Modifier =
    onGloballyPositioned { coordinates ->
        val rootHeight = coordinates.findRootCoordinates().size.height
        if (rootHeight > 0 && coordinates.size.height > 0) {
            onClearance((rootHeight - coordinates.boundsInRoot().top + gapPx).coerceAtLeast(0f))
        }
    }

private fun PlayerView.isAssOrSsaSubtitleSelected(): Boolean =
    PlayerSubtitleUtils.isAssOrSsaSelected(
        tracks = player?.currentTracks,
        sidecarKey = subtitleView?.getTag(R.id.player_view_sidecar_generation_tag) as? String
    )

private fun PlayerView.applySubtitleStyleIfNeeded(
    subtitleStyle: SubtitleStyleSettings,
    assSubtitleStyle: SubtitleStyleSettings,
    liftPx: Float,
    force: Boolean = false
) {
    val isAss = isAssOrSsaSubtitleSelected()
    val config = SubtitleAppliedConfig(
        subtitleStyle,
        assSubtitleStyle.size,
        isAss,
        liftPx,
        heightPx = subtitleView?.height ?: height
    )
    if (!force && getTag(R.id.player_view_subtitle_style_tag) == config) {
        return
    }
    (player as? ExoPlayer)?.getAssHandlerCompat()?.applyAssFontScaleCompat(
        (assSubtitleStyle.size / 100f).coerceIn(0.5f, 3.0f)
    )
    findViewById<android.widget.FrameLayout>(R.id.libass_overlay_container_gl)
        ?.findAssOverlayChild()
        ?.invalidateSubtitles()
    val subView = subtitleView
    if (subView == null) {
        // SubtitleView not yet available (no track selected yet). Don't set the
        // tag so that when subtitles become active the style is re-applied.
        return
    }
    setTag(R.id.player_view_subtitle_style_tag, config)
    subView.apply {
        val baseFontSizePx = android.util.TypedValue.applyDimension(
            android.util.TypedValue.COMPLEX_UNIT_SP,
            SUBTITLE_BASE_TEXT_SP * (subtitleStyle.size / 100f),
            resources.displayMetrics
        )
        val scaledFontSizePx = baseFontSizePx * subtitleHeightScaleFactor(height, resources.displayMetrics)
        setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, scaledFontSizePx)
        setApplyEmbeddedFontSizes(false)

        val typeface = if (subtitleStyle.bold) {
            android.graphics.Typeface.DEFAULT_BOLD
        } else {
            android.graphics.Typeface.DEFAULT
        }

        val edgeType = if (subtitleStyle.outlineEnabled) {
            androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE
        } else {
            androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_NONE
        }

        setStyle(
            androidx.media3.ui.CaptionStyleCompat(
                subtitleStyle.textColor,
                subtitleStyle.backgroundColor,
                android.graphics.Color.TRANSPARENT,
                edgeType,
                subtitleStyle.outlineColor,
                typeface
            )
        )

        setApplyEmbeddedStyles(!isAss)

        val applyPosition = {
            val placement = subtitleBottomPlacement(height, subtitleStyle.verticalOffset, liftPx)
            setPadding(paddingLeft, paddingTop, paddingRight, placement.paddingPx)
            setBottomPaddingFraction(placement.fraction)
        }
        if (height > 0) applyPosition() else post { applyPosition() }
    }
    if (subView.width > 0) reportSubtitleTextMetrics() else post { reportSubtitleTextMetrics() }
}

private fun PlayerView.reportSubtitleTextMetrics() {
    @Suppress("UNCHECKED_CAST")
    val callback = getTag(R.id.player_view_subtitle_metrics_callback_tag) as? (SubtitleTextMetrics?) -> Unit ?: return
    callback(exoSubtitleTextMetrics())
}

private fun PlayerView.exoSubtitleTextMetrics(): SubtitleTextMetrics? {
    val applied = getTag(R.id.player_view_subtitle_style_tag) as? SubtitleAppliedConfig ?: return null
    if (applied.isAss) return null
    val subView = subtitleView ?: return null
    if (subView.width <= 0) return null
    val textSizePx = android.util.TypedValue.applyDimension(
        android.util.TypedValue.COMPLEX_UNIT_SP,
        SUBTITLE_BASE_TEXT_SP * (applied.style.size / 100f),
        resources.displayMetrics
    ) * subtitleHeightScaleFactor(applied.heightPx, resources.displayMetrics)
    val innerPaddingPx = textSizePx * EXO_SUBTITLE_INNER_PADDING_RATIO
    val location = IntArray(2)
    subView.getLocationInWindow(location)
    return SubtitleTextMetrics(
        textSizePx = textSizePx,
        bold = applied.style.bold,
        scaleX = 1f,
        innerPaddingPx = innerPaddingPx,
        wrapWidthPx = (subView.width - subView.paddingLeft - subView.paddingRight - innerPaddingPx * 2f).coerceAtLeast(0f),
        centerXPx = location[0] + subView.width / 2f
    )
}

private fun measureSubtitleBlockPx(
    paint: android.graphics.Paint,
    text: String,
    metrics: SubtitleTextMetrics
): Float {
    paint.textSize = metrics.textSizePx
    paint.typeface = android.graphics.Typeface.create(
        metrics.typeface ?: android.graphics.Typeface.DEFAULT,
        if (metrics.bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL
    )
    return subtitleBlockWidthPx(text, metrics) { paint.measureText(it) }
}

private fun PlayerView.syncLibassOverlay(
    player: ExoPlayer,
    enabled: Boolean,
    renderMode: LibassRenderMode = LibassRenderMode.VIDEO_EFFECT
) {
    val containerId = R.id.libass_overlay_container_gl
    val overlayContainer = findViewById<android.widget.FrameLayout>(containerId) ?: return
    // Overlay is needed when libass is enabled AND the user chose OVERLAY mode.
    // OVERLAY mode skips setVideoEffects entirely so HDR passthrough is preserved.
    // VIDEO_EFFECT (default) draws subtitles onto the video frame - no overlay needed.
    val needsOverlay = enabled && renderMode == LibassRenderMode.OVERLAY
    val boundPlayer = getTag(R.id.libass_overlay_bound_player) as? ExoPlayer
    val hasOverlayChild = overlayContainer.hasAssOverlayChild()

    if (!needsOverlay) {
        if (hasOverlayChild) {
            overlayContainer.removeAssOverlayChildren()
        }
        if (boundPlayer != null) {
            boundPlayer.getAssHandlerCompat()?.videoFrameCallback = null
            setTag(R.id.libass_overlay_bound_player, null)
        }
        return
    }

    val assHandler = player.getAssHandlerCompat() ?: return
    if (boundPlayer === player && hasOverlayChild) {
        return
    }

    overlayContainer.removeAssOverlayChildren()
    // SurfaceView with atlas GL pipeline for best performance.
    // AssPositionRenderer provides position updates when VideoFrameMetadataListener
    // is not active (tunneled playback).
    val surfaceView = AssSubtitleSurfaceView(overlayContainer.context, assHandler)
    assHandler.videoFrameCallback = { presentationTimeUs, releaseTimeNs ->
        surfaceView.requestRender(presentationTimeUs, releaseTimeNs)
    }
    overlayContainer.addView(
        surfaceView,
        android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.MATCH_PARENT
        )
    )
    setTag(R.id.libass_overlay_bound_player, player)
    post { syncLibassOverlayGeometry() }
}

private fun android.widget.FrameLayout.hasAssOverlayChild(): Boolean {
    for (index in 0 until childCount) {
        val child = getChildAt(index)
        if (child is AssSubtitleSurfaceView) {
            return true
        }
    }
    return false
}

private fun android.widget.FrameLayout.findAssOverlayChild(): AssSubtitleSurfaceView? {
    for (index in 0 until childCount) {
        val child = getChildAt(index)
        if (child is AssSubtitleSurfaceView) {
            return child
        }
    }
    return null
}

private fun android.widget.FrameLayout.removeAssOverlayChildren() {
    for (index in childCount - 1 downTo 0) {
        val child = getChildAt(index)
        if (child is AssSubtitleSurfaceView) {
            removeViewAt(index)
        }
    }
}

/**
 * Remove ASS overlay views when hiding so the libass render thread stops.
 * [syncLibassOverlay] re-creates them on the next Compose update cycle.
 */
private fun PlayerView.setAssOverlayVisibility(visibility: Int) {
    if (visibility == android.view.View.GONE) {
        for (containerId in intArrayOf(R.id.libass_overlay_container_gl)) {
            val container = findViewById<android.widget.FrameLayout>(containerId) ?: continue
            container.removeAssOverlayChildren()
        }
        setTag(R.id.libass_overlay_bound_player, null)
        val player = player as? ExoPlayer ?: return
        player.getAssHandlerCompat()?.videoFrameCallback = null
    }
}

@Composable
private fun PlayerControlsOverlay(
    onResumeTitle: (com.nuvio.tv.domain.model.WatchProgress) -> Unit,
    uiState: PlayerUiState,
    playerBadges: List<StreamBadge>,
    viewModel: PlayerViewModel,
    playPauseFocusRequester: FocusRequester,
    progressBarFocusRequester: FocusRequester,
    streamInfoFocusRequester: FocusRequester,
    progressBarUpFocusRequester: FocusRequester? = null,
    onPlayPause: () -> Unit,
    onPlayNextEpisode: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onShowChaptersPanel: () -> Unit,
    onShowEpisodesPanel: () -> Unit,
    onShowSourcesPanel: () -> Unit,
    onShowPartyPanel: (() -> Unit)?,
    partyActive: Boolean,
    onShowAudioDialog: () -> Unit,
    onShowSubtitleDialog: () -> Unit,
    onToggleSubtitles: () -> Unit,
    onShowSpeedDialog: () -> Unit,
    onShowDiscTitles: () -> Unit,
    onToggleAspectRatio: () -> Unit,
    onSwitchPlayerEngine: () -> Unit,
    onReportPlaybackIssue: () -> Unit,
    onToggleMoreActions: () -> Unit,
    onOpenInExternalPlayer: (() -> Unit)?,
    onShowStreamInfo: () -> Unit,
    onResetHideTimer: () -> Unit,
    onHideControls: () -> Unit,
    onBack: () -> Unit,
    reportCodeVisible: Boolean,
    skipButtonVisible: Boolean = false,
    subtitleReportingActive: Boolean = true,
    onSubtitleClearanceChanged: (Float) -> Unit = {},
    onSubtitleTitleBoundsChanged: (Float, Float) -> Unit = { _, _ -> }
) {
    val density = LocalDensity.current
    val clearanceOffsetPx = with(density) { (NuvioTheme.spacing.xl - SUBTITLE_CONTROLS_GAP).toPx() }
    val subtitleGapPx = with(density) { SUBTITLE_CONTROLS_GAP.toPx() }
    val latestClearanceCallback by rememberUpdatedState(onSubtitleClearanceChanged)
    val latestTitleBoundsCallback by rememberUpdatedState(onSubtitleTitleBoundsChanged)
    val titleRights = remember { mutableStateMapOf<String, Float>() }
    var progressBarClearancePx by remember { mutableFloatStateOf(0f) }
    val titleRightPx = titleRights.values.maxOrNull() ?: 0f
    var controlsClearancePx by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(subtitleReportingActive, controlsClearancePx) {
        if (subtitleReportingActive && controlsClearancePx > 0f) latestClearanceCallback(controlsClearancePx)
    }
    LaunchedEffect(subtitleReportingActive, progressBarClearancePx, titleRightPx) {
        if (subtitleReportingActive) latestTitleBoundsCallback(progressBarClearancePx, titleRightPx)
    }
    val customPlayPainter = rememberRawSvgPainter(R.raw.ic_player_play)
    val customPausePainter = rememberRawSvgPainter(R.raw.ic_player_pause)
    val customSubtitlePainter = rememberRawSvgPainter(R.raw.ic_player_subtitles)
    val customAudioPainter = rememberRawSvgPainter(R.raw.ic_player_audio_filled)
    val customSourcePainter = rememberRawSvgPainter(R.raw.ic_player_source)
    val customAspectPainter = rememberRawSvgPainter(R.raw.ic_player_aspect_ratio)
    val customEpisodesPainter = rememberRawSvgPainter(R.raw.ic_player_episodes)
    var showEngineSwitchConfirm by remember { mutableStateOf(false) }
    val playbackTimeline by viewModel.playbackTimeline.collectAsState()
    val isLivePlayback = playbackTimeline.isLive
    val progressUpTarget = if (isLivePlayback) {
        progressBarUpFocusRequester ?: playPauseFocusRequester
    } else {
        progressBarFocusRequester
    }

    val cinema = LocalCinemaStyle.current
    Box(modifier = Modifier.fillMaxSize()) {
        // Top gradient
        if (!cinema) Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.7f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Bottom gradient
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (cinema) 243.dp else 200.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = if (cinema) 0.75f else 0.8f)
                        )
                    )
                )
        )

        val controlsPlacement = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .onGloballyPositioned { coordinates ->
                val rootHeight = coordinates.findRootCoordinates().size.height
                val top = coordinates.boundsInRoot().top
                if (rootHeight > 0) {
                    controlsClearancePx = (rootHeight - top - clearanceOffsetPx).coerceAtLeast(0f)
                }
            }
        if (cinema) {
            val actions = CinemaPlayerActions(
                playPause = onPlayPause,
                playNext = onPlayNextEpisode,
                seekTo = onSeekTo,
                subtitles = onShowSubtitleDialog,
                toggleSubtitles = onToggleSubtitles,
                audio = onShowAudioDialog,
                more = onToggleMoreActions,
                setSpeed = { viewModel.onEvent(PlayerEvent.OnSetPlaybackSpeed(it)) },
                aspect = onToggleAspectRatio,
                switchEngine = { showEngineSwitchConfirm = true },
                external = onOpenInExternalPlayer,
                streamInfo = onShowStreamInfo,
                report = onReportPlaybackIssue,
                chapters = onShowChaptersPanel,
                episodes = onShowEpisodesPanel,
                sources = onShowSourcesPanel,
                discTitles = onShowDiscTitles,
                party = onShowPartyPanel,
                resetHideTimer = onResetHideTimer,
                hide = onHideControls
            )
            CompositionLocalProvider(
                com.nuvio.tv.ui.mobile.LocalPlayerControlsScale provides
                    uiState.playerControlsScale.coerceIn(0.7f, 2.0f)
            ) {
            CinemaPlayerControls(
                onResumeTitle = onResumeTitle,
                uiState = uiState,
                badges = playerBadges,
                viewModel = viewModel,
                actions = actions,
                scrubberFocus = progressBarFocusRequester,
                playPauseFocus = playPauseFocusRequester,
                pillFocus = progressBarUpFocusRequester,
                modifier = controlsPlacement
            )
            }
            CinemaMoreMenu(
                uiState = uiState,
                isLive = isLivePlayback,
                actions = actions,
                partyActive = partyActive,
                reportCodeVisible = reportCodeVisible,
                modifier = Modifier.align(Alignment.BottomEnd)
            )
        } else Column(
            modifier = controlsPlacement
                .padding(horizontal = NuvioTheme.spacing.xxl, vertical = NuvioTheme.spacing.xl)
        ) {
            val skipIntroVisible = uiState.activeSkipInterval != null

            AnimatedVisibility(
                visible = !skipIntroVisible,
                enter = fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
                exit = fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.fast))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val displayName = if (uiState.currentSeason != null && uiState.currentEpisode != null) {
                        uiState.contentName ?: uiState.title
                    } else {
                        uiState.title
                    }

                    Text(
                        text = displayName,
                        modifier = Modifier.reportRightEdge("name", titleRights),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (uiState.currentSeason != null && uiState.currentEpisode != null) {
                        val seasonEpisodeCode = stringResource(
                            R.string.season_episode_format,
                            uiState.currentSeason,
                            uiState.currentEpisode
                        )
                        val appContext = LocalContext.current
                        val localizedEpisodeTitle = uiState.currentEpisodeTitle
                            ?.takeIf { it.isNotBlank() }
                            ?.localizeEpisodeTitle(appContext)
                        val episodeInfo = if (localizedEpisodeTitle != null) {
                            "$seasonEpisodeCode • $localizedEpisodeTitle"
                        } else {
                            seasonEpisodeCode
                        }
                        Text(
                            text = episodeInfo,
                            modifier = Modifier.reportRightEdge("episode", titleRights),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (playerBadges.isNotEmpty()) {
                        PlayerBadges(
                            badges = playerBadges,
                            modifier = Modifier
                                .padding(vertical = NuvioTheme.spacing.xs)
                                .reportRightEdge("badges", titleRights)
                        )
                    }

                    if (!uiState.releaseYear.isNullOrBlank()) {
                        Text(
                            text = uiState.releaseYear.orEmpty(),
                            modifier = Modifier.reportRightEdge("year", titleRights),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.68f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))

            if (!isLivePlayback) {
                // Progress bar — always LTR regardless of locale
                DisposableEffect(Unit) {
                    onDispose { progressBarClearancePx = 0f }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    // Column: the host stacks the chapter title above the bar.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coordinates ->
                                val rootHeight = coordinates.findRootCoordinates().size.height
                                if (rootHeight > 0) {
                                    progressBarClearancePx =
                                        (rootHeight - coordinates.boundsInRoot().top + subtitleGapPx).coerceAtLeast(0f)
                                }
                            }
                    ) {
                        PlayerControlsProgressBarHost(
                            viewModel = viewModel,
                            chapters = uiState.chapters,
                            showChapterTitle = uiState.showChapterTitle,
                            focusRequester = progressBarFocusRequester,
                            upFocusRequester = progressBarUpFocusRequester,
                            downFocusRequester = playPauseFocusRequester,
                            onUpKey = onHideControls,
                            onFocused = onResetHideTimer,
                            onClick = onPlayPause
                        )
                    }
                }

                Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))
            } else {
                Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))
            }

            // Control buttons row — always LTR regardless of locale
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasEpisodeContext = uiState.currentSeason != null && uiState.currentEpisode != null
                    val hasSubtitleControl = uiState.subtitleTracks.isNotEmpty() || uiState.addonSubtitles.isNotEmpty()
                    val hasAudioControl = uiState.audioTracks.isNotEmpty()
                    val showNextEpisodeButton = uiState.nextEpisode?.hasAired == true &&
                        (uiState.postPlayMode as? PostPlayMode.AutoPlay)?.let {
                            !it.searching && it.countdownSec == null
                        } != false

                    val canPause = uiState.isPlaying || uiState.isExoBufferingWithPlayIntent
                    ControlButton(
                        icon = if (canPause) CinemaGlyphs.Pause else CinemaGlyphs.Play,
                        iconPainter = if (canPause) customPausePainter else customPlayPainter,
                        contentDescription = if (canPause) stringResource(R.string.cd_pause) else stringResource(R.string.cd_play),
                        onClick = onPlayPause,
                        focusRequester = playPauseFocusRequester,
                        upFocusRequester = progressUpTarget,
                        onDownKey = onHideControls,
                        onFocused = onResetHideTimer
                    )

                    if (showNextEpisodeButton) {
                        ControlButton(
                            icon = CinemaGlyphs.SkipNext,
                            contentDescription = stringResource(R.string.next_episode_label),
                            onClick = onPlayNextEpisode,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (hasSubtitleControl) {
                        ControlButton(
                            icon = CinemaGlyphs.Captions,
                            iconPainter = customSubtitlePainter,
                            contentDescription = stringResource(R.string.cd_subtitles),
                            onClick = onShowSubtitleDialog,
                            onLongClick = onToggleSubtitles,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (hasAudioControl) {
                        ControlButton(
                            icon = CinemaGlyphs.Volume,
                            iconPainter = customAudioPainter,
                            contentDescription = stringResource(R.string.cd_audio_tracks),
                            onClick = onShowAudioDialog,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (uiState.chapters.isNotEmpty() && !isLivePlayback) {
                        ControlButton(
                            icon = CinemaGlyphs.Bullets,
                            contentDescription = stringResource(R.string.player_chapters),
                            onClick = onShowChaptersPanel,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    ControlButton(
                        icon = CinemaGlyphs.Swap,
                        iconPainter = customSourcePainter,
                        contentDescription = stringResource(R.string.cd_sources),
                        onClick = onShowSourcesPanel,
                        upFocusRequester = progressUpTarget,
                        onDownKey = onHideControls,
                        onFocused = onResetHideTimer
                    )

                    // In the main row: a disc's extras are easy to miss behind the more-actions button.
                    if (uiState.discTitles.size > 1 && uiState.internalPlayerEngine != InternalPlayerEngine.MVP_PLAYER) {
                        ControlButton(
                            icon = CinemaGlyphs.Disc,
                            contentDescription = stringResource(R.string.player_disc_titles),
                            onClick = onShowDiscTitles,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (hasEpisodeContext) {
                        ControlButton(
                            icon = CinemaGlyphs.Bullets,
                            iconPainter = customEpisodesPainter,
                            contentDescription = stringResource(R.string.cd_episodes),
                            onClick = onShowEpisodesPanel,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer
                        )
                    }

                    if (onShowPartyPanel != null) {
                        ControlButton(
                            icon = CinemaGlyphs.People,
                            contentDescription = stringResource(R.string.party_title),
                            onClick = onShowPartyPanel,
                            upFocusRequester = progressUpTarget,
                            onDownKey = onHideControls,
                            onFocused = onResetHideTimer,
                            contentColor = if (partyActive) NuvioTheme.colors.Secondary else Color.White
                        )
                    }

                    val moreDialogRtl = isRtlLayout()
                    AnimatedVisibility(
                        visible = uiState.showMoreDialog,
                        enter = slideInHorizontally(
                            animationSpec = tween(NuvioMotion.tokens.durations.fast),
                            initialOffsetX = { (it / 2).towardEnd(moreDialogRtl) }
                        ) + fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
                        exit = slideOutHorizontally(
                            animationSpec = tween(160),
                            targetOffsetX = { (it / 2).towardEnd(moreDialogRtl) }
                        ) + fadeOut(animationSpec = tween(160))
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ControlButton(
                                icon = CinemaGlyphs.Gauge,
                                contentDescription = stringResource(R.string.cd_playback_speed),
                                onClick = {
                                    onShowSpeedDialog()
                                },
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            ControlButton(
                                icon = CinemaGlyphs.Aspect,
                                iconPainter = customAspectPainter,
                                contentDescription = stringResource(R.string.cd_aspect_ratio),
                                onClick = {
                                    onToggleAspectRatio()
                                },
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            ControlButton(
                                icon = CinemaGlyphs.Swap,
                                contentDescription = stringResource(R.string.cd_switch_player_engine),
                                onClick = { showEngineSwitchConfirm = true },
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            onOpenInExternalPlayer?.let { openInExternalPlayer ->
                                ControlButton(
                                    icon = CinemaGlyphs.OpenOut,
                                    contentDescription = stringResource(R.string.cd_open_external_player),
                                    onClick = openInExternalPlayer,
                                    upFocusRequester = progressUpTarget,
                                    onDownKey = onHideControls,
                                    onFocused = onResetHideTimer
                                )
                            }
                            ControlButton(
                                icon = CinemaGlyphs.Info,
                                contentDescription = stringResource(R.string.cd_stream_info),
                                onClick = {
                                    onShowStreamInfo()
                                },
                                focusRequester = streamInfoFocusRequester,
                                upFocusRequester = progressUpTarget,
                                onDownKey = onHideControls,
                                onFocused = onResetHideTimer
                            )
                            if (uiState.playbackIssueReportsEnabled) {
                                ReportControlButton(
                                    reportId = uiState.playbackIssueReportId,
                                    showReportId = reportCodeVisible,
                                    onClick = onReportPlaybackIssue,
                                    enabled = uiState.playbackIssueReportStatus != PlaybackIssueReportStatus.Sending &&
                                        uiState.playbackIssueReportStatus != PlaybackIssueReportStatus.Sent,
                                    upFocusRequester = progressUpTarget,
                                    onDownKey = onHideControls,
                                    onFocused = onResetHideTimer
                                )
                            }
                        }
                    }

                    ControlButton(
                        icon = if (uiState.showMoreDialog) {
                            CinemaGlyphs.ChevronLeft
                        } else {
                            CinemaGlyphs.ChevronRight
                        },
                        contentDescription = if (uiState.showMoreDialog) stringResource(R.string.cd_close_more_actions) else stringResource(R.string.cd_more_actions),
                        onClick = onToggleMoreActions,
                        upFocusRequester = progressUpTarget,
                        onDownKey = onHideControls,
                        onFocused = onResetHideTimer
                    )
                }

                // Right side - Time display only
                PlayerControlsTimeTextHost(viewModel = viewModel)
            }
            }
        }
    }

    if (showEngineSwitchConfirm) {
        val targetEngine = if (uiState.internalPlayerEngine == InternalPlayerEngine.MVP_PLAYER) {
            R.string.playback_engine_exoplayer
        } else {
            R.string.playback_engine_mvplayer
        }
        ConfirmDialog(
            title = stringResource(R.string.player_engine_switch_title, stringResource(targetEngine)),
            message = stringResource(R.string.player_engine_switch_message),
            confirmLabel = stringResource(R.string.action_switch),
            onConfirm = {
                showEngineSwitchConfirm = false
                onSwitchPlayerEngine()
            },
            onDismiss = { showEngineSwitchConfirm = false }
        )
    }
}

@Composable
internal fun PlayerControlsProgressBarHost(
    viewModel: PlayerViewModel,
    chapters: List<PlayerChapter>,
    showChapterTitle: Boolean,
    focusRequester: FocusRequester,
    secondFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onUpKey: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val playbackTimeline by viewModel.playbackTimeline.collectAsState()

    if (showChapterTitle) {
        ChapterTitle(chapters = chapters, positionMs = playbackTimeline.currentPosition)
    }
    ProgressBar(
        chapters = chapters,
        currentPosition = playbackTimeline.currentPosition,
        duration = playbackTimeline.duration,
        onSeekPreview = { delta ->
            viewModel.onEvent(PlayerEvent.OnPreviewSeekBy(delta))
        },
        onSeekCommit = {
            viewModel.onEvent(PlayerEvent.OnCommitPreviewSeek)
        },
        focusRequester = focusRequester,
        secondFocusRequester = secondFocusRequester,
        upFocusRequester = upFocusRequester,
        downFocusRequester = downFocusRequester,
        onUpKey = onUpKey,
        onFocused = onFocused,
        onClick = onClick,
        bufferedPosition = playbackTimeline.bufferedPosition
    )
}

@Composable
private fun PlayerControlsTimeTextHost(viewModel: PlayerViewModel) {
    val playbackTimeline by viewModel.playbackTimeline.collectAsState()
    val timeText = if (playbackTimeline.isLive) {
        stringResource(R.string.player_live_watched, formatTime(playbackTimeline.watchedDurationMs))
    } else {
        "${formatTime(playbackTimeline.currentPosition)} / ${formatTime(playbackTimeline.duration)}"
    }

    Text(
        text = timeText,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.9f)
    )
}

@Composable
internal fun ReportControlButton(
    reportId: String?,
    showReportId: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
    upFocusRequester: FocusRequester?,
    onUpKey: (() -> Unit)? = null,
    onDownKey: () -> Unit,
    onFocused: () -> Unit
) {
    Box(contentAlignment = Alignment.Center) {
        ControlButton(
            icon = CinemaGlyphs.Bug,
            contentDescription = stringResource(R.string.player_report_issue),
            onClick = onClick,
            enabled = enabled,
            upFocusRequester = upFocusRequester,
            onUpKey = onUpKey,
            onDownKey = onDownKey,
            onFocused = onFocused
        )
        AnimatedVisibility(
            visible = showReportId && !reportId.isNullOrBlank(),
            enter = fadeIn(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
            exit = fadeOut(animationSpec = tween(NuvioMotion.tokens.durations.fast)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-30).dp)
        ) {
            Text(
                text = reportId.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    iconPainter: Painter? = null,
    contentDescription: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    onUpKey: (() -> Unit)? = null,
    onDownKey: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
    contentColor: Color = Color.White
) {
    var isFocused by remember { mutableStateOf(false) }

    IconButton(
        onClick = onClick,
        onLongClick = onLongClick,
        enabled = enabled,
        modifier = Modifier
            .size(NuvioTheme.spacing.xxxl)
            .then(
                if (focusRequester != null) Modifier.focusRequester(focusRequester)
                else Modifier
            )
            .then(
                if (upFocusRequester != null) {
                    Modifier.focusProperties { up = upFocusRequester }
                } else {
                    Modifier
                }
            )
            .onPreviewKeyEvent { keyEvent ->
                if (
                    onUpKey != null &&
                    keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                ) {
                    onUpKey.invoke()
                    true
                } else if (
                    upFocusRequester != null &&
                    keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                ) {
                    try {
                        upFocusRequester.requestFocus()
                    } catch (_: Exception) {}
                    true
                } else if (
                    onDownKey != null &&
                    keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                    keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                ) {
                    onDownKey.invoke()
                    true
                } else {
                    false
                }
            }
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            },
        colors = IconButtonDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = PlayerFocusStyle.Fill,
            contentColor = contentColor,
            focusedContentColor = Color.White
        ),
        border = IconButtonDefaults.border(
            focusedBorder = Border(border = PlayerFocusStyle.Stroke, shape = CircleShape)
        ),
        shape = IconButtonDefaults.shape(shape = CircleShape)
    ) {
        if (iconPainter != null) {
            Icon(
                painter = iconPainter,
                contentDescription = contentDescription,
                modifier = Modifier.size(NuvioTheme.spacing.xl)
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun ProgressBar(
    currentPosition: Long,
    duration: Long,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: () -> Unit,
    focusRequester: FocusRequester? = null,
    /** For layouts without a play button, where focus meant for that button comes here. */
    secondFocusRequester: FocusRequester? = null,
    upFocusRequester: FocusRequester? = null,
    downFocusRequester: FocusRequester? = null,
    onUpKey: (() -> Unit)? = null,
    onFocused: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    /** Position (ms) up to which content is buffered. Pass 0 to skip the overlay. */
    bufferedPosition: Long = 0L,
    /** Each chapter after the first gets a mark where it starts. */
    chapters: List<PlayerChapter> = emptyList()
) {
    val cinema = LocalCinemaStyle.current
    val accentBrush = if (cinema) SolidColor(Color.White) else NuvioTheme.palette.accentBrush()
    val seekBarLabel = stringResource(R.string.cd_seek_bar)
    val progress = if (duration > 0) {
        (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val bufferedProgress = if (duration > 0 && bufferedPosition > currentPosition) {
        (bufferedPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(100),
        label = "progress"
    )
    val animatedBufferedProgress by animateFloatAsState(
        targetValue = bufferedProgress,
        animationSpec = tween(200),
        label = "bufferedProgress"
    )
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(NuvioTheme.spacing.md)
            .then(
                if (focusRequester != null) Modifier.focusRequester(focusRequester)
                else Modifier
            )
            .then(
                if (secondFocusRequester != null) Modifier.focusRequester(secondFocusRequester)
                else Modifier
            )
            .then(
                if (cinema && onClick != null) {
                    Modifier.pointerInput(onClick) { detectTapGestures { onClick() } }
                } else {
                    Modifier
                }
            )
            .then(
                if (upFocusRequester != null || downFocusRequester != null) {
                    Modifier.focusProperties {
                        upFocusRequester?.let { up = it }
                        downFocusRequester?.let { down = it }
                    }
                } else {
                    Modifier
                }
            )
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused?.invoke()
            }
            .focusable()
            .semantics {
                contentDescription = seekBarLabel
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_UP) {
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT,
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            onSeekCommit()
                            return@onPreviewKeyEvent true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (onClick != null) return@onPreviewKeyEvent true
                        }
                    }
                    return@onPreviewKeyEvent false
                }

                // testing additional key handling for DPAD_LEFT and DPAD_RIGHT to allow seek in focus (check)
                if (keyEvent.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                    when (keyEvent.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_CENTER,
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            if (onClick != null) {
                                // Ignore key-repeat so holding OK doesn't toggle repeatedly.
                                if (keyEvent.nativeKeyEvent.repeatCount == 0) onClick()
                                true
                            } else {
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (downFocusRequester != null) {
                                try {
                                    downFocusRequester.requestFocus()
                                } catch (_: Exception) {
                                }
                                true
                            } else {
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            if (upFocusRequester != null) {
                                try {
                                    upFocusRequester.requestFocus()
                                } catch (_: Exception) {
                                }
                                true
                            } else if (onUpKey != null) {
                                onUpKey.invoke()
                                true
                            } else {
                                false
                            }
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            onSeekPreview(
                                PlayerScrubRates.deltaMsForKeyRepeat(
                                    repeatCount = keyEvent.nativeKeyEvent.repeatCount,
                                    forward = false
                                )
                            )
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            onSeekPreview(
                                PlayerScrubRates.deltaMsForKeyRepeat(
                                    repeatCount = keyEvent.nativeKeyEvent.repeatCount,
                                    forward = true
                                )
                            )
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val cinemaBarHeight by animateDpAsState(
            targetValue = if (isFocused) 10.dp else 5.dp,
            animationSpec = tween(140),
            label = "scrubberHeight"
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(
                    when {
                        cinema -> cinemaBarHeight
                        isFocused -> NuvioTheme.spacing.md
                        else -> NuvioTheme.spacing.sm
                    }
                )
                .clip(RoundedCornerShape(if (cinema) 5.dp else 3.dp))
                .background(
                    if (isFocused) Color.White.copy(alpha = 0.45f)
                    else Color.White.copy(alpha = 0.3f)
                )
                .playerProgressFill(
                    progress = { animatedProgress },
                    bufferedProgress = { animatedBufferedProgress },
                    bufferedColor = if (cinema) Color.White else NuvioTheme.colors.Secondary,
                    playedBrush = accentBrush,
                    radius = if (cinema) 5.dp else 3.dp
                )
                // Chapter marks, drawn over the fill.
                .drawBehind {
                    if (chapters.isNotEmpty() && duration > 0) {
                        val markWidth = 2.dp.toPx()
                        chapters.forEach { chapter ->
                            val fraction = chapter.startMs.toFloat() / duration.toFloat()
                            if (fraction <= 0f || fraction >= 1f) return@forEach
                            drawRect(
                                color = Color.Black.copy(alpha = 0.6f),
                                topLeft = Offset(size.width * fraction - markWidth / 2f, 0f),
                                size = Size(markWidth, size.height)
                            )
                        }
                    }
                }
        )
    }
}

/** The name of the chapter at [positionMs], or "Chapter N" when the file gives it none. */
@Composable
private fun ChapterTitle(chapters: List<PlayerChapter>, positionMs: Long) {
    val index = PlayerChapters.indexAt(chapters, positionMs)
    if (index < 0) return
    Text(
        text = chapters[index].title ?: stringResource(R.string.player_chapter_number, index + 1),
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.9f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = NuvioTheme.spacing.xs)
    )
}

@Composable
private fun SeekOverlay(
    currentPosition: Long,
    duration: Long,
    bufferedPosition: Long = 0L,
    chapters: List<PlayerChapter> = emptyList(),
    showChapterTitle: Boolean = true
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = NuvioTheme.spacing.xxl,
                vertical = NuvioTheme.spacing.xl
            )
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            if (showChapterTitle) {
                ChapterTitle(chapters = chapters, positionMs = currentPosition)
            }
            ProgressBar(
                currentPosition = currentPosition,
                duration = duration,
                onSeekPreview = {},
                onSeekCommit = {},
                bufferedPosition = bufferedPosition,
                chapters = chapters
            )

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${formatTime(currentPosition)} / ${formatTime(duration)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
        }
    }
}

@Composable
private fun SeekOverlayHost(
    viewModel: PlayerViewModel,
    chapters: List<PlayerChapter>,
    showChapterTitle: Boolean
) {
    val playbackTimeline by viewModel.playbackTimeline.collectAsState()

    SeekOverlay(
        currentPosition = playbackTimeline.currentPosition,
        duration = playbackTimeline.duration,
        bufferedPosition = playbackTimeline.bufferedPosition,
        chapters = chapters,
        showChapterTitle = showChapterTitle
    )
}

@Composable
private fun PlayerClockOverlay(
    currentPosition: Long,
    duration: Long,
    playbackSpeed: Float,
    isLive: Boolean = false
) {
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    val context = LocalContext.current
    val timeFormatter = remember(context) { DateFormat.getTimeFormat(context) }

    LaunchedEffect(Unit) {
        while (true) {
            val current = System.currentTimeMillis()
            nowMs = current
            val delayMs = (1_000L - (current % 1_000L)).coerceAtLeast(250L)
            delay(delayMs)
        }
    }

    val effectiveSpeed = playbackSpeed.takeIf { it > 0f } ?: 1f
    val remainingMediaMs = (duration - currentPosition).coerceAtLeast(0L)
    val remainingMs = kotlin.math.ceil(remainingMediaMs.toDouble() / effectiveSpeed.toDouble()).toLong()
    val endTimeText = if (duration > 0L) {
        timeFormatter.format(Date(nowMs + remainingMs))
    } else {
        "--:--"
    }

    Column(
        modifier = Modifier
            .padding(horizontal = NuvioTheme.spacing.xxs, vertical = NuvioTheme.spacing.xxs),
        horizontalAlignment = Alignment.End
    ) {
        Text(
            text = timeFormatter.format(Date(nowMs)),
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = Color.White.copy(alpha = 0.96f)
        )
        if (!isLive) {
            Text(
                text = stringResource(R.string.player_ends_at, endTimeText),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 10.sp),
                color = Color.White.copy(alpha = 0.78f)
            )
        }
    }
}

@Composable
private fun PlayerClockOverlayHost(viewModel: PlayerViewModel, playbackSpeed: Float) {
    val playbackTimeline by viewModel.playbackTimeline.collectAsState()

    PlayerClockOverlay(
        currentPosition = playbackTimeline.currentPosition,
        duration = playbackTimeline.duration,
        playbackSpeed = playbackSpeed,
        isLive = playbackTimeline.isLive
    )
}

@Composable
private fun SubtitleTimingDialogHost(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    subtitleDelayMs: Int,
    selectedAddonSubtitle: Subtitle?,
    cues: List<SubtitleSyncCue>,
    capturedVideoMs: Long?,
    statusMessage: String?,
    errorMessage: String?,
    isLoadingCues: Boolean,
    onCaptureNow: () -> Unit,
    onCueSelected: (SubtitleSyncCue) -> Unit
) {
    val playbackTimeline by viewModel.playbackTimeline.collectAsState()

    SubtitleTimingDialog(
        modifier = modifier,
        currentPositionMs = playbackTimeline.currentPosition,
        subtitleDelayMs = subtitleDelayMs,
        selectedAddonSubtitle = selectedAddonSubtitle,
        cues = cues,
        capturedVideoMs = capturedVideoMs,
        statusMessage = statusMessage,
        errorMessage = errorMessage,
        isLoadingCues = isLoadingCues,
        onCaptureNow = onCaptureNow,
        onCueSelected = onCueSelected
    )
}

@Composable
private fun AspectRatioIndicator(text: String) {
    val customAspectPainter = rememberRawSvgPainter(R.raw.ic_player_aspect_ratio)

    // Floating pill indicator for aspect ratio changes
    Row(
        modifier = Modifier
            .background(
                color = Color.Black.copy(alpha = 0.85f),
                shape = RoundedCornerShape(NuvioTheme.spacing.xl)
            )
            .padding(horizontal = 20.dp, vertical = NuvioTheme.spacing.md),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Icon background circle
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(
                    color = Color(0xFF3B3B3B),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = customAspectPainter,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.width(NuvioTheme.spacing.md))

        // Text
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = Color.White
        )
    }
}

@Composable
private fun StreamSourceIndicator(text: String) {
    Row(
        modifier = Modifier
            .background(
                color = Color.Black.copy(alpha = 0.82f),
                shape = RoundedCornerShape(20.dp)
            )
            .padding(horizontal = 14.dp, vertical = NuvioTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PlayerEngineSwitchIndicator(
    title: String,
    message: String
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.86f))
            .padding(horizontal = 22.dp, vertical = NuvioTheme.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = CinemaGlyphs.Swap,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
        }

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))

        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.92f),
            textAlign = TextAlign.Center
        )
    }
}

private enum class SubtitleDelayFocusTarget {
    SLIDER,
    RESET,
    SYNC_LINE
}

@Composable
private fun SubtitleDelayOverlay(
    subtitleDelayMs: Int,
    isResetButtonFocused: Boolean,
    isSyncLineButtonFocused: Boolean,
    isSliderFocused: Boolean,
    onResetDelay: () -> Unit,
    onDelayChange: (Int) -> Unit = {},
    onOpenSyncByLine: () -> Unit,
    resetFocusRequester: FocusRequester,
    syncLineFocusRequester: FocusRequester,
    onResetFocused: () -> Unit = {},
    onSyncLineFocused: () -> Unit = {}
) {
    val fraction = ((subtitleDelayMs - SUBTITLE_DELAY_MIN_MS).toFloat() /
        (SUBTITLE_DELAY_MAX_MS - SUBTITLE_DELAY_MIN_MS).toFloat()).coerceIn(0f, 1f)
    val sliderAccent = if (isSliderFocused) Color(0xFF4AA3FF) else Color.White
    val latestOnDelayChange by rememberUpdatedState(onDelayChange)

    Column(
        modifier = Modifier
            .fillMaxWidth(0.6f)
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xCC0F0F0F))
            .padding(horizontal = 26.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.player_subtitle_delay),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
            Text(
                text = formatSubtitleDelay(subtitleDelayMs).keepLtr(),
                style = MaterialTheme.typography.titleLarge,
                color = Color.White.copy(alpha = 0.95f)
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(NuvioTheme.spacing.xl)
                // Touch: tap or drag anywhere on the track to scrub the
                // delay (the slider was D-pad-only before). Snapped to the
                // same 100ms step the remote uses.
                .pointerInput(Unit) {
                    fun targetFromX(x: Float): Int {
                        val f = if (size.width > 0) (x / size.width).coerceIn(0f, 1f) else 0f
                        val raw = SUBTITLE_DELAY_MIN_MS + f * (SUBTITLE_DELAY_MAX_MS - SUBTITLE_DELAY_MIN_MS)
                        return ((raw / SUBTITLE_DELAY_STEP_MS).roundToInt() * SUBTITLE_DELAY_STEP_MS)
                            .coerceIn(SUBTITLE_DELAY_MIN_MS, SUBTITLE_DELAY_MAX_MS)
                    }
                    detectTapGestures { offset -> latestOnDelayChange(targetFromX(offset.x)) }
                }
                .pointerInput(Unit) {
                    fun targetFromX(x: Float): Int {
                        val f = if (size.width > 0) (x / size.width).coerceIn(0f, 1f) else 0f
                        val raw = SUBTITLE_DELAY_MIN_MS + f * (SUBTITLE_DELAY_MAX_MS - SUBTITLE_DELAY_MIN_MS)
                        return ((raw / SUBTITLE_DELAY_STEP_MS).roundToInt() * SUBTITLE_DELAY_STEP_MS)
                            .coerceIn(SUBTITLE_DELAY_MIN_MS, SUBTITLE_DELAY_MAX_MS)
                    }
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        latestOnDelayChange(targetFromX(change.position.x))
                    }
                }
        ) {
            val thumbWidth = 22.dp
            val thumbOffset = (maxWidth - thumbWidth) * fraction

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(NuvioTheme.spacing.xs)
                    .clip(RoundedCornerShape(NuvioTheme.radii.xxs))
                    .align(AbsoluteAlignment.CenterLeft)
                    .background(Color.White.copy(alpha = 0.15f))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(5) { index ->
                    val tickHeight = if (index == 2) 13.dp else 9.dp
                    Box(
                        modifier = Modifier
                            .width(NuvioTheme.spacing.hairline)
                            .height(tickHeight)
                            .background(sliderAccent.copy(alpha = if (isSliderFocused) 0.52f else 0.22f))
                    )
                }
            }

            Box(
                modifier = Modifier
                    .absoluteOffset(x = thumbOffset)
                    .align(AbsoluteAlignment.CenterLeft)
                    .width(thumbWidth)
                    .height(NuvioTheme.spacing.sm)
                    .clip(RoundedCornerShape(NuvioTheme.radii.sm))
                    .background(sliderAccent.copy(alpha = 0.95f))
            )
        }

        Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Card(
                onClick = onResetDelay,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(resetFocusRequester)
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused) {
                            onResetFocused()
                        }
                    },
                colors = CardDefaults.colors(
                    containerColor = if (isResetButtonFocused) PlayerFocusStyle.Fill else Color.Transparent,
                    focusedContainerColor = PlayerFocusStyle.Fill
                ),
                border = CardDefaults.border(focusedBorder = Border(PlayerFocusStyle.Stroke)),
            shape = CardDefaults.shape(PlayerFocusStyle.Pill)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.subtitle_delay_reset),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }

            Card(
                onClick = onOpenSyncByLine,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(syncLineFocusRequester)
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused) {
                            onSyncLineFocused()
                        }
                    },
                colors = CardDefaults.colors(
                    containerColor = if (isSyncLineButtonFocused) PlayerFocusStyle.Fill else Color.Transparent,
                    focusedContainerColor = PlayerFocusStyle.Fill
                ),
                border = CardDefaults.border(focusedBorder = Border(PlayerFocusStyle.Stroke)),
            shape = CardDefaults.shape(PlayerFocusStyle.Pill)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.player_sync_line),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingIssueReportAction(
    elapsedMs: Long,
    reportStatus: PlaybackIssueReportStatus,
    reportId: String?,
    reportError: String?,
    onReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(NuvioTheme.radii.lg))
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        val reportMessage = when (reportStatus) {
            PlaybackIssueReportStatus.Sent -> stringResource(R.string.player_report_issue_sent, reportId.orEmpty())
            PlaybackIssueReportStatus.Failed -> reportError ?: stringResource(R.string.player_report_issue_failed)
            PlaybackIssueReportStatus.Sending -> stringResource(R.string.player_report_issue_sending)
            PlaybackIssueReportStatus.Idle -> {
                val elapsedSeconds = (elapsedMs / 1000L).coerceAtLeast(1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                context.resources.getQuantityString(
                    R.plurals.player_report_loading_issue_prompt,
                    elapsedSeconds,
                    elapsedSeconds
                )
            }
        }
        Text(
            text = reportMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.86f),
            textAlign = TextAlign.Center
        )
        DialogButton(
            text = when (reportStatus) {
                PlaybackIssueReportStatus.Sending -> stringResource(R.string.player_report_issue_sending_button)
                PlaybackIssueReportStatus.Sent -> stringResource(R.string.player_report_issue_sent_button)
                else -> stringResource(R.string.player_report_loading_issue)
            },
            onClick = onReport,
            isPrimary = false,
            enabled = reportStatus != PlaybackIssueReportStatus.Sending &&
                reportStatus != PlaybackIssueReportStatus.Sent,
            modifier = Modifier.focusRequester(focusRequester)
        )
    }
}

@Composable
private fun ErrorOverlay(
    message: String,
    showPlayWithoutAudioAction: Boolean = false,
    onPlayWithoutAudio: (() -> Unit)? = null,
    showSwitchToMpvAction: Boolean = false,
    onSwitchToMpv: (() -> Unit)? = null,
    showReportAction: Boolean,
    reportStatus: PlaybackIssueReportStatus,
    reportId: String?,
    reportError: String?,
    offline: Boolean = false,
    onReport: () -> Unit,
    onBack: () -> Unit
) {
    val exitFocusRequester = remember { FocusRequester() }
    val reportFocusRequester = remember { FocusRequester() }
    val mpvFocusRequester = remember { FocusRequester() }
    val playWithoutAudioFocusRequester = remember { FocusRequester() }
    val onSwitchMpvAction = onSwitchToMpv.takeIf { showSwitchToMpvAction && !offline }
    val onPlayWithoutAudioAction = onPlayWithoutAudio.takeIf { showPlayWithoutAudioAction && !offline }
    val targetFocusRequester = when {
        onPlayWithoutAudioAction != null -> playWithoutAudioFocusRequester
        onSwitchMpvAction != null -> mpvFocusRequester
        else -> exitFocusRequester
    }

    var targetButtonPlaced by remember(onSwitchMpvAction != null, onPlayWithoutAudioAction != null) {
        mutableStateOf(false)
    }
    var mpvFocused by remember(onSwitchMpvAction != null) { mutableStateOf(false) }
    var reportFocused by remember(onSwitchMpvAction != null) { mutableStateOf(false) }
    var playWithoutAudioFocused by remember(onPlayWithoutAudioAction != null) { mutableStateOf(false) }
    var exitFocused by remember(onSwitchMpvAction != null) { mutableStateOf(false) }
    val hasOverlayFocus = mpvFocused || reportFocused || playWithoutAudioFocused || exitFocused

    LaunchedEffect(targetButtonPlaced, onSwitchMpvAction != null, onPlayWithoutAudioAction != null) {
        if (!targetButtonPlaced) return@LaunchedEffect
        val focused = targetFocusRequester.requestFocusAfterFrames(frames = 0)
        if (!focused) {
            targetFocusRequester.requestFocusAfterFrames(frames = 2)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.9f))
            .zIndex(3f)
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                val isDirection = when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT -> true
                    else -> false
                }
                if (!isDirection || hasOverlayFocus) return@onPreviewKeyEvent false
                runCatching { targetFocusRequester.requestFocus() }.isSuccess
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.focusGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            Text(
                text = stringResource(if (offline) R.string.network_offline_title else R.string.player_error_title),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White
            )

            Text(
                text = if (offline) stringResource(R.string.network_offline_message) else message,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = NuvioTheme.spacing.xxl)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )

            Spacer(modifier = Modifier.height(NuvioTheme.spacing.lg))

            val reportMessage = when (reportStatus) {
                PlaybackIssueReportStatus.Idle -> null
                PlaybackIssueReportStatus.Sending -> stringResource(R.string.player_report_issue_sending)
                PlaybackIssueReportStatus.Sent -> stringResource(R.string.player_report_issue_sent, reportId.orEmpty())
                PlaybackIssueReportStatus.Failed -> reportError ?: stringResource(R.string.player_report_issue_failed)
            }
            if (showReportAction && reportMessage != null) {
                Text(
                    text = reportMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (reportStatus) {
                        PlaybackIssueReportStatus.Sent -> NuvioTheme.colors.Secondary
                        PlaybackIssueReportStatus.Failed -> Color(0xFFFF8A80)
                        else -> Color.White.copy(alpha = 0.7f)
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = NuvioTheme.spacing.xxl)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onPlayWithoutAudioAction != null) {
                    PlayerOverlayButton(
                        text = stringResource(R.string.player_play_without_audio),
                        onClick = onPlayWithoutAudioAction,
                        primary = onSwitchMpvAction == null,
                        modifier = Modifier
                            .focusRequester(playWithoutAudioFocusRequester)
                            .onPlaced { targetButtonPlaced = true }
                            .onFocusChanged { playWithoutAudioFocused = it.isFocused }
                            .focusProperties {
                                if (onSwitchMpvAction != null) start = mpvFocusRequester
                                end = if (showReportAction && !offline) reportFocusRequester else exitFocusRequester
                            }
                    )
                }
                if (onSwitchMpvAction != null) {
                    PlayerOverlayButton(
                        text = stringResource(R.string.player_switch_to_mpv),
                        onClick = onSwitchMpvAction,
                        primary = true,
                        modifier = Modifier
                            .focusRequester(mpvFocusRequester)
                            .onPlaced { targetButtonPlaced = true }
                            .onFocusChanged { mpvFocused = it.isFocused }
                            .focusProperties {
                                end = when {
                                    onPlayWithoutAudioAction != null -> playWithoutAudioFocusRequester
                                    (showReportAction && !offline) -> reportFocusRequester
                                    else -> exitFocusRequester
                                }
                            }
                    )
                }
                if (showReportAction && !offline) {
                    PlayerOverlayButton(
                        text = when (reportStatus) {
                            PlaybackIssueReportStatus.Sending -> stringResource(R.string.player_report_issue_sending_button)
                            PlaybackIssueReportStatus.Sent -> stringResource(R.string.player_report_issue_sent_button)
                            else -> stringResource(R.string.player_report_issue)
                        },
                        onClick = onReport,
                        primary = false,
                        enabled = reportStatus != PlaybackIssueReportStatus.Sending &&
                            reportStatus != PlaybackIssueReportStatus.Sent,
                        modifier = Modifier
                            .focusRequester(reportFocusRequester)
                            .onFocusChanged { reportFocused = it.isFocused }
                            .focusProperties {
                                start = when {
                                    onPlayWithoutAudioAction != null -> playWithoutAudioFocusRequester
                                    onSwitchMpvAction != null -> mpvFocusRequester
                                    else -> FocusRequester.Default
                                }
                                end = exitFocusRequester
                            }
                    )
                }
                PlayerOverlayButton(
                    text = stringResource(R.string.player_go_back),
                    onClick = onBack,
                    primary = onSwitchMpvAction == null,
                    modifier = Modifier
                        .focusRequester(exitFocusRequester)
                        .onPlaced {
                            if (onSwitchMpvAction == null && onPlayWithoutAudioAction == null) {
                                targetButtonPlaced = true
                            }
                        }
                        .onFocusChanged { exitFocused = it.isFocused }
                        .focusProperties {
                            start = when {
                                (showReportAction && !offline) -> reportFocusRequester
                                onPlayWithoutAudioAction != null -> playWithoutAudioFocusRequester
                                onSwitchMpvAction != null -> mpvFocusRequester
                                else -> FocusRequester.Default
                            }
                        }
                )
            }
        }
    }
}

@Composable
internal fun PlayerOverlayButton(
    text: String,
    onClick: () -> Unit,
    primary: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    // One foundation clickable drives every input: finger tap / mouse pointer
    // up and D-pad Enter/Space while focused. The previous tv-material Button
    // only responded reliably to the TV remote path on touch screens, leaving
    // error-dialog buttons (Go Back etc.) dead to touch. Callers keep their
    // focusRequester / focusProperties / onFocusChanged via [modifier], which
    // stays outermost so D-pad traversal and auto-focus are unchanged.
    val shape = RoundedCornerShape(NuvioTheme.spacing.xxl)
    var focused by remember { mutableStateOf(false) }
    val containerColor = when {
        !enabled -> Color.Transparent
        focused -> PlayerFocusStyle.Fill
        primary -> PlayerFocusStyle.Selected
        else -> Color.Transparent
    }
    val contentColor = if (enabled) Color.White else Color.White.copy(alpha = 0.38f)
    Box(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(containerColor, shape)
            .border(
                if (focused) PlayerFocusStyle.Stroke
                else BorderStroke(0.dp, Color.Transparent),
                shape
            )
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = text, onClick = onClick)
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpeedSelectionDialog(
    currentSpeed: Float,
    onSpeedSelected: (Float) -> Unit,
    onDismiss: () -> Unit,
    brightness: Float = 1f,
    windowedOverlayModifier: Modifier? = null,
    windowedMaxWidth: Dp = Dp.Unspecified,
    windowedMaxHeight: Dp = Dp.Unspecified
) {
    val selectedIndex = remember(currentSpeed) {
        PLAYBACK_SPEEDS.indices.minByOrNull { index ->
            abs(PLAYBACK_SPEEDS[index] - currentSpeed)
        } ?: 0
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val speedFocusRequesters = remember {
        PLAYBACK_SPEEDS.map { FocusRequester() }
    }

    LaunchedEffect(selectedIndex) {
        runCatching { speedFocusRequesters[selectedIndex].requestFocus() }
    }

    NuvioDialogWindow(
        onDismissRequest = onDismiss,
        windowedOverlayModifier = windowedOverlayModifier,
        windowedMaxWidth = windowedMaxWidth,
        windowedMaxHeight = windowedMaxHeight
    ) {
        // The dialog is its own window, so the player's controls dim does not reach it.
        Box(
            modifier = Modifier
                .playerControlsBrightness(brightness)
                .widthIn(max = 300.dp)
                .fillMaxWidth()
                .cinemaPopIn()
                .clip(RoundedCornerShape(NuvioTheme.radii.xl))
                .overVideoPanel(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(NuvioTheme.radii.xl))
        ) {
            Column(
                modifier = Modifier.padding(NuvioTheme.spacing.xl)
            ) {
                Text(
                    text = stringResource(R.string.player_speed_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier.padding(bottom = NuvioTheme.spacing.lg)
                )

                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                    contentPadding = PaddingValues(top = NuvioTheme.spacing.xs)
                ) {
                    itemsIndexed(PLAYBACK_SPEEDS) { index, speed ->
                        SpeedItem(
                            modifier = Modifier.focusRequester(speedFocusRequesters[index]),
                            speed = speed,
                            isSelected = speed == currentSpeed,
                            onClick = { onSpeedSelected(speed) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscTitlesDialog(
    titles: List<DiscTitle>,
    currentTitle: String?,
    onTitleSelected: (String) -> Unit,
    onDismiss: () -> Unit,
    windowedOverlayModifier: Modifier? = null,
    windowedMaxWidth: Dp = Dp.Unspecified,
    windowedMaxHeight: Dp = Dp.Unspecified
) {
    val selectedIndex = remember(titles, currentTitle) {
        titles.indexOfFirst { it.name == currentTitle }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedIndex)
    val focusRequesters = remember(titles.size) { titles.map { FocusRequester() } }

    LaunchedEffect(selectedIndex) {
        runCatching { focusRequesters[selectedIndex].requestFocus() }
    }

    NuvioDialogWindow(
        onDismissRequest = onDismiss,
        windowedOverlayModifier = windowedOverlayModifier,
        windowedMaxWidth = windowedMaxWidth,
        windowedMaxHeight = windowedMaxHeight
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .cinemaPopIn()
                .clip(RoundedCornerShape(NuvioTheme.radii.xl))
                .overVideoPanel(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(NuvioTheme.radii.xl))
        ) {
            Column(
                modifier = Modifier.padding(NuvioTheme.spacing.xl)
            ) {
                Text(
                    text = stringResource(R.string.player_disc_titles),
                    style = MaterialTheme.typography.headlineSmall,
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier.padding(bottom = NuvioTheme.spacing.lg)
                )

                LazyColumn(
                    // A disc can carry many titles: the list scrolls within the screen.
                    modifier = Modifier.heightIn(max = 380.dp),
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
                    // Room for the focused card's border at either end of the list.
                    contentPadding = PaddingValues(vertical = NuvioTheme.spacing.sm)
                ) {
                    itemsIndexed(titles) { index, title ->
                        DiscTitleItem(
                            modifier = Modifier.focusRequester(focusRequesters[index]),
                            title = title,
                            isSelected = title.name == currentTitle,
                            onClick = { onTitleSelected(title.name) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscTitleItem(
    modifier: Modifier = Modifier,
    title: DiscTitle,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        border = CardDefaults.border(focusedBorder = Border(PlayerFocusStyle.Stroke)),
        colors = CardDefaults.colors(
            containerColor = if (isSelected) PlayerFocusStyle.Selected else Color.Transparent,
            focusedContainerColor = PlayerFocusStyle.Fill
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(NuvioTheme.radii.sm))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(NuvioTheme.spacing.lg),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val minutes = (title.durationMs / 60_000L).toInt()
                Text(
                    text = if (title.isFeature) {
                        stringResource(R.string.player_disc_title_feature, minutes)
                    } else {
                        stringResource(R.string.player_disc_title_extra, minutes)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = NuvioTheme.colors.TextPrimary
                )
                val details = buildList {
                    add(title.name.substringBeforeLast('.'))
                    add(pluralStringResource(R.plurals.player_disc_title_clips, title.clipCount, title.clipCount))
                    if (title.audioLanguages.isNotEmpty()) {
                        add(title.audioLanguages.joinToString(", ") { it.uppercase(Locale.ROOT) })
                    }
                    if (title.subtitleLanguages.isNotEmpty()) {
                        add(stringResource(R.string.player_disc_title_subtitles, title.subtitleLanguages.joinToString(", ") { it.uppercase(Locale.ROOT) }))
                    }
                }
                Text(
                    text = details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = NuvioTheme.colors.TextSecondary,
                    maxLines = 2
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = CinemaGlyphs.Tick,
                    contentDescription = null,
                    tint = NuvioTheme.colors.Primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun MoreActionsDialog(
    onPlaybackSpeed: () -> Unit,
    onToggleAspectRatio: () -> Unit,
    onOpenInExternalPlayer: () -> Unit,
    onDismiss: () -> Unit,
    windowedOverlayModifier: Modifier? = null,
    windowedMaxWidth: Dp = Dp.Unspecified,
    windowedMaxHeight: Dp = Dp.Unspecified
) {
    NuvioDialogWindow(
        onDismissRequest = onDismiss,
        windowedOverlayModifier = windowedOverlayModifier,
        windowedMaxWidth = windowedMaxWidth,
        windowedMaxHeight = windowedMaxHeight
    ) {
        Box(
            modifier = Modifier
                .width(360.dp)
                .cinemaPopIn()
                .clip(RoundedCornerShape(NuvioTheme.radii.xl))
                .overVideoPanel(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(NuvioTheme.radii.xl))
        ) {
            Column(
                modifier = Modifier.padding(NuvioTheme.spacing.xl),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.player_more_actions_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = NuvioTheme.colors.TextPrimary,
                    modifier = Modifier.padding(bottom = NuvioTheme.spacing.sm)
                )

                MoreActionItem(
                    text = stringResource(R.string.player_more_speed),
                    onClick = onPlaybackSpeed
                )
                MoreActionItem(
                    text = stringResource(R.string.player_more_aspect_ratio),
                    onClick = onToggleAspectRatio
                )
                MoreActionItem(
                    text = stringResource(R.string.player_more_open_external),
                    onClick = onOpenInExternalPlayer
                )
            }
        }
    }
}

@Composable
private fun MoreActionItem(
    text: String,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused },
        border = CardDefaults.border(focusedBorder = Border(PlayerFocusStyle.Stroke)),
        colors = CardDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = PlayerFocusStyle.Fill
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(10.dp))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = 14.dp)
        )
    }
}

@Composable
private fun SpeedItem(
    modifier: Modifier = Modifier,
    speed: Float,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused },
        border = CardDefaults.border(focusedBorder = Border(PlayerFocusStyle.Stroke)),
        colors = CardDefaults.colors(
            containerColor = if (isSelected) PlayerFocusStyle.Selected else Color.Transparent,
            focusedContainerColor = PlayerFocusStyle.Fill
        ),
        shape = CardDefaults.shape(shape = RoundedCornerShape(NuvioTheme.radii.sm))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(NuvioTheme.spacing.lg),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (speed == 1f) stringResource(R.string.player_speed_normal) else "${speed}x",
                style = MaterialTheme.typography.bodyLarge,
                color = if (isSelected) NuvioTheme.colors.Primary else NuvioTheme.colors.TextPrimary
            )

            if (isSelected) {
                Icon(
                    imageVector = CinemaGlyphs.Tick,
                    contentDescription = stringResource(R.string.cd_selected),
                    tint = NuvioTheme.colors.Secondary,
                    modifier = Modifier.size(NuvioTheme.spacing.xl)
                )
            }
        }
    }
}

@Composable
internal fun DialogButton(
    text: String,
    onClick: () -> Unit,
    isPrimary: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.colors(
            containerColor = if (isPrimary) PlayerFocusStyle.Selected else Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = PlayerFocusStyle.Fill,
            focusedContentColor = Color.White
        ),
        border = ButtonDefaults.border(
            focusedBorder = Border(
                border = PlayerFocusStyle.Stroke,
                shape = PlayerFocusStyle.Pill
            )
        ),
        shape = ButtonDefaults.shape(PlayerFocusStyle.Pill),
        scale = ButtonDefaults.scale(focusedScale = 1f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun partyNoticeText(notice: PartyNotice): String = when (notice.action) {
    PartyAction.Paused -> stringResource(R.string.party_action_paused, notice.name)
    PartyAction.Resumed -> stringResource(R.string.party_action_resumed, notice.name)
    PartyAction.Seeked -> stringResource(R.string.party_action_seeked, notice.name, formatTime(notice.positionMs))
    PartyAction.Speed -> stringResource(R.string.party_action_speed, notice.name, formatSpeedLabel(notice.rate))
}

internal fun formatSpeedLabel(rate: Float): String =
    if (rate % 1f == 0f) "${rate.toInt()}x" else "${rate}x"

internal fun formatTime(millis: Long): String {
    if (millis <= 0) return "0:00"

    val hours = TimeUnit.MILLISECONDS.toHours(millis)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(millis) % 60
    val seconds = TimeUnit.MILLISECONDS.toSeconds(millis) % 60

    return if (hours > 0) {
        String.format("%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%d:%02d", minutes, seconds)
    }
}

private fun formatSubtitleDelay(delayMs: Int): String {
    return String.format(Locale.US, "%+.3fs", delayMs / 1000f)
}

/**
 * Buffering indicator extracted into its own composable to isolate
 * recomposition scope. When [isBuffering] toggles, only this subtree
 * is recomposed — the rest of [PlayerScreen] is skipped by Compose.
 */
@Composable
private fun PlayerBufferingIndicator(
    isBuffering: Boolean,
    showLoadingOverlay: Boolean,
    suppressForSeek: Boolean = false,
    isTorrentStream: Boolean,
    torrentBufferingMessage: String?,
    torrentBufferingProgress: Float,
    modifier: Modifier = Modifier
) {
    // Seek-caused buffering (+/-10s, scrub) keeps the last frame silently:
    // no centre spinner flash. Real stalls still show it once the seek
    // flag clears (READY never came / failsafe timeout).
    if (!isBuffering || showLoadingOverlay || suppressForSeek) return

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        if (isTorrentStream && torrentBufferingMessage != null) {
            // Torrent rebuffer: spinner + download stats + progress bar
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LoadingIndicator()
                Spacer(modifier = Modifier.height(NuvioTheme.spacing.md))
                Text(
                    text = torrentBufferingMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f)
                )
                if (torrentBufferingProgress > 0f) {
                    Spacer(modifier = Modifier.height(NuvioTheme.spacing.sm))
                    Box(
                        modifier = Modifier
                            .width(200.dp)
                            .height(3.dp)
                            .background(
                                color = Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(NuvioTheme.radii.xxs)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(torrentBufferingProgress.coerceIn(0f, 1f))
                                .height(3.dp)
                                .background(
                                    color = Color.White.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(NuvioTheme.radii.xxs)
                                )
                        )
                    }
                }
            }
        } else {
            LoadingIndicator()
        }
    }
}

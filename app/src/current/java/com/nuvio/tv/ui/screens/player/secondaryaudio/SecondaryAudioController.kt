@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player.secondaryaudio

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.nuvio.tv.core.player.audioLanguageLabelForCode
import com.nuvio.tv.core.player.autoPlaySearchableText
import com.nuvio.tv.core.player.normalizeOriginalAudioLanguageCode
import com.nuvio.tv.core.streams.StreamRankingFacts
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.ui.screens.player.AudioOutputRouteDetector
import com.nuvio.tv.ui.screens.player.GainAudioProcessor
import com.nuvio.tv.ui.screens.player.PlayerPlaybackNetworking
import com.nuvio.tv.ui.screens.player.PlayerRuntimeController
import com.nuvio.tv.ui.screens.player.TrackInfo
import com.nuvio.tv.ui.screens.player.isPartyControlLocked
import com.nuvio.tv.ui.screens.player.audiosync.PlaybackAudioTap
import com.nuvio.tv.ui.screens.player.audiosync.PlaybackPcmListener
import com.nuvio.tv.ui.screens.player.loadSourceStreams
import com.nuvio.tv.ui.screens.player.selectAudioTrack
import com.nuvio.tv.ui.screens.player.rememberAudioSelection
import com.nuvio.tv.ui.screens.player.onEvent
import com.nuvio.tv.ui.screens.player.PlayerEvent
import com.nuvio.tv.core.player.streamSizeBytesOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

internal enum class DonorStatus { SEARCHING, AVAILABLE, LOADING, READY, NOT_FOUND }

internal enum class SyncStatus { MATCHING, SYNCED, UNSYNCED, MANUAL }

internal data class SecondaryAudioEntry(
    val code: String,
    val label: String,
    val status: DonorStatus,
    val loadedSeconds: Int = 0
)

internal data class SecondaryAudioState(
    val entries: List<SecondaryAudioEntry> = emptyList(),
    /** Language being heard instead of the file's own audio; null when the file's audio plays. */
    val activeCode: String? = null,
    val sync: SyncStatus = SyncStatus.MATCHING,
    val autoOffsetMs: Long = 0,
    /** Manual correction on top of the automatic one; positive makes the audio later. */
    val userDelayMs: Long = 0,
    val buffering: Boolean = false,
    /** The video is waiting for this audio to load. */
    val holding: Boolean = false
)

/** Lets the main player's audio sink, built before anyone listens, feed the sync. */
internal object SecondaryAudioTaps {
    @Volatile
    var main: PlaybackPcmListener? = null

    fun wrapAudioSink(sink: AudioSink): AudioSink = PlaybackAudioTap(sink, object : PlaybackPcmListener {
        override fun wantsPlaybackPcm(mediaTimeUs: Long, durationUs: Long): Boolean =
            main?.wantsPlaybackPcm(mediaTimeUs, durationUs) == true

        override fun onPlaybackPcm(mono: FloatArray, frames: Int, sampleRate: Int, mediaTimeUs: Long) {
            main?.onPlaybackPcm(mono, frames, sampleRate, mediaTimeUs)
        }
    })
}

/**
 * Plays the picture of the chosen stream with the audio of another stream of the same title. A
 * second, audio-only player is kept beside the main one, which is muted but otherwise untouched.
 * Everything runs from one loop that watches the main player, so nothing here can change how the
 * video itself is loaded or played. All members are used on the main thread, except the recorders.
 */
internal class SecondaryAudioController(private val runtime: PlayerRuntimeController) {
    private class Donor(
        val code: String,
        val url: String,
        val headers: Map<String, String>,
        /** Null for a remembered stream, which is only ever used for its sound. */
        val stream: Stream?,
        val player: ExoPlayer,
        val startedAtMs: Long,
        var ready: Boolean = false,
        var trackChosen: Boolean = false
    )

    private val _state = MutableStateFlow(SecondaryAudioState())
    val state: StateFlow<SecondaryAudioState> = _state.asStateFlow()

    private var loop: Job? = null
    private var session: Any? = null
    private var mainPlayer: ExoPlayer? = null
    private var planned = false
    private var searchStartedAtMs = 0L
    private var searchRequested = false
    private var donor: Donor? = null
    private val rejected = HashSet<String>()
    private val attempts = HashMap<String, Int>()
    private var requestedCode: String? = null
    private var mainVolume = 1f
    private var mainTrackAtStart = -1
    private var lastSeekAtMs = 0L
    private var activeSinceMs = 0L
    private var nextAnalysisAtMs = 0L
    private var analysis: Job? = null
    private var generation = 0
    private var tapped = false
    private var playingSinceMs = 0L
    private var holding = false
    private var holdStartedAtMs = 0L
    private var waitingSinceMs = 0L
    private var lastMainPositionMs = -1L
    private var lastFollowAtMs = 0L
    private var lastFollowPlaying = false

    private val store by lazy { SecondaryAudioStore(runtime.context) }

    /** The choice made for this video before, until it has been taken up again. */
    private var saved: SavedAudio? = null
    private var sessionVideoId: String? = null

    /** Video and language to select in the file once the picture has moved to the audio's stream. */
    private var pendingTrack: Pair<String?, String>? = null
    private var switching = false

    /** Reacts to skips, pauses and speed changes at once instead of at the next tick. */
    private val playerEvents = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (!events.containsAny(
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED
                )
            ) return
            val main = mainPlayer ?: return
            val current = donor ?: return
            if (_state.value.activeCode != null) {
                runCatching { follow(main, current) }.onFailure { Log.w(TAG, "follow failed", it) }
            }
        }
    }

    private val donorGain = GainAudioProcessor()
    private var donorGainDb = 0

    private val mainEnvelope = EnvelopeRecorder()
    private val donorEnvelope = EnvelopeRecorder()

    @Volatile
    private var capturing = false

    private val mainListener = listener(mainEnvelope)
    private val donorListener = listener(donorEnvelope)

    private fun listener(recorder: EnvelopeRecorder) = object : PlaybackPcmListener {
        override fun wantsPlaybackPcm(mediaTimeUs: Long, durationUs: Long): Boolean = capturing

        override fun onPlaybackPcm(mono: FloatArray, frames: Int, sampleRate: Int, mediaTimeUs: Long) {
            recorder.add(mono, frames, sampleRate, mediaTimeUs)
        }
    }

    fun start() {
        if (loop?.isActive == true) return
        SecondaryAudioTaps.main = mainListener
        loop = runtime.scope.launch {
            try {
                while (isActive) {
                    runCatching { tick() }.onFailure { Log.w(TAG, "tick failed", it) }
                    delay(TICK_MS)
                }
            } finally {
                reset()
                if (SecondaryAudioTaps.main === mainListener) SecondaryAudioTaps.main = null
            }
        }
    }

    /** The viewer picked another stream's audio. */
    fun select(code: String) {
        val entry = _state.value.entries.firstOrNull { it.code == code } ?: return
        if (entry.status == DonorStatus.NOT_FOUND) return
        if (_state.value.activeCode == code) return
        useFileAudio()
        saved = saved?.takeIf { it.code == code }
        requestedCode = code
        tapped = true
        val current = donor
        if (current?.code == code) {
            if (current.ready) use(current)
        } else {
            releaseDonor()
            attempts.remove(code)
        }
    }

    /** The viewer picked a track of the video's own file: nothing is taken up again later. */
    fun chooseFileAudio() {
        forget()
        useFileAudio()
    }

    private fun forget() {
        saved = null
        sessionVideoId?.let { store.remove(it) }
    }

    private fun remember() {
        val videoId = sessionVideoId ?: return
        val current = donor ?: return
        val snapshot = _state.value
        if (snapshot.activeCode != current.code) return
        store.save(
            videoId,
            SavedAudio(
                code = current.code,
                url = current.url,
                headers = current.headers,
                mainDurationMs = mainPlayer?.duration?.takeIf { it != C.TIME_UNSET } ?: 0,
                autoOffsetMs = snapshot.autoOffsetMs,
                userDelayMs = snapshot.userDelayMs,
                synced = snapshot.sync == SyncStatus.SYNCED || snapshot.sync == SyncStatus.MANUAL
            )
        )
    }

    /** Back to the audio of the file on screen. */
    fun useFileAudio() {
        requestedCode = null
        tapped = false
        endHold(resume = true)
        if (_state.value.activeCode == null) return
        stopCapture()
        mainPlayer?.volume = mainVolume
        donor?.player?.playWhenReady = false
        _state.update { it.copy(activeCode = null, userDelayMs = 0, autoOffsetMs = 0, buffering = false) }
    }

    val isHolding: Boolean get() = holding

    /** The viewer or the system paused: the video must not be started again by the audio. */
    fun cancelHold() = endHold(resume = false)

    private fun endHold(resume: Boolean) {
        waitingSinceMs = 0
        if (!holding) return
        holding = false
        if (resume) mainPlayer?.playWhenReady = true
        _state.update { it.copy(holding = false) }
    }

    fun adjustDelay(deltaMs: Long) {
        if (_state.value.activeCode == null) return
        stopCapture()
        lastSeekAtMs = 0
        _state.update {
            it.copy(
                userDelayMs = (it.userDelayMs + deltaMs).coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS),
                sync = SyncStatus.MANUAL
            )
        }
        remember()
    }

    fun autoSyncAgain() {
        if (_state.value.activeCode == null) return
        _state.update { it.copy(userDelayMs = 0, autoOffsetMs = 0) }
        startCapture()
    }

    private fun startCapture() {
        generation++
        analysis?.cancel()
        mainEnvelope.clear()
        donorEnvelope.clear()
        activeSinceMs = SystemClock.elapsedRealtime()
        nextAnalysisAtMs = activeSinceMs + FIRST_ANALYSIS_MS
        capturing = true
        _state.update { it.copy(sync = SyncStatus.MATCHING) }
    }

    private fun stopCapture() {
        capturing = false
        generation++
        analysis?.cancel()
    }

    private fun reset() {
        mainPlayer?.removeListener(playerEvents)
        useFileAudio()
        releaseDonor()
        session = null
        mainPlayer = null
        planned = false
        switching = false
        saved = null
        tapped = false
        playingSinceMs = 0
        searchRequested = false
        rejected.clear()
        attempts.clear()
        _state.value = SecondaryAudioState()
    }

    private fun releaseDonor() {
        donor?.let { runCatching { it.player.release() } }
        donor = null
    }

    private fun tick() {
        val player = runtime._exoPlayer
        if (player == null) {
            if (session != null) reset()
            return
        }
        val key = Triple(runtime.currentVideoId, runtime.currentStreamUrl, System.identityHashCode(player))
        if (key != session) {
            reset()
            session = key
            sessionVideoId = runtime.currentVideoId ?: runtime.contentId
            mainPlayer = player
            player.addListener(playerEvents)
            saved = sessionVideoId?.let { store.load(it) }?.takeIf { it.url != runtime.currentStreamUrl }
            requestedCode = saved?.code
            tapped = saved != null
        }
        if (switching) return
        applyPendingTrack()
        // The video has the connection to itself until it has played smoothly for a moment.
        if (player.playbackState == Player.STATE_BUFFERING) {
            playingSinceMs = 0
        } else if (playingSinceMs == 0L && player.isPlaying) {
            playingSinceMs = SystemClock.elapsedRealtime()
        }
        val ui = runtime.uiState.value
        if (!planned) plan(player, ui.audioTracks, ui.serverAudioTracks)
        if (!planned) return

        refreshEntries()
        // The picture comes first: a background download gives way when the video runs short.
        val idle = _state.value.activeCode == null && requestedCode == null
        if (idle && player.playbackState == Player.STATE_BUFFERING) {
            donor?.let { attempts[it.code] = (attempts[it.code] ?: 1) - 1 }
            releaseDonor()
        }
        checkDonor(player)
        // The player has just been given the other stream.
        if (switching) return
        prepareWantedDonor(player)

        val current = donor ?: return
        if (_state.value.activeCode == null) {
            // Idle: stay near the picture so that switching is quick.
            current.player.playWhenReady = false
            // A file bigger than the video is not kept downloading on the side.
            if (current.ready && !isBiggerThanVideo(current.stream) && abs(current.player.currentPosition - player.currentPosition) > IDLE_DRIFT_MS) {
                current.player.seekTo(player.currentPosition)
            }
            return
        }
        // A track of the file was picked elsewhere in the menus: that choice wins.
        val selected = ui.audioTracks.indexOfFirst { it.isSelected }
        if (selected >= 0 && mainTrackAtStart >= 0 && selected != mainTrackAtStart) {
            // A change right after switching is the player settling on its tracks, not the viewer.
            if (SystemClock.elapsedRealtime() - activeSinceMs < 5_000) {
                mainTrackAtStart = selected
            } else {
                chooseFileAudio()
                return
            }
        }
        follow(player, current)
        analyse()
    }

    private fun isBiggerThanVideo(stream: Stream?): Boolean {
        val audioBytes = stream?.streamSizeBytesOrNull() ?: return false
        val videoBytes = runtime.currentVideoSize?.takeIf { it > 0 }
            ?: runtime.uiState.value.let { ui ->
                ui.playingSource?.takeIf { it.getStreamUrl() == runtime.currentStreamUrl }
                    ?: ui.sourceAllStreams.firstOrNull { it.getStreamUrl() == runtime.currentStreamUrl }
            }?.streamSizeBytesOrNull()
            ?: return false
        return audioBytes > videoBytes
    }

    /**
     * Adds this stream's sound to the picture, unless its file is bigger than the video itself:
     * then fetching both costs more than playing that file, so picture and sound come from it.
     */
    private fun use(current: Donor) {
        val stream = current.stream
        if (stream == null || !isBiggerThanVideo(stream) || runtime.isPartyControlLocked) {
            activate(current)
            return
        }
        forget()
        pendingTrack = sessionVideoId to current.code
        requestedCode = null
        tapped = false
        switching = true
        endHold(resume = false)
        releaseDonor()
        Toast.makeText(runtime.context, "Switching video and audio to that stream", Toast.LENGTH_SHORT).show()
        runtime.onEvent(PlayerEvent.OnSourceStreamSelected(stream))
    }

    private fun applyPendingTrack() {
        val (videoId, code) = pendingTrack ?: return
        if (videoId != sessionVideoId) {
            pendingTrack = null
            return
        }
        val tracks = runtime.uiState.value.audioTracks
        if (tracks.isEmpty()) return
        pendingTrack = null
        val index = tracks.indexOfFirst { code in languagesOf(it.language, it.name) }
        if (index < 0) return
        // Remembered even when already selected, so that it is the same after a restart.
        runtime.rememberAudioSelection(index)
        if (!tracks[index].isSelected) runtime.selectAudioTrack(index)
    }

    private fun plan(player: ExoPlayer, tracks: List<TrackInfo>, serverTracks: List<TrackInfo>) {
        // The video comes first: nothing else is fetched until it has played for a few seconds.
        // A remembered choice does not wait for the picture to settle.
        if (tracks.isEmpty() || serverTracks.isNotEmpty() || (saved == null && !player.isPlaying)) return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0) return
        if (saved == null && !videoHadItsStart()) return
        val originalCode = normalizeOriginalAudioLanguageCode(runtime.contentLanguage)
        val wanted = AudioPlan.wanted(
            fileTracks = tracks.map { languagesOf(it.language, it.name) },
            originalCode = originalCode,
            originalLabel = audioLanguageLabelForCode(originalCode)
        )
        planned = true
        if (wanted.none { it.code == requestedCode }) {
            requestedCode = null
            saved = null
            tapped = false
        }
        searchStartedAtMs = SystemClock.elapsedRealtime()
        _state.update {
            it.copy(entries = wanted.map { w -> SecondaryAudioEntry(w.code, w.label, DonorStatus.SEARCHING) })
        }
    }

    private fun videoHadItsStart(): Boolean =
        playingSinceMs > 0 && SystemClock.elapsedRealtime() - playingSinceMs >= VIDEO_ONLY_MS

    private fun languagesOf(language: String?, name: String): Set<String> {
        val found = StreamRankingFacts.languagesOf(name).filterTo(HashSet()) { it.length == 2 }
        normalizeOriginalAudioLanguageCode(language)?.let { found += it }
        return found
    }

    private fun searchFinished(): Boolean {
        val ui = runtime.uiState.value
        return (searchRequested && !ui.isLoadingSourceStreams) ||
            SystemClock.elapsedRealtime() - searchStartedAtMs > SEARCH_TIMEOUT_MS
    }

    private fun candidates(code: String): List<Pair<DonorInfo, Stream>> {
        val streams = runtime.uiState.value.sourceAllStreams
        val byId = LinkedHashMap<String, Stream>()
        streams.forEach { stream ->
            val url = stream.getStreamUrl() ?: return@forEach
            val release = listOfNotNull(
                stream.name, stream.title, stream.description,
                stream.behaviorHints?.filename, stream.clientResolve?.filename
            ).joinToString(" ")
            if (DonorRanking.isLowQuality(release, runtime.uiState.value.contentName ?: runtime.uiState.value.title)) {
                return@forEach
            }
            if (!url.startsWith("http", ignoreCase = true) || url != stream.url) return@forEach
            if (url != runtime.currentStreamUrl && "$code|$url" !in rejected) byId[url] = stream
        }
        val donors = byId.map { (url, stream) ->
            DonorInfo(url, StreamRankingFacts.languagesOf(stream.autoPlaySearchableText()), stream.behaviorHints?.videoSize)
        }
        val original = normalizeOriginalAudioLanguageCode(runtime.contentLanguage)
        val duration = mainPlayer?.duration?.takeIf { it != C.TIME_UNSET } ?: 0
        return DonorRanking.rank(donors, code, isOriginal = code == original, mainDurationMs = duration)
            .mapNotNull { info -> byId[info.id]?.let { info to it } }
            .sortedBy { isBiggerThanVideo(it.second) }
    }

    private fun refreshEntries() {
        val entries = _state.value.entries
        if (entries.isEmpty()) return
        // While the remembered stream is opening, nothing else is searched for.
        if (!searchRequested && saved == null) {
            searchRequested = true
            // Returns at once when the sources are already loaded.
            runtime.loadSourceStreams(forceRefresh = false)
            return
        }
        val finished = searchFinished()
        val updated = entries.map { entry ->
            val current = donor?.takeIf { it.code == entry.code }
            val status = when {
                current != null -> if (current.ready) DonorStatus.READY else DonorStatus.LOADING
                (attempts[entry.code] ?: 0) < MAX_ATTEMPTS && candidates(entry.code).isNotEmpty() -> DonorStatus.AVAILABLE
                finished || (attempts[entry.code] ?: 0) >= MAX_ATTEMPTS -> DonorStatus.NOT_FOUND
                // The remembered stream can be opened without a search.
                saved?.code == entry.code -> DonorStatus.AVAILABLE
                else -> DonorStatus.SEARCHING
            }
            val loaded = current?.takeIf { it.ready }
                ?.let { ((it.player.bufferedPosition - it.player.currentPosition) / 1_000).toInt().coerceAtLeast(0) }
            entry.copy(status = status, loadedSeconds = loaded ?: 0)
        }
        if (updated != entries) _state.update { it.copy(entries = updated) }
    }

    /** Opens the viewer's pick, or else the best-ranked language that can be had. */
    private fun prepareWantedDonor(player: ExoPlayer) {
        if (donor != null) return
        saved?.let {
            donor = createDonor(it.code, it.url, it.headers, null, player.currentPosition)
            if (donor == null) forget()
            return
        }
        // Only a tap in the menu may load next to a video that has only just started.
        if (!tapped && !(player.isPlaying && videoHadItsStart())) return
        val entries = _state.value.entries
        val requested = requestedCode?.let { code -> entries.firstOrNull { it.code == code } }
        if (requested?.status == DonorStatus.NOT_FOUND) requestedCode = null
        val target = requested?.takeIf { it.status != DonorStatus.NOT_FOUND }
            ?: entries.firstOrNull { it.status != DonorStatus.NOT_FOUND }
            ?: return
        // Give the search a moment so the first answer is not taken for the best one.
        if (requested == null && !searchFinished() &&
            SystemClock.elapsedRealtime() - searchStartedAtMs < SETTLE_MS
        ) return
        if (target.status != DonorStatus.AVAILABLE) return
        val stream = candidates(target.code).firstOrNull()?.second ?: return
        val url = stream.getStreamUrl() ?: return
        donor = createDonor(target.code, url, stream.behaviorHints?.proxyHeaders?.request.orEmpty(), stream, player.currentPosition)
    }

    private fun createDonor(
        code: String,
        url: String,
        headers: Map<String, String>,
        stream: Stream?,
        positionMs: Long
    ): Donor? {
        attempts[code] = (attempts[code] ?: 0) + 1
        return runCatching {
            val context = runtime.context
            val http = PlayerPlaybackNetworking.createHttpDataSourceFactory(headers)
            val player = ExoPlayer.Builder(context, renderers(context))
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(context).setDataSourceFactory(DefaultDataSource.Factory(context, http))
                )
                .setLoadControl(
                    DefaultLoadControl.Builder()
                        // Only a little ahead, so that switching is quick.
                        .setBufferDurationsMs(8_000, 15_000, 500, 1_000)
                        .setTargetBufferBytes(16 * 1024 * 1024)
                        // So that a short skip back needs no new download.
                        .setBackBuffer(10_000, true)
                        .build()
                )
                .build()
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setPreferredAudioLanguage(code)
                .build()
            player.setMediaItem(MediaItem.fromUri(url), positionMs)
            player.playWhenReady = false
            player.prepare()
            Donor(code, url, headers, stream, player, SystemClock.elapsedRealtime())
        }.onFailure {
            Log.w(TAG, "could not open another stream for audio", it)
            rejected += "$code|$url"
        }.getOrNull()
    }

    private fun renderers(context: Context) = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            // Always decoded PCM: the sync has to hear it.
            @Suppress("DEPRECATION")
            val sink = DefaultAudioSink.Builder()
                .setAudioCapabilities(AudioOutputRouteDetector.bluetoothPcmOnlyCapabilities())
                .setAudioProcessors(arrayOf(donorGain))
                .build()
            return PlaybackAudioTap(sink, donorListener)
        }
    }.setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

    private fun checkDonor(player: ExoPlayer) {
        val current = donor ?: return
        val error: PlaybackException? = current.player.playerError
        if (error != null) return reject(current, "error ${error.errorCodeName}")
        val state = current.player.playbackState
        if (!current.ready) {
            if (SystemClock.elapsedRealtime() - current.startedAtMs > PREPARE_TIMEOUT_MS) {
                return reject(current, "timeout")
            }
            if (state != Player.STATE_READY) return
            if (!DonorRanking.durationCompatible(player.duration, current.player.duration)) {
                return reject(current, "different length")
            }
            if (!current.trackChosen) {
                if (!chooseTrack(current)) return reject(current, "language not in file")
                current.trackChosen = true
                return
            }
            current.ready = true
            if (requestedCode == current.code) use(current)
        }
    }

    /** Labels of streams can be wrong: the language has to be in the file itself. */
    private fun chooseTrack(current: Donor): Boolean {
        val groups = current.player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        var chosen: TrackSelectionOverride? = null
        for (group in groups) {
            for (index in 0 until group.length) {
                val format = group.getTrackFormat(index)
                if (chosen == null && group.isTrackSupported(index) &&
                    current.code in languagesOf(format.language, format.label.orEmpty())
                ) {
                    chosen = TrackSelectionOverride(group.mediaTrackGroup, index)
                }
            }
        }
        // A single untagged track in an original-language release is the original.
        if (chosen == null && current.code == normalizeOriginalAudioLanguageCode(runtime.contentLanguage)) {
            val only = groups.singleOrNull()?.takeIf { it.length == 1 && it.isTrackSupported(0) }
            if (only != null && languagesOf(only.getTrackFormat(0).language, only.getTrackFormat(0).label.orEmpty()).isEmpty()) {
                chosen = TrackSelectionOverride(only.mediaTrackGroup, 0)
            }
        }
        val override = chosen ?: return false
        current.player.trackSelectionParameters = current.player.trackSelectionParameters.buildUpon()
            .setOverrideForType(override)
            .build()
        return true
    }

    private fun reject(current: Donor, reason: String) {
        Log.i(TAG, "another stream rejected for ${current.code}: $reason")
        val wasActive = _state.value.activeCode == current.code
        if (wasActive) {
            useFileAudio()
            requestedCode = current.code
        }
        rejected += "${current.code}|${current.url}"
        // A remembered link that no longer works is dropped and the search takes over.
        // Merely slow is not broken: it is only set aside for now.
        if (saved?.url == current.url || sessionVideoId?.let { store.load(it) }?.url == current.url) {
            if (reason == "timeout") saved = null else forget()
        }
        releaseDonor()
    }

    private fun activate(current: Donor) {
        val player = mainPlayer ?: return
        requestedCode = current.code
        mainVolume = player.volume.takeIf { it > 0f } ?: 1f
        mainTrackAtStart = runtime.uiState.value.audioTracks.indexOfFirst { it.isSelected }
        player.volume = 0f
        current.player.seekTo(player.currentPosition)
        lastSeekAtMs = SystemClock.elapsedRealtime()
        lastMainPositionMs = -1
        _state.update { it.copy(activeCode = current.code, userDelayMs = 0, autoOffsetMs = 0) }
        startCapture()
        // The same picture as last time: its sync still holds and is checked again in the background.
        saved?.takeIf {
            it.url == current.url && it.synced && abs(it.mainDurationMs - player.duration) < 1_000
        }?.let { known ->
            _state.update {
                it.copy(autoOffsetMs = known.autoOffsetMs, userDelayMs = known.userDelayMs, sync = SyncStatus.SYNCED)
            }
        }
        saved = null
        remember()
    }

    private fun follow(player: ExoPlayer, current: Donor) {
        val donorPlayer = current.player
        player.volume = 0f
        // The player's volume boost belongs to whatever is being heard.
        val gainDb = runtime.uiState.value.audioAmplificationDb
        if (gainDb != donorGainDb) {
            donorGainDb = gainDb
            donorGain.setGainDb(gainDb)
            donorPlayer.seekTo(donorPlayer.currentPosition)
        }
        val snapshot = _state.value
        val offset = snapshot.autoOffsetMs - snapshot.userDelayMs
        val now = SystemClock.elapsedRealtime()
        val buffering = donorPlayer.playbackState == Player.STATE_BUFFERING
        if (buffering != snapshot.buffering) _state.update { it.copy(buffering = buffering) }
        updateHold(player, donorPlayer, now)
        // Holding can end by using the file's audio again.
        if (_state.value.activeCode == null) return
        val playing = player.isPlaying
        val speed = player.playbackParameters.speed
        val position = player.currentPosition
        val expected = lastMainPositionMs + if (lastFollowPlaying) ((now - lastFollowAtMs) * speed).toLong() else 0L
        val jumped = lastMainPositionMs >= 0 && abs(position - expected) > JUMP_MS
        lastMainPositionMs = position
        lastFollowAtMs = now
        lastFollowPlaying = playing
        // With an offset, the other file may not have started yet or may already be over.
        val target = position + offset
        val length = donorPlayer.duration
        val outside = target < 0 || (length != C.TIME_UNSET && target >= length)
        donorPlayer.playWhenReady = playing && !outside
        if (outside) return
        val decision = Follower.decide(
            mainPositionMs = position,
            donorPositionMs = donorPlayer.currentPosition,
            offsetMs = offset,
            mainSpeed = speed,
            canSeek = !buffering && now - lastSeekAtMs > SEEK_COOLDOWN_MS,
            jumped = jumped
        )
        when (decision) {
            is Follow.Seek -> {
                // A little ahead while playing, to cover the time the seek itself takes.
                val lead = if (playing) (SEEK_LEAD_MS * speed).toLong() else 0L
                donorPlayer.seekTo(decision.positionMs + lead)
                lastSeekAtMs = now
            }
            is Follow.Speed -> if (abs(donorPlayer.playbackParameters.speed - decision.speed) > 0.005f) {
                donorPlayer.setPlaybackSpeed(decision.speed)
            }
        }
    }

    /** Like the video's own buffering: when this audio runs out, the picture waits for it. */
    private fun updateHold(player: ExoPlayer, donorPlayer: ExoPlayer, now: Long) {
        val waiting = donorPlayer.playbackState == Player.STATE_BUFFERING
        if (holding) {
            when {
                // Something else started the video; leave it running.
                player.playWhenReady -> endHold(resume = false)
                !waiting -> endHold(resume = true)
                now - holdStartedAtMs > MAX_HOLD_MS -> {
                    Toast.makeText(
                        runtime.context,
                        "That audio is loading too slowly. Back to the video's own audio.",
                        Toast.LENGTH_LONG
                    ).show()
                    useFileAudio()
                }
            }
            return
        }
        if (!waiting || !player.isPlaying || runtime.isPartyControlLocked) {
            waitingSinceMs = 0
            return
        }
        if (waitingSinceMs == 0L) {
            waitingSinceMs = now
        } else if (now - waitingSinceMs >= HOLD_AFTER_MS) {
            holding = true
            holdStartedAtMs = now
            _state.update { it.copy(holding = true) }
            player.playWhenReady = false
        }
    }

    private fun analyse() {
        if (!capturing || analysis?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        if (now < nextAnalysisAtMs) return
        val synced = _state.value.sync == SyncStatus.SYNCED
        nextAnalysisAtMs = now + if (synced) RECHECK_MS else RETRY_MS
        val startedGeneration = generation
        analysis = runtime.scope.launch {
            val result = withContext(Dispatchers.Default) {
                val main = mainEnvelope.onsets() ?: return@withContext null
                val other = donorEnvelope.onsets() ?: return@withContext null
                OffsetEstimator.estimate(main, other)
            }
            if (startedGeneration != generation || !capturing) return@launch
            Log.i(TAG, "sync estimate ${result?.offsetMs} ${result?.bands}")
            val offset = result?.offsetMs
            when {
                offset != null -> {
                    _state.update {
                        // Small differences between checks are measurement noise.
                        val changed = it.sync != SyncStatus.SYNCED || abs(offset - it.autoOffsetMs) > 60
                        it.copy(autoOffsetMs = if (changed) offset else it.autoOffsetMs, sync = SyncStatus.SYNCED)
                    }
                    remember()
                }
                _state.value.sync == SyncStatus.MATCHING &&
                    SystemClock.elapsedRealtime() - activeSinceMs > GIVE_UP_MS ->
                    _state.update { it.copy(sync = SyncStatus.UNSYNCED) }
            }
        }
    }

    private companion object {
        const val TAG = "SecondaryAudio"
        const val TICK_MS = 250L
        const val VIDEO_ONLY_MS = 1_000L
        const val SEARCH_TIMEOUT_MS = 45_000L
        const val SETTLE_MS = 1_500L
        const val PREPARE_TIMEOUT_MS = 7_000L
        const val MAX_ATTEMPTS = 3
        const val IDLE_DRIFT_MS = 5_000L
        const val SEEK_COOLDOWN_MS = 1_500L
        const val SEEK_LEAD_MS = 100L
        const val FIRST_ANALYSIS_MS = 20_000L
        const val RETRY_MS = 10_000L
        const val RECHECK_MS = 45_000L
        const val GIVE_UP_MS = 90_000L
        const val MAX_DELAY_MS = 120_000L
        const val JUMP_MS = 1_200L
        const val HOLD_AFTER_MS = 250L
        const val MAX_HOLD_MS = 10_000L
    }
}

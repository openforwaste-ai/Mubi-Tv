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
import com.nuvio.tv.core.player.flagLanguageCodesOf
import com.nuvio.tv.domain.model.ProxyHeaders
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.ui.screens.player.PlayerMediaSourceFactory
import com.nuvio.tv.ui.screens.player.resolveDirectDebridStreamIfNeeded
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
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
    val loadedSeconds: Int = 0,
    /** Why nothing was found, to show in the menu. */
    val note: String = ""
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
        val languages: Set<String>,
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
    private var searches = 0
    private var opening: Job? = null
    private var openingCode: String? = null
    private val failures = HashMap<String, String>()
    /** Identity of the stream used last time, tried first when its old link is dead. */
    private var preferredKey: String? = null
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
    private var holding = false
    private var holdStartedAtMs = 0L
    private var waitingSinceMs = 0L
    /** The audio being heard has to get ahead again before the video goes on. */
    private var catchingUp = false
    private var catchUpFromMs = 0L
    private var gaveUpWaiting = false
    private var audioBufferedToMs = 0L
    private var audioProgressAtMs = 0L

    /** How the two players share the connection. */
    val bandwidth = BandwidthShare()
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
                    runCatching { balance() }.onFailure { Log.w(TAG, "balance failed", it) }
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
        if (_state.value.activeCode == code) return
        // A tap on "not found" looks again from the start.
        if (entry.status == DonorStatus.NOT_FOUND) {
            rejected.removeAll { it.startsWith("$code|") }
            failures.remove(code)
            attempts.remove(code)
            searches = 0
            searchStartedAtMs = SystemClock.elapsedRealtime()
            _state.update { state ->
                state.copy(entries = state.entries.map {
                    if (it.code == code) it.copy(status = DonorStatus.SEARCHING, note = "") else it
                })
            }
        }
        useFileAudio()
        saved = saved?.takeIf { it.code == code }
        requestedCode = code
        gaveUpWaiting = false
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
                key = current.stream?.audioKey() ?: preferredKey.orEmpty(),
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
        catchingUp = false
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
        gaveUpWaiting = false
        bandwidth.mode = BandwidthShare.Mode.OFF
        session = null
        mainPlayer = null
        planned = false
        switching = false
        saved = null
        searchRequested = false
        searches = 0
        preferredKey = null
        failures.clear()
        rejected.clear()
        attempts.clear()
        _state.value = SecondaryAudioState()
    }

    private fun releaseDonor() {
        opening?.cancel()
        opening = null
        openingCode = null
        donor?.let { current ->
            runCatching { current.player.release() }
            // A server keeps a session open for every stream prepared on it.
            if (current.stream?.serverTarget != null && current.url != runtime.currentStreamUrl && !switching) {
                runtime.serverPlayback.stop(current.url)
            }
        }
        donor = null
        audioBufferedToMs = 0
        bandwidth.newAudio()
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
            searchStartedAtMs = SystemClock.elapsedRealtime()
            saved = sessionVideoId?.let { store.load(it) }?.takeIf { it.url != runtime.currentStreamUrl }
            preferredKey = saved?.key
            requestedCode = saved?.code
        }
        if (switching) return
        applyPendingTrack()
        // The list of sources is asked for as the video starts, so that the audio loads beside it.
        search()
        val ui = runtime.uiState.value
        if (!planned) plan(player, ui.audioTracks, ui.serverAudioTracks)
        if (!planned) return

        refreshEntries()
        checkDonor(player)
        // The player has just been given the other stream.
        if (switching) return
        prepareWantedDonor(player)

        val current = donor ?: return
        if (_state.value.activeCode == null) {
            // Idle: stay near the picture so that switching is quick.
            current.player.playWhenReady = false
            // A file bigger than the video is not kept downloading on the side.
            if (current.ready && abs(current.player.currentPosition - player.currentPosition) > IDLE_DRIFT_MS &&
                !isBiggerThanVideo(current.stream)
            ) {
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

    private fun videoSizeBytes(): Long? = runtime.currentVideoSize?.takeIf { it > 0 }
        ?: runtime.uiState.value.let { ui ->
            ui.playingSource?.takeIf { it.getStreamUrl() == runtime.currentStreamUrl }
                ?: ui.sourceAllStreams.firstOrNull { it.getStreamUrl() == runtime.currentStreamUrl }
        }?.streamSizeBytesOrNull()

    private fun isBiggerThanVideo(stream: Stream?, videoBytes: Long? = videoSizeBytes()): Boolean {
        val audioBytes = stream?.streamSizeBytesOrNull() ?: return false
        return videoBytes != null && audioBytes > videoBytes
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
        // As soon as the video's own tracks are known; it does not have to be playing yet.
        val fileTracks = serverTracks.ifEmpty { tracks }
        if (fileTracks.isEmpty()) return
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0) return
        val originalCode = normalizeOriginalAudioLanguageCode(runtime.contentLanguage)
        val wanted = AudioPlan.wanted(
            fileTracks = fileTracks.map { languagesOf(it.language, it.name) },
            originalCode = originalCode,
            originalLabel = audioLanguageLabelForCode(originalCode)
        )
        planned = true
        if (wanted.none { it.code == requestedCode }) {
            requestedCode = null
            saved = null
        }
        _state.update {
            it.copy(entries = wanted.map { w -> SecondaryAudioEntry(w.code, w.label, DonorStatus.SEARCHING) })
        }
    }

    private fun languagesOf(language: String?, name: String): Set<String> {
        val found = StreamRankingFacts.languagesOf(name).filterTo(HashSet()) { it.length == 2 }
        normalizeOriginalAudioLanguageCode(language)?.let { found += it }
        return found
    }

    private fun search() {
        // Also again if something stopped the search before it was through.
        val stopped = !runtime.sourceStreamsFetchCompleted && runtime.sourceStreamsJob?.isActive != true
        if (searchRequested && !(stopped && searches < MAX_SEARCHES)) return
        searchRequested = true
        searches++
        // Returns at once when the sources are already loaded.
        runtime.loadSourceStreams(forceRefresh = false)
    }

    /** The list stops showing "searching" early while slow addons still deliver: that is not the end. */
    private fun searchFinished(): Boolean =
        (searchRequested && runtime.sourceStreamsFetchCompleted && !runtime.uiState.value.isLoadingSourceStreams) ||
            SystemClock.elapsedRealtime() - searchStartedAtMs > SEARCH_TIMEOUT_MS

    /** The same release stays the same entry, whether or not its link has been prepared yet. */
    private fun Stream.audioKey(): String =
        if (serverTarget != null) "server|$addonName|$serverTarget"
        else getStreamUrl() ?: "$addonName|$name|$title|${behaviorHints?.filename}"

    private fun Stream.needsServer(): Boolean = serverTarget != null && getStreamUrl().isNullOrBlank()

    private fun donorLanguages(stream: Stream): Set<String> {
        val text = stream.autoPlaySearchableText()
        return StreamRankingFacts.languagesOf(text) + flagLanguageCodesOf(text)
    }

    /** Every stream the player itself could open: direct links, and server or debrid ones. */
    private fun candidates(code: String): List<Pair<DonorInfo, Stream>> {
        val ui = runtime.uiState.value
        val playingKey = ui.playingSource?.audioKey()
        val byId = LinkedHashMap<String, Stream>()
        ui.sourceAllStreams.forEach { stream ->
            val url = stream.getStreamUrl()
            val direct = url != null && url == stream.url && url.startsWith("http", ignoreCase = true)
            val prepared = url.isNullOrBlank() && (stream.serverTarget != null || stream.isDirectDebrid())
            if (!direct && !prepared) return@forEach
            val release = listOfNotNull(
                stream.name, stream.title, stream.description,
                stream.behaviorHints?.filename, stream.clientResolve?.filename
            ).joinToString(" ")
            if (DonorRanking.isLowQuality(release, ui.contentName ?: ui.title)) return@forEach
            val key = stream.audioKey()
            if (url != runtime.currentStreamUrl && key != playingKey && "$code|$key" !in rejected) byId[key] = stream
        }
        val donors = byId.map { (key, stream) ->
            DonorInfo(key, donorLanguages(stream), stream.streamSizeBytesOrNull())
        }
        val duration = mainPlayer?.duration?.takeIf { it != C.TIME_UNSET } ?: 0
        val videoBytes = videoSizeBytes()
        return DonorRanking.rank(donors, code, mainDurationMs = duration)
            .mapNotNull { info -> byId[info.id]?.let { info to it } }
            // Last time's stream first; untagged ones last; otherwise smaller than the video first.
            .sortedWith(
                compareBy<Pair<DonorInfo, Stream>> { it.first.id != preferredKey }
                    .thenBy { it.first.languages.isEmpty() }
                    .thenBy { isBiggerThanVideo(it.second, videoBytes) }
            )
    }

    private fun refreshEntries() {
        val entries = _state.value.entries
        if (entries.isEmpty()) return
        val finished = searchFinished()
        val updated = entries.map { entry ->
            val current = donor?.takeIf { it.code == entry.code }
            val tried = attempts[entry.code] ?: 0
            val status = when {
                current != null -> if (current.ready) DonorStatus.READY else DonorStatus.LOADING
                openingCode == entry.code -> DonorStatus.LOADING
                tried < MAX_ATTEMPTS && candidates(entry.code).isNotEmpty() -> DonorStatus.AVAILABLE
                // The remembered stream can be opened without a search.
                saved?.code == entry.code -> DonorStatus.AVAILABLE
                finished || tried >= MAX_ATTEMPTS -> DonorStatus.NOT_FOUND
                else -> DonorStatus.SEARCHING
            }
            val note = if (status != DonorStatus.NOT_FOUND) "" else {
                val reason = failures[entry.code]
                if (reason == null) "no other stream to try" else "$tried tried, last: $reason"
            }
            val loaded = current?.takeIf { it.ready }
                ?.let { ((it.player.bufferedPosition - it.player.currentPosition) / 1_000).toInt().coerceAtLeast(0) }
            entry.copy(status = status, loadedSeconds = loaded ?: 0, note = note)
        }
        if (updated != entries) _state.update { it.copy(entries = updated) }
    }

    /** Opens the viewer's pick, or else the best-ranked language that can be had. One at a time. */
    private fun prepareWantedDonor(player: ExoPlayer) {
        if (donor != null || opening?.isActive == true) return
        saved?.let {
            donor = createDonor(it.code, it.url, it.headers, null, emptySet(), player.currentPosition)
            if (donor == null) forget()
            return
        }
        val entries = _state.value.entries
        val requested = requestedCode?.let { code -> entries.firstOrNull { it.code == code } }
        if (requested?.status == DonorStatus.NOT_FOUND) requestedCode = null
        val target = requested?.takeIf { it.status != DonorStatus.NOT_FOUND }
            ?: entries.firstOrNull { it.status != DonorStatus.NOT_FOUND }
            ?: return
        if (target.status != DonorStatus.AVAILABLE) return
        // Preparing on a server ends sessions that have not started, the video's own included.
        val (info, stream) = candidates(target.code).firstOrNull { !it.second.needsServer() || player.isPlaying }
            ?: return
        // A stream that does not name the language waits a moment for one that does.
        if (target.code !in info.languages && !searchFinished() &&
            SystemClock.elapsedRealtime() - searchStartedAtMs < SETTLE_MS
        ) return
        open(target.code, info, stream, player)
    }

    private fun open(code: String, info: DonorInfo, stream: Stream, player: ExoPlayer) {
        val rejectKey = "$code|${info.id}"
        openingCode = code
        opening = runtime.scope.launch {
            val playable = try {
                withTimeoutOrNull(PREPARE_TIMEOUT_MS) { resolve(stream) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "could not prepare a stream for audio", error)
                null
            }
            openingCode = null
            val url = playable?.getStreamUrl()?.takeIf { it.startsWith("http", ignoreCase = true) }
            if (playable == null || url == null || url == runtime.currentStreamUrl) {
                attempts[code] = (attempts[code] ?: 0) + 1
                failures[code] = "no link"
                rejected += rejectKey
                return@launch
            }
            donor = createDonor(
                code, url, playable.behaviorHints?.proxyHeaders?.request.orEmpty(), playable,
                info.languages, player.currentPosition
            )
            if (donor == null) rejected += rejectKey
        }
    }

    private suspend fun resolve(stream: Stream): Stream? {
        if (!stream.getStreamUrl().isNullOrBlank()) return stream
        val target = stream.serverTarget
            ?: return runtime.resolveDirectDebridStreamIfNeeded(stream, runtime.currentSeason, runtime.currentEpisode)
        val session = runtime.serverPlayback.prepare(target)
        val hints = stream.behaviorHints ?: StreamBehaviorHints(null, null, null, null)
        return stream.copy(
            url = session.url,
            behaviorHints = hints.copy(
                proxyHeaders = session.headers.takeIf { it.isNotEmpty() }
                    ?.let { ProxyHeaders(request = it, response = null) }
            )
        )
    }

    private fun createDonor(
        code: String,
        url: String,
        headers: Map<String, String>,
        stream: Stream?,
        languages: Set<String>,
        positionMs: Long
    ): Donor? {
        attempts[code] = (attempts[code] ?: 0) + 1
        return runCatching {
            val context = runtime.context
            // Opened the way the video is: credentials in the link, and the type of stream.
            val request = PlayerMediaSourceFactory.normalizePlaybackRequest(
                url,
                PlayerMediaSourceFactory.sanitizeHeaders(headers)
            )
            val http = PlayerPlaybackNetworking.createHttpDataSourceFactory(request.headers)
            val mimeType = PlayerMediaSourceFactory.inferMimeType(
                url = request.url,
                filename = stream?.behaviorHints?.filename,
                responseHeaders = stream?.behaviorHints?.proxyHeaders?.response
            )
            val player = ExoPlayer.Builder(context, renderers(context))
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(context).setDataSourceFactory(DefaultDataSource.Factory(context, http))
                )
                .setLoadControl(
                    DefaultLoadControl.Builder()
                        // The whole file is read, so the memory limit matters as much as the time.
                        .setBufferDurationsMs(60_000, 60_000, 500, 1_000)
                        .setTargetBufferBytes(48 * 1024 * 1024)
                        // So that a short skip back needs no new download.
                        .setBackBuffer(10_000, true)
                        .build()
                        .let(bandwidth::audio)
                )
                .build()
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .setPreferredAudioLanguage(code)
                .build()
            val item = MediaItem.Builder().setUri(request.url)
            mimeType?.let(item::setMimeType)
            player.setMediaItem(item.build(), positionMs)
            player.playWhenReady = false
            player.prepare()
            Donor(code, url, headers, stream, player, SystemClock.elapsedRealtime(), languages)
        }.onFailure {
            Log.w(TAG, "could not open another stream for audio", it)
            failures[code] = "could not open"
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
            gaveUpWaiting = false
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
                if (chosen == null && group.isTrackSupported(index, true) &&
                    current.code in languagesOf(format.language, format.label.orEmpty())
                ) {
                    chosen = TrackSelectionOverride(group.mediaTrackGroup, index)
                }
            }
        }
        // A single untagged track is what the release says it is, or else the original.
        val original = normalizeOriginalAudioLanguageCode(runtime.contentLanguage)
        val named = current.languages == setOf(current.code)
        if (chosen == null && (named || current.code == original)) {
            val only = groups.singleOrNull()?.takeIf { it.length == 1 && it.isTrackSupported(0, true) }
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
        rejected += "${current.code}|${current.stream?.audioKey() ?: current.url}"
        failures[current.code] = reason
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
        catchingUp = true
        // A moment for the seek to report what is already loaded.
        catchUpFromMs = SystemClock.elapsedRealtime() + HOLD_AFTER_MS
        audioProgressAtMs = SystemClock.elapsedRealtime()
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

    /**
     * Decides who gets the connection, and pauses the video while audio the viewer has chosen
     * is still on its way, the way the video itself pauses when it runs out.
     */
    private fun balance() {
        val player = mainPlayer
        if (player == null || switching) {
            bandwidth.mode = BandwidthShare.Mode.OFF
            return
        }
        val now = SystemClock.elapsedRealtime()
        val current = donor
        val active = current != null && _state.value.activeCode == current.code
        val videoAheadMs = player.totalBufferedDuration
        var audioAheadMs = 0L
        var complete = false
        if (current != null) {
            val offset = _state.value.let { if (active) it.autoOffsetMs - it.userDelayMs else 0L }
            val target = (player.currentPosition + offset).coerceAtLeast(0)
            val audio = current.player
            val bufferedTo = audio.bufferedPosition
            if (bufferedTo != audioBufferedToMs) {
                audioBufferedToMs = bufferedTo
                audioProgressAtMs = now
            }
            // Left far ahead by a skip back, what it holds is of no use yet.
            val usable = target >= audio.currentPosition - IDLE_DRIFT_MS
            audioAheadMs = if (usable) (bufferedTo - target).coerceAtLeast(0) else 0
            complete = audio.duration != C.TIME_UNSET && bufferedTo >= audio.duration - 500
            bandwidth.audioShiftMs = if (usable) audio.currentPosition - target else -audio.totalBufferedDuration
        }
        if (active && current != null) {
            if (current.player.playbackState == Player.STATE_BUFFERING) {
                if (waitingSinceMs == 0L) {
                    waitingSinceMs = now
                } else if (!catchingUp && now - waitingSinceMs >= HOLD_AFTER_MS) {
                    catchingUp = true
                    catchUpFromMs = now
                }
            } else {
                waitingSinceMs = 0
            }
            // As much as the video has, within reason; or all this player will take.
            val enough = videoAheadMs.coerceIn(RESUME_MIN_MS, RESUME_MAX_MS)
            val full = !current.player.isLoading && current.player.playbackState == Player.STATE_READY &&
                audioAheadMs >= 1_000
            if (audioAheadMs >= enough || complete || full) catchingUp = false
        }

        val wanted = requestedCode
        val onTheWay = !active && wanted != null && !gaveUpWaiting &&
            if (current != null) current.code == wanted && !isBiggerThanVideo(current.stream) else openingCode == wanted
        val wait = !runtime.isPartyControlLocked &&
            (onTheWay || active && catchingUp && (holding || now >= catchUpFromMs))
        when {
            holding -> when {
                // Something else started the video; leave it running.
                player.playWhenReady -> endHold(resume = false)
                !wait -> endHold(resume = true)
                now - holdStartedAtMs > MAX_HOLD_MS ||
                    current != null && now - maxOf(holdStartedAtMs, audioProgressAtMs) > STALL_MS -> giveUpWaiting(active)
            }
            wait && player.playWhenReady -> {
                holding = true
                holdStartedAtMs = now
                _state.update { it.copy(holding = true) }
                player.playWhenReady = false
            }
        }

        bandwidth.videoAheadMs = videoAheadMs
        bandwidth.audioAheadMs = audioAheadMs
        bandwidth.audioComplete = complete
        bandwidth.standbyUnused = current?.ready == true && isBiggerThanVideo(current.stream)
        bandwidth.mode = when {
            holding -> BandwidthShare.Mode.AUDIO_FIRST
            current == null -> BandwidthShare.Mode.OFF
            !current.ready -> BandwidthShare.Mode.CHECKING
            _state.value.activeCode == null -> BandwidthShare.Mode.STANDBY
            else -> BandwidthShare.Mode.BOTH
        }
    }

    private fun giveUpWaiting(active: Boolean) {
        Toast.makeText(
            runtime.context,
            if (active) "That audio is loading too slowly. Back to the video's own audio."
            else "That audio is still loading. Playing with the video's own audio until then.",
            Toast.LENGTH_LONG
        ).show()
        if (active) {
            useFileAudio()
        } else {
            gaveUpWaiting = true
            endHold(resume = true)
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
        const val SEARCH_TIMEOUT_MS = 60_000L
        const val SETTLE_MS = 3_000L
        const val PREPARE_TIMEOUT_MS = 25_000L
        const val MAX_ATTEMPTS = 8
        const val MAX_SEARCHES = 3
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
        const val MAX_HOLD_MS = 60_000L
        const val STALL_MS = 20_000L
        const val RESUME_MIN_MS = 5_000L
        const val RESUME_MAX_MS = 15_000L
    }
}

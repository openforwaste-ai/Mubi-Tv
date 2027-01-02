@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player.secondaryaudio

import androidx.media3.common.Timeline
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator

/**
 * Shares the connection between the video and the audio taken from another stream. Both are
 * measured in seconds loaded ahead of the picture, not in bytes: whichever has less goes on
 * loading and the other stops reading, which leaves it the whole connection. When both have
 * about the same, both load.
 */
internal class BandwidthShare {
    enum class Mode {
        /** Only the video. */
        OFF,
        /** The other stream is being opened and checked: the video only keeps a cushion. */
        CHECKING,
        /** Ready but not being heard: kept a little ahead, for a quick switch. */
        STANDBY,
        /** Being heard. */
        BOTH,
        /** The video is paused until the audio has caught up. */
        AUDIO_FIRST
    }

    @Volatile var mode: Mode = Mode.OFF
    @Volatile var videoAheadMs: Long = 0
    @Volatile var audioAheadMs: Long = 0
    /** Where the audio player stands compared with where the picture needs it. */
    @Volatile var audioShiftMs: Long = 0
    /** The audio has all it is going to get. */
    @Volatile var audioComplete: Boolean = false
    /** The standby stream is never played as audio only, so nothing more is loaded from it. */
    @Volatile var standbyUnused: Boolean = false

    /** The players' own buffer limits: a side that is full leaves the connection to the other. */
    @Volatile private var videoFull = false
    @Volatile private var audioFull = false

    fun newAudio() {
        audioAheadMs = 0
        audioShiftMs = 0
        audioComplete = false
        audioFull = false
        standbyUnused = false
    }

    fun video(own: LoadControl): LoadControl = Gate(own) { wanted, bufferedMs ->
        videoFull = !wanted
        wanted && videoMayLoad(bufferedMs)
    }

    fun audio(own: LoadControl): LoadControl = Gate(own) { wanted, bufferedMs ->
        audioFull = !wanted
        wanted && audioMayLoad(bufferedMs)
    }

    private fun videoMayLoad(bufferedMs: Long): Boolean = when (mode) {
        Mode.OFF -> true
        Mode.CHECKING -> bufferedMs < CHECKING_CUSHION_MS
        Mode.STANDBY -> bufferedMs < FLOOR_MS || standbyUnused || audioDone() ||
            audioAheadMs >= STANDBY_MS || bufferedMs <= audioAheadMs + SLACK_MS
        Mode.BOTH -> bufferedMs < FLOOR_MS || audioDone() || bufferedMs <= audioAheadMs + SLACK_MS
        Mode.AUDIO_FIRST -> bufferedMs < FLOOR_MS || audioDone()
    }

    private fun audioMayLoad(bufferedMs: Long): Boolean {
        val aheadMs = (bufferedMs + audioShiftMs).coerceAtLeast(0)
        return when (mode) {
            Mode.OFF, Mode.CHECKING, Mode.AUDIO_FIRST -> true
            // A player left with nothing and not allowed to load gives up with an error.
            Mode.STANDBY -> bufferedMs < STUCK_MS || !standbyUnused && aheadMs < STANDBY_MS &&
                (videoFull || aheadMs <= videoAheadMs + SLACK_MS)
            Mode.BOTH -> bufferedMs < FLOOR_MS || videoFull || aheadMs <= videoAheadMs + SLACK_MS
        }
    }

    private fun audioDone() = audioComplete || audioFull

    private class Gate(
        private val own: LoadControl,
        private val decide: (wanted: Boolean, bufferedMs: Long) -> Boolean
    ) : LoadControl {
        // Exactly the calls the player makes; the rest of the interface is its older forms.
        override fun onPrepared(playerId: PlayerId) = own.onPrepared(playerId)

        override fun onTracksSelected(
            parameters: LoadControl.Parameters,
            trackGroups: TrackGroupArray,
            trackSelections: Array<out ExoTrackSelection?>
        ) = own.onTracksSelected(parameters, trackGroups, trackSelections)

        override fun onStopped(playerId: PlayerId) = own.onStopped(playerId)

        override fun onReleased(playerId: PlayerId) = own.onReleased(playerId)

        override fun getAllocator(): Allocator = own.allocator

        override fun getBackBufferDurationUs(playerId: PlayerId): Long = own.getBackBufferDurationUs(playerId)

        override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean =
            own.retainBackBufferFromKeyframe(playerId)

        override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean =
            decide(own.shouldContinueLoading(parameters), parameters.bufferedDurationUs / 1_000)

        override fun shouldContinuePreloading(
            timeline: Timeline,
            mediaPeriodId: MediaSource.MediaPeriodId,
            bufferedDurationUs: Long
        ): Boolean = own.shouldContinuePreloading(timeline, mediaPeriodId, bufferedDurationUs)

        override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean =
            own.shouldStartPlayback(parameters)
    }

    private companion object {
        const val FLOOR_MS = 6_000L
        const val CHECKING_CUSHION_MS = 10_000L
        const val STANDBY_MS = 20_000L
        const val SLACK_MS = 4_000L
        const val STUCK_MS = 1_000L
    }
}

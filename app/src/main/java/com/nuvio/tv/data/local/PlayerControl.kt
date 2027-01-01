package com.nuvio.tv.data.local

/**
 * Player buttons the user can take off the screen in Playback settings.
 * Play/pause, Back and Fullscreen always stay; the 10-second and skip
 * buttons follow [PlayerSettings.skipButtonEnabled].
 */
enum class PlayerControl {
    PREVIOUS_EPISODE,
    NEXT_EPISODE,
    EPISODES,
    LOCK,
    SUBTITLES,
    SPEED,
    AUDIO,
    SOURCES,
    ASPECT,
    PICTURE_IN_PICTURE
}

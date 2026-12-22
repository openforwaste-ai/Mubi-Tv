package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.LastPlayedStream
import kotlinx.coroutines.launch

/**
 * Remember the exact stream now playing for this video so a later resume
 * (Continue Watching / detail) can re-fetch just that addon and match the
 * same stream instead of searching every server and plugin again.
 */
internal fun PlayerRuntimeController.rememberLastPlayedStream(
    addonName: String?,
    streamName: String?,
    streamDescription: String?,
    infoHash: String?,
    fileIdx: Int?
) {
    val contentKey = contentId?.takeIf { it.isNotBlank() } ?: return
    val videoKey = currentVideoId?.takeIf { it.isNotBlank() } ?: return
    if (addonName.isNullOrBlank()) return
    scope.launch {
        val addonBaseUrl = streamAddonsFor(videoKey)
            .firstOrNull { it.displayName.equals(addonName, true) || it.name.equals(addonName, true) }
            ?.baseUrl
        val remembered = LastPlayedStream(
            addonName = addonName,
            addonBaseUrl = addonBaseUrl,
            streamName = streamName,
            streamDescription = streamDescription,
            infoHash = infoHash,
            fileIdx = fileIdx
        )
        runCatching { lastPlayedStreamStore.save(contentKey, videoKey, remembered) }
    }
}

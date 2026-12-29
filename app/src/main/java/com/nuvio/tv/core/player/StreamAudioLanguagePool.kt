package com.nuvio.tv.core.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Live pool of audio-language labels detected across every stream
 * found for a title, keyed by video id. The stream search keeps
 * running behind playback, so as more addons answer, more languages
 * (Tamil, Italian, ...) appear here and the player's Desired audio
 * section grows with them. First-seen order is preserved so the
 * menu does not jump around while it is open.
 */
object StreamAudioLanguagePool {
    private val _labelsByVideoId = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val labelsByVideoId: StateFlow<Map<String, List<String>>> = _labelsByVideoId.asStateFlow()

    fun record(videoId: String?, labels: Collection<String>) {
        val key = videoId?.takeIf { it.isNotBlank() } ?: return
        if (labels.isEmpty()) return
        _labelsByVideoId.update { current ->
            val existing = current[key].orEmpty()
            val merged = existing + labels.filter { it !in existing }
            if (merged == existing) current else current + (key to merged)
        }
    }

    fun snapshot(videoId: String?): List<String> =
        videoId?.let { _labelsByVideoId.value[it] } ?: emptyList()
}

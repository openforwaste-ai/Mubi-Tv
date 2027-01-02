package com.nuvio.tv.ui.screens.player.secondaryaudio

import android.content.Context
import org.json.JSONObject

/** The other stream whose audio was chosen for a video, kept across app restarts. */
internal data class SavedAudio(
    val code: String,
    val url: String,
    /** Identity of the release, to find it again when the link has expired. */
    val key: String,
    val headers: Map<String, String>,
    /** Length of the picture the offsets were measured against. */
    val mainDurationMs: Long,
    val autoOffsetMs: Long,
    val userDelayMs: Long,
    val synced: Boolean,
    val savedAtMs: Long = System.currentTimeMillis()
)

internal class SecondaryAudioStore(context: Context) {
    private val prefs = context.getSharedPreferences("secondary_audio", Context.MODE_PRIVATE)

    fun load(videoId: String): SavedAudio? = prefs.getString(videoId, null)?.let { text ->
        runCatching {
            val json = JSONObject(text)
            val headers = json.getJSONObject("headers")
            SavedAudio(
                code = json.getString("code"),
                url = json.getString("url"),
                key = json.optString("key"),
                headers = headers.keys().asSequence().associateWith { headers.getString(it) },
                mainDurationMs = json.getLong("duration"),
                autoOffsetMs = json.getLong("auto"),
                userDelayMs = json.getLong("user"),
                synced = json.getBoolean("synced"),
                savedAtMs = json.getLong("at")
            )
        }.getOrNull()
    }

    fun save(videoId: String, audio: SavedAudio) {
        val json = JSONObject()
            .put("code", audio.code)
            .put("url", audio.url)
            .put("key", audio.key)
            .put("headers", JSONObject(audio.headers))
            .put("duration", audio.mainDurationMs)
            .put("auto", audio.autoOffsetMs)
            .put("user", audio.userDelayMs)
            .put("synced", audio.synced)
            .put("at", audio.savedAtMs)
        val editor = prefs.edit().putString(videoId, json.toString())
        val others = prefs.all.keys - videoId
        if (others.size >= MAX_ENTRIES) {
            others.sortedBy { load(it)?.savedAtMs ?: 0L }.take(others.size - MAX_ENTRIES + 1)
                .forEach { editor.remove(it) }
        }
        editor.apply()
    }

    fun remove(videoId: String) = prefs.edit().remove(videoId).apply()

    private companion object {
        const val MAX_ENTRIES = 100
    }
}

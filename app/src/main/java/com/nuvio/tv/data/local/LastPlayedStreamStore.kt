package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The exact stream that last played a given video (addon + stream identity),
 * so resuming from Continue Watching can re-fetch just that addon and match
 * the same stream instead of searching every server and plugin again.
 */
data class LastPlayedStream(
    val addonName: String,
    val addonBaseUrl: String? = null,
    val streamName: String? = null,
    val streamDescription: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null
)

@Singleton
class LastPlayedStreamStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val appContext = context.applicationContext

    suspend fun save(contentId: String, videoId: String, stream: LastPlayedStream) {
        runCatching {
            appContext.lastPlayedStreamsDataStore.edit { prefs ->
                prefs[keyFor(contentId, videoId)] = encode(stream)
            }
        }
    }

    suspend fun load(contentId: String, videoId: String): LastPlayedStream? {
        return runCatching {
            val raw = appContext.lastPlayedStreamsDataStore.data.first()[keyFor(contentId, videoId)]
                ?: return null
            decode(raw)
        }.getOrNull()
    }

    private fun keyFor(contentId: String, videoId: String) =
        stringPreferencesKey(
            "ls_" + (contentId + "_" + videoId).replace(Regex("[^A-Za-z0-9._-]"), "_")
        )

    private fun encode(stream: LastPlayedStream): String =
        listOf(
            stream.addonName,
            stream.addonBaseUrl.orEmpty(),
            stream.streamName.orEmpty(),
            stream.streamDescription.orEmpty(),
            stream.infoHash.orEmpty(),
            stream.fileIdx?.toString() ?: ""
        ).joinToString("|") { URLEncoder.encode(it, "UTF-8") }

    private fun decode(raw: String): LastPlayedStream? {
        val parts = raw.split("|")
        if (parts.size < 6) return null
        fun dec(index: Int): String =
            runCatching { URLDecoder.decode(parts[index], "UTF-8") }.getOrDefault(parts[index])
        val addonName = dec(0)
        if (addonName.isBlank()) return null
        return LastPlayedStream(
            addonName = addonName,
            addonBaseUrl = dec(1).takeIf { it.isNotBlank() },
            streamName = dec(2).takeIf { it.isNotBlank() },
            streamDescription = dec(3).takeIf { it.isNotBlank() },
            infoHash = dec(4).takeIf { it.isNotBlank() },
            fileIdx = dec(5).toIntOrNull()
        )
    }
}

private val Context.lastPlayedStreamsDataStore by preferencesDataStore(name = "last_played_streams")

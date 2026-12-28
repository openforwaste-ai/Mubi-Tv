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
 * The exact stream that last played a given video, so resuming from Continue
 * Watching can replay it immediately. Stores the full playback identity
 * (URL + headers + torrent/debrid hints) so a resume needs no re-fetch and
 * no name matching against whatever the sources return today.
 *
 * Entries are saved under several candidate content keys (explicit content
 * id, id-before-first-colon, raw video id) because different entry points
 * key the same title differently; load tries the same candidates, so a key
 * mismatch can never silently lose the memory.
 */
data class LastPlayedStream(
    val addonName: String,
    val addonBaseUrl: String? = null,
    val streamName: String? = null,
    val streamDescription: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val streamUrl: String? = null,
    val headersJson: String? = null,
    val sourcesJson: String? = null,
    val bingeGroup: String? = null,
    val filename: String? = null,
    val videoHash: String? = null,
    val videoSize: Long? = null,
    val clearKeys: String? = null,
    val streamType: String? = null,
    val pluginSourceName: String? = null,
    val addonLogo: String? = null
)

@Singleton
class LastPlayedStreamStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val appContext = context.applicationContext

    suspend fun preferencesSnapshot(): Map<String, Any?> =
        SettingsBackupCodec.preferencesToMap(appContext.lastPlayedStreamsDataStore.data.first())

    suspend fun restorePreferencesSnapshot(values: Map<String, Any?>) {
        val current = preferencesSnapshot()
        appContext.lastPlayedStreamsDataStore.edit { prefs -> prefs.applyImportedSettings(values, current) }
    }

    suspend fun save(contentId: String, videoId: String, stream: LastPlayedStream) {
        runCatching {
            val encoded = encode(stream)
            appContext.lastPlayedStreamsDataStore.edit { prefs ->
                for (candidate in candidateContentKeys(contentId, videoId)) {
                    for (videoCandidate in candidateVideoKeys(videoId)) {
                        prefs[keyFor(candidate, videoCandidate)] = encoded
                    }
                }
            }
        }
    }

    suspend fun load(contentId: String, videoId: String): LastPlayedStream? {
        return runCatching {
            val prefs = appContext.lastPlayedStreamsDataStore.data.first()
            for (candidate in candidateContentKeys(contentId, videoId)) {
                for (videoCandidate in candidateVideoKeys(videoId)) {
                    val raw = prefs[keyFor(candidate, videoCandidate)] ?: continue
                    decode(raw)?.let { return@runCatching it }
                }
            }
            null
        }.getOrNull()
    }

    /** Forget every remembered stream saved under this content/video id pair. */
    suspend fun clear(contentId: String, videoId: String) {
        runCatching {
            appContext.lastPlayedStreamsDataStore.edit { prefs ->
                for (candidate in candidateContentKeys(contentId, videoId)) {
                    for (videoCandidate in candidateVideoKeys(videoId)) {
                        prefs.remove(keyFor(candidate, videoCandidate))
                    }
                }
            }
        }
    }

    private fun candidateContentKeys(contentId: String, videoId: String): List<String> =
        idForms(contentId, videoId)

    private fun candidateVideoKeys(videoId: String): List<String> =
        idForms(videoId)

    /**
     * Every id form worth keying by: the raw ids plus their parsed
     * imdb ("tt…") / tmdb ("tmdb:N", "N") / trakt ("trakt:N", "N") forms.
     * Captures and Continue Watching lookups come from different
     * providers with different id spaces (a memory saved from a TMDB
     * row as tmdb:N must be found when looked up later as tt…), so both
     * sides expand through the same forms.
     */
    private fun idForms(vararg ids: String?): List<String> {
        val forms = LinkedHashSet<String>()
        ids.filterNotNull().forEach { raw ->
            if (raw.isNotBlank()) forms.add(raw)
            val parsed = com.nuvio.tv.data.repository.parseContentIds(raw)
            parsed.imdb?.let { forms.add(it) }
            parsed.tmdb?.let { forms.add("tmdb:$it"); forms.add(it.toString()) }
            parsed.trakt?.let { forms.add("trakt:$it"); forms.add(it.toString()) }
        }
        return forms.toList()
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
            stream.fileIdx?.toString() ?: "",
            stream.streamUrl.orEmpty(),
            stream.headersJson.orEmpty(),
            stream.sourcesJson.orEmpty(),
            stream.bingeGroup.orEmpty(),
            stream.filename.orEmpty(),
            stream.videoHash.orEmpty(),
            stream.videoSize?.toString() ?: "",
            stream.clearKeys.orEmpty(),
            stream.streamType.orEmpty(),
            stream.pluginSourceName.orEmpty(),
            stream.addonLogo.orEmpty()
        ).joinToString("|") { URLEncoder.encode(it, "UTF-8") }

    private fun decode(raw: String): LastPlayedStream? {
        val parts = raw.split("|")
        if (parts.size < 6) return null
        fun dec(index: Int): String {
            if (index >= parts.size) return ""
            return runCatching { URLDecoder.decode(parts[index], "UTF-8") }.getOrDefault(parts[index])
        }
        val addonName = dec(0)
        if (addonName.isBlank()) return null
        return LastPlayedStream(
            addonName = addonName,
            addonBaseUrl = dec(1).takeIf { it.isNotBlank() },
            streamName = dec(2).takeIf { it.isNotBlank() },
            streamDescription = dec(3).takeIf { it.isNotBlank() },
            infoHash = dec(4).takeIf { it.isNotBlank() },
            fileIdx = dec(5).toIntOrNull(),
            streamUrl = dec(6).takeIf { it.isNotBlank() },
            headersJson = dec(7).takeIf { it.isNotBlank() },
            sourcesJson = dec(8).takeIf { it.isNotBlank() },
            bingeGroup = dec(9).takeIf { it.isNotBlank() },
            filename = dec(10).takeIf { it.isNotBlank() },
            videoHash = dec(11).takeIf { it.isNotBlank() },
            videoSize = dec(12).toLongOrNull(),
            clearKeys = dec(13).takeIf { it.isNotBlank() },
            streamType = dec(14).takeIf { it.isNotBlank() },
            pluginSourceName = dec(15).takeIf { it.isNotBlank() },
            addonLogo = dec(16).takeIf { it.isNotBlank() }
        )
    }
}

private val Context.lastPlayedStreamsDataStore by preferencesDataStore(name = "last_played_streams")

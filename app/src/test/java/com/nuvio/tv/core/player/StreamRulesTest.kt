package com.nuvio.tv.core.player

import com.nuvio.tv.domain.model.Stream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamRulesTest {

    private fun stream(name: String, description: String? = null, url: String = "https://host/a") = Stream(
        name = name,
        title = null,
        description = description,
        url = url,
        ytId = null,
        infoHash = null,
        fileIdx = null,
        externalUrl = null,
        behaviorHints = null,
        addonName = "Addon",
        addonLogo = null
    )

    @Test
    fun `movies need 500 MB and episodes 300 MB`() {
        val small = stream("1080p", "400 MB")

        assertFalse(small.passesStreamRules("movie", isEpisode = false))
        assertTrue(small.passesStreamRules("series", isEpisode = true))
        assertFalse(stream("720p", "250 MB").passesStreamRules("series", isEpisode = true))
        assertTrue(stream("1080p", "2.45 GB").passesStreamRules("movie", isEpisode = false))
    }

    @Test
    fun `below 480p is refused and unknown size passes`() {
        assertFalse(stream("360p", "2 GB").passesStreamRules("movie", isEpisode = false))
        assertTrue(stream("480p", "700 MB").passesStreamRules("movie", isEpisode = false))
        assertTrue(stream("Server 1080p").passesStreamRules("movie", isEpisode = false))
    }

    @Test
    fun `the playing source is found among identical listings by its link`() {
        val first = stream("1080p", url = "https://host/a")
        val second = stream("1080p", url = "https://host/b")

        assertEquals(1, indexOfPlayingSource(listOf(first, second), second))
        // The same name with another link is not marked as playing.
        assertEquals(-1, indexOfPlayingSource(listOf(first), second))
        assertEquals(-1, indexOfPlayingSource(listOf(first), stream("720p", url = "https://host/c")))
    }
}

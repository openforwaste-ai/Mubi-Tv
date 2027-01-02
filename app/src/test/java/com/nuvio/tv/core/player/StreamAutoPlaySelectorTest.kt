package com.nuvio.tv.core.player

import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode
import com.nuvio.tv.data.local.StreamAutoPlaySource
import com.nuvio.tv.domain.model.AddonStreams
import com.nuvio.tv.domain.model.Stream
import com.nuvio.tv.domain.model.pluginBingeGroup
import com.nuvio.tv.domain.model.StreamBehaviorHints
import com.nuvio.tv.domain.model.StreamDebridCacheState
import com.nuvio.tv.domain.model.StreamDebridCacheStatus
import com.nuvio.tv.data.mediaserver.ServerItemRef
import com.nuvio.tv.data.mediaserver.ServerPlaybackTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamAutoPlaySelectorTest {

    @Test
    fun `orderAddonStreams follows installed addon order and leaves plugins last`() {
        val plugin = addonStreams("Plugin")
        val addonB = addonStreams("AddonB")
        val addonA = addonStreams("AddonA")
        val unknown = addonStreams("UnknownPlugin")

        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(plugin, addonB, addonA, unknown),
            installedOrder = listOf("AddonA", "AddonB")
        )

        assertEquals(listOf(addonA, addonB, plugin, unknown), ordered)
    }

    @Test
    fun `bingeGroup-first selects matching stream before first stream mode`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            name = "1080p",
            bingeGroup = "other-group"
        )
        val preferred = stream(
            addonName = "AddonB",
            url = "https://example.com/preferred.m3u8",
            name = "720p",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, preferred),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(preferred, selected)
    }

    @Test
    fun `falls back to normal mode when no bingeGroup match exists`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            name = "First",
            bingeGroup = "group-a"
        )
        val second = stream(
            addonName = "AddonB",
            url = "https://example.com/second.m3u8",
            name = "Second",
            bingeGroup = "group-b"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, second),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "missing-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(first, selected)
    }

    @Test
    fun `bingeGroup-first ignores source and addon plugin filters`() {
        val filteredOutAddonMatch = stream(
            addonName = "AddonFilteredOut",
            url = "https://example.com/addon-match.m3u8",
            bingeGroup = "same-group"
        )
        val allowedPluginMatch = stream(
            addonName = "PluginAllowed",
            url = "https://example.com/plugin-match.m3u8",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(filteredOutAddonMatch, allowedPluginMatch),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ENABLED_PLUGINS_ONLY,
            installedAddonNames = setOf("AddonFilteredOut"),
            selectedAddons = emptySet(),
            selectedPlugins = setOf("PluginAllowed"),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(filteredOutAddonMatch, selected)
    }

    @Test
    fun `regex mode still works when bingeGroup missing or no match`() {
        val nonMatch = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "720p"
        )
        val regexMatch = stream(
            addonName = "AddonB",
            url = "https://example.com/b.m3u8",
            name = "2160p Remux"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(nonMatch, regexMatch),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "2160p|Remux",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "unmatched-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(regexMatch, selected)
    }

    @Test
    fun `regex mode picks later 1080p over earlier 480p`() {
        val lowFirst = stream(
            addonName = "AddonA",
            url = "https://example.com/low.m3u8",
            name = "Movie 480p WEB-DL"
        )
        val highLater = stream(
            addonName = "AddonB",
            url = "https://example.com/high.m3u8",
            name = "Movie 1080p WEB-DL"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(lowFirst, highLater),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "480p|1080p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(highLater, selected)
    }

    @Test
    fun `regex mode prefers better release type over larger lower release at same resolution`() {
        val webRipLarge = stream(
            addonName = "AddonA",
            url = "https://example.com/webrip.m3u8",
            name = "Movie 1080p WEBRip 2.9GB"
        )
        val remuxSmaller = stream(
            addonName = "AddonB",
            url = "https://example.com/remux.m3u8",
            name = "Movie 1080p REMUX 1.0GB"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(webRipLarge, remuxSmaller),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "1080p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(remuxSmaller, selected)
    }

    @Test
    fun `regex mode does not let a claimed 1080p CAM beat a 720p Blu-ray`() {
        val cam = stream(
            addonName = "AddonA",
            url = "https://example.com/cam.m3u8",
            name = "Movie 1080p CAM"
        )
        val bluray = stream(
            addonName = "AddonB",
            url = "https://example.com/bluray.m3u8",
            name = "Movie 720p BluRay"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(cam, bluray),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "1080p|720p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(bluray, selected)
    }

    @Test
    fun `regex mode keeps server order for identical quality matches`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            name = "Movie 1080p WEB-DL"
        )
        val second = stream(
            addonName = "AddonB",
            url = "https://example.com/second.m3u8",
            name = "Movie 1080p WEB-DL"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, second),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "1080p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(first, selected)
    }

    @Test
    fun `blank preferredBingeGroup behaves as disabled`() {
        val first = stream(
            addonName = "AddonA",
            url = "https://example.com/first.m3u8",
            bingeGroup = "group-a"
        )
        val second = stream(
            addonName = "AddonB",
            url = "https://example.com/second.m3u8",
            bingeGroup = "group-b"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(first, second),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "   ",
            preferBingeGroupInSelection = true
        )

        assertEquals(first, selected)
    }

    @Test
    fun `manual mode auto-selects matching bingeGroup when prefer enabled`() {
        // Binge-group continuity is intentionally allowed in MANUAL mode so
        // next-episode / resume can skip the picker when a group was locked in.
        val matched = stream(
            addonName = "AddonA",
            url = "https://example.com/match.m3u8",
            bingeGroup = "same-group"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(matched),
            mode = StreamAutoPlayMode.MANUAL,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "same-group",
            preferBingeGroupInSelection = true
        )

        assertEquals(matched, selected)
    }

    @Test
    fun `plugin binge group is selected when the autoplay source only allows addons`() {
        val plugin = stream(
            addonName = "ExamplePlugin",
            url = "https://example.com/e6.mkv",
            name = "480p",
            bingeGroup = "local-plugin-example-plugin|480"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(plugin),
            mode = StreamAutoPlayMode.MANUAL,
            regexPattern = "",
            source = StreamAutoPlaySource.INSTALLED_ADDONS_ONLY,
            installedAddonNames = setOf("ExampleAddon"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "local-plugin-example-plugin|480",
            preferBingeGroupInSelection = true
        )

        assertEquals(plugin, selected)
    }

    @Test
    fun `plugin binge group selects the played quality instead of the first stream`() {
        val fullHd = stream(
            addonName = "Example",
            url = "https://example.com/1080.m3u8",
            name = "1080p",
            bingeGroup = "local-plugin-example|1080p"
        )
        val hd = stream(
            addonName = "Example",
            url = "https://example.com/720.m3u8",
            name = "720p",
            bingeGroup = "local-plugin-example|720p"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(fullHd, hd),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "local-plugin-example|720p",
            preferBingeGroupInSelection = true
        )

        assertEquals(hd, selected)
    }

    @Test
    fun `plugin binge group keeps the source and label when the episode title and host change`() {
        val saved = pluginBingeGroup(
            scraperId = "src",
            url = "https://cdn-a.example.net/ep1.m3u8",
            name = "ExampleHost",
            title = "Episode 1 Dual Audio",
            quality = "720p"
        )
        val otherLabel = pluginBingeGroup(
            scraperId = "src",
            url = "https://cdn-b.example.net/ep2.m3u8",
            name = "ExampleHost",
            title = "Episode 2 Original",
            quality = "720p"
        )
        val sameLabel = pluginBingeGroup(
            scraperId = "src",
            url = "https://cdn-c.example.net/ep2.m3u8",
            name = "ExampleHost",
            title = "Episode 2 Dual Audio",
            quality = "720p"
        )
        val original = stream(
            addonName = "Example",
            url = "https://example.com/original.m3u8",
            bingeGroup = otherLabel
        )
        val dual = stream(
            addonName = "Example",
            url = "https://example.com/dual.m3u8",
            bingeGroup = sameLabel
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(original, dual),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = saved,
            preferBingeGroupInSelection = true
        )

        assertEquals(dual, selected)
    }

    @Test
    fun `a different plugin quality falls back when that variant is missing`() {
        val fullHd = stream(
            addonName = "Example",
            url = "https://example.com/1080.m3u8",
            bingeGroup = "local-plugin-example|1080p"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(fullHd),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "local-plugin-example|720p",
            preferBingeGroupInSelection = true
        )

        assertEquals(fullHd, selected)
    }

    @Test
    fun `legacy plugin binge group still matches the same provider`() {
        val other = stream(
            addonName = "Other",
            url = "https://example.com/other.m3u8",
            bingeGroup = "local-plugin-other|1080p"
        )
        val provider = stream(
            addonName = "Example",
            url = "https://example.com/1080.m3u8",
            bingeGroup = "local-plugin-example|1080p"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(other, provider),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = emptySet(),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferredBingeGroup = "local-plugin-example",
            preferBingeGroupInSelection = true
        )

        assertEquals(provider, selected)
    }

    @Test
    fun `addon binge group still matches a torrent while its debrid check is running`() {
        val nextFilename = "Show.S01E02.1080p.mkv"
        val checking = stream(
            addonName = "ExampleAddon",
            name = "1080p",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
            bingeGroup = "example-addon|1080p",
            cacheState = StreamDebridCacheState.CHECKING,
            filename = nextFilename
        )
        val otherQuality = stream(
            addonName = "ExampleAddon",
            name = "720p",
            infoHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            bingeGroup = "example-addon|720p",
            cacheState = StreamDebridCacheState.CACHED,
            filename = "Show.S01E02.720p.mkv"
        )

        val filenameMatches = listOf(otherQuality, checking).filter { candidate ->
            FilenameEpisodeMatcher.matches(candidate.behaviorHints?.filename, nextFilename)
        }
        val selected = StreamAutoPlaySelector.selectEarlyBingeGroupMatch(
            filenameMatches,
            "example-addon|1080p"
        )

        assertEquals(checking, selected)
        assertNull(
            StreamAutoPlaySelector.selectEarlyBingeGroupMatch(
                filenameMatches,
                "example-addon|720p"
            )
        )
    }

    @Test
    fun `first stream skips checking and not cached local debrid streams`() {
        val checking = stream(
            addonName = "AddonA",
            name = "Checking",
            infoHash = "abc123",
            cacheState = StreamDebridCacheState.CHECKING
        )
        val notCached = stream(
            addonName = "AddonA",
            name = "Not cached",
            infoHash = "def456",
            cacheState = StreamDebridCacheState.NOT_CACHED
        )
        val unknown = stream(
            addonName = "AddonA",
            name = "Unknown",
            infoHash = "unknown",
            cacheState = StreamDebridCacheState.UNKNOWN
        )
        val cached = stream(
            addonName = "AddonA",
            name = "Cached",
            infoHash = "ghi789",
            cacheState = StreamDebridCacheState.CACHED
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(checking, notCached, unknown, cached),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(cached, selected)
    }

    @Test
    fun `first stream selects a nuvio app link`() {
        val link = stream(addonName = "AddonA", name = "Open details", externalUrl = "mubi://tmdb/movie/603")

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(link),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(link, selected)
    }

    @Test
    fun `first stream selects a stream that only has a YouTube id`() {
        // The two streams an addon such as Newsio returns for a YouTube video: the bare ytId,
        // then the watch page as an external link.
        val youTube = stream(addonName = "AddonA", name = "Play video in app", ytId = "dQw4w9WgXcQ")
        val watchPage = stream(
            addonName = "AddonA",
            name = "Open in YouTube app",
            externalUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(youTube, watchPage),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        if (AppFeaturePolicy.youTubeTrailerPlaybackEnabled) {
            assertEquals(youTube, selected)
        } else {
            // Without in-app playback the video would open externally, like the watch page.
            assertNull(selected)
        }
    }

    @Test
    fun `first stream skips a blank YouTube id`() {
        val blank = stream(addonName = "AddonA", name = "Blank", ytId = "  ")
        val direct = stream(addonName = "AddonA", url = "https://example.com/direct.m3u8")

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(blank, direct),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        assertEquals(direct, selected)
    }

    @Test
    fun `regex mode selects a matching stream that only has a YouTube id`() {
        val direct = stream(addonName = "AddonA", url = "https://example.com/direct.m3u8", name = "Mirror")
        val youTube = stream(addonName = "AddonA", name = "YouTube", ytId = "dQw4w9WgXcQ")

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(direct, youTube),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "youtube",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet()
        )

        if (AppFeaturePolicy.youTubeTrailerPlaybackEnabled) {
            assertEquals(youTube, selected)
        } else {
            assertNull(selected)
        }
    }

    @Test
    fun `orderAddonStreams keeps cached local torrent groups in installed addon order`() {
        val regular = addonStreams(
            "AddonA",
            stream(
                addonName = "AddonA",
                url = "https://example.com/regular.m3u8"
            )
        )
        val cachedDebrid = addonStreams(
            "AddonB",
            stream(
                addonName = "AddonB",
                infoHash = "abc123",
                cacheState = StreamDebridCacheState.CACHED
            )
        )

        val ordered = StreamAutoPlaySelector.orderAddonStreams(
            streams = listOf(regular, cachedDebrid),
            installedOrder = listOf("AddonA", "AddonB")
        )

        assertEquals(listOf(regular, cachedDebrid), ordered)
    }

    @Test
    fun `built-in Usenet is an addon source for the auto-play scope`() {
        val usenet = stream(addonName = com.nuvio.tv.core.usenet.BuiltInUsenetService.GROUP_NAME, name = "4K • Usenet • A")
            .copy(nzbUrl = "https://indexer.test/nzb/1", servers = listOf("nntps://news.test:563/20"))
        val plugin = stream(addonName = "Plugin", url = "https://example.com/plugin.m3u8")
        fun select(source: StreamAutoPlaySource, addons: Set<String> = emptySet(), plugins: Set<String> = emptySet()) =
            StreamAutoPlaySelector.selectAutoPlayStream(
                streams = listOf(usenet, plugin),
                mode = StreamAutoPlayMode.FIRST_STREAM,
                regexPattern = "",
                source = source,
                installedAddonNames = setOf("AddonA"),
                selectedAddons = addons,
                selectedPlugins = plugins
            )
        assertEquals(usenet, select(StreamAutoPlaySource.INSTALLED_ADDONS_ONLY))
        if (AppFeaturePolicy.pluginsEnabled) {
            assertEquals(plugin, select(StreamAutoPlaySource.ENABLED_PLUGINS_ONLY))
        }
        // Allowed like an addon; a plugin selection no longer leaves it out.
        assertEquals(plugin, select(StreamAutoPlaySource.ALL_SOURCES, addons = setOf("AddonA")))
        assertEquals(usenet, select(StreamAutoPlaySource.ALL_SOURCES,
            addons = setOf(com.nuvio.tv.core.usenet.BuiltInUsenetService.GROUP_NAME), plugins = setOf("Other")))
    }

    @Test
    fun `regex mode excludes server stream by filename quality`() {
        // Server streams often show a plain display name while the real
        // quality lives only in the filename; the default exclusion
        // regex must still see it (maxQuality ANY isolates the regex path).
        val server4k = stream(
            addonName = "Jellyfin · PenguPlay",
            name = "HEVC MKV",
            filename = "Dune.Part.Three.2026.2160p.WEB-DL.mkv",
            videoSize = 1_000_000_000L,
            serverTarget = serverTarget()
        )
        val addon1080 = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "Movie 1080p WEB-DL"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(server4k, addon1080),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "^(?!.*\\b(4k|2160p|1440p)\\b).*$",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "ANY",
            maxSizeMb = 3072L
        )

        assertEquals(addon1080, selected)
    }

    @Test
    fun `caps exclude oversized server stream when a fitting stream exists`() {
        val serverBig = stream(
            addonName = "Jellyfin · PenguPlay",
            name = "1080p MKV",
            filename = "Dune.Part.Three.2026.1080p.WEB-DL.mkv",
            videoSize = 4_650_000_000L,
            serverTarget = serverTarget()
        )
        val addonFits = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "Movie 1080p WEB-DL",
            videoSize = 1_500_000_000L
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(serverBig, addonFits),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "1080p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(addonFits, selected)
    }

    @Test
    fun `first stream mode respects caps for a server stream listed first`() {
        val serverBig = stream(
            addonName = "Jellyfin · PenguPlay",
            name = "1080p MKV",
            filename = "Dune.Part.Three.2026.1080p.WEB-DL.mkv",
            videoSize = 4_650_000_000L,
            serverTarget = serverTarget()
        )
        val addonFits = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "Movie 720p WEB-DL",
            videoSize = 1_400_000_000L
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(serverBig, addonFits),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(addonFits, selected)
    }

    @Test
    fun `server stream that fits caps and regex can still win best match`() {
        val server1080 = stream(
            addonName = "Jellyfin · PenguPlay",
            name = "1080p MKV",
            filename = "Dune.Part.Three.2026.1080p.WEB-DL.mkv",
            videoSize = 1_500_000_000L,
            serverTarget = serverTarget()
        )
        val addon720 = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "Movie 720p WEB-DL",
            videoSize = 1_400_000_000L
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(addon720, server1080),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "1080p|720p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(server1080, selected)
    }

    @Test
    fun `resolution outranks prefix so 1080p beats a 720p Blu-ray`() {
        val bluray720 = stream(
            addonName = "AddonA",
            url = "https://example.com/bluray.m3u8",
            name = "Movie 720p BluRay"
        )
        val webRip1080 = stream(
            addonName = "AddonB",
            url = "https://example.com/webrip.m3u8",
            name = "Movie 1080p WEBRip"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(webRip1080, bluray720),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "720p|1080p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(webRip1080, selected)
    }

    @Test
    fun `HLS delivery outranks progressive at the same resolution`() {
        val progressive = stream(
            addonName = "AddonA",
            url = "https://example.com/movie.mp4",
            name = "Movie 1080p WEB-DL"
        )
        val hls = stream(
            addonName = "AddonB",
            url = "https://example.com/movie.m3u8",
            name = "Movie 1080p WEB-DL"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(progressive, hls),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "1080p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(hls, selected)
    }

    @Test
    fun `below 720p prefix does not outrank HD streams`() {
        val bluray480 = stream(
            addonName = "AddonA",
            url = "https://example.com/bluray480.m3u8",
            name = "Movie 480p BluRay"
        )
        val webRip720 = stream(
            addonName = "AddonB",
            url = "https://example.com/webrip720.m3u8",
            name = "Movie 720p WEBRip"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(bluray480, webRip720),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "480p|720p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(webRip720, selected)
    }

    @Test
    fun `hdrip ranks between webrip and hdtv at the same resolution`() {
        val hdtv = stream(
            addonName = "AddonA",
            url = "https://example.com/hdtv.m3u8",
            name = "Movie 1080p HDTV"
        )
        val hdrip = stream(
            addonName = "AddonB",
            url = "https://example.com/hdrip.m3u8",
            name = "Movie 1080p HDRip"
        )
        val webrip = stream(
            addonName = "AddonC",
            url = "https://example.com/webrip.m3u8",
            name = "Movie 1080p WEBRip"
        )

        fun select(streams: List<Stream>) = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = streams,
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "1080p",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB", "AddonC"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(hdrip, select(listOf(hdtv, hdrip)))
        assertEquals(webrip, select(listOf(hdrip, webrip)))
    }

    @Test
    fun `early play bar accepts HD streams with top prefixes`() {
        assertTrue(
            StreamAutoPlaySelector.isGoodEnoughForEarlyPlay(
                stream(addonName = "AddonA", name = "Movie 720p BluRay")
            )
        )
        assertTrue(
            StreamAutoPlaySelector.isGoodEnoughForEarlyPlay(
                stream(addonName = "AddonA", name = "Movie 720p REMUX")
            )
        )
        assertTrue(
            StreamAutoPlaySelector.isGoodEnoughForEarlyPlay(
                stream(addonName = "AddonA", name = "Movie 1080p WEB-DL")
            )
        )
        assertTrue(
            StreamAutoPlaySelector.isGoodEnoughForEarlyPlay(
                stream(addonName = "AddonA", name = "Movie 1080p HDRip")
            )
        )
    }

    @Test
    fun `early play bar rejects sub-HD and low HD streams`() {
        assertFalse(
            StreamAutoPlaySelector.isGoodEnoughForEarlyPlay(
                stream(addonName = "AddonA", name = "Movie 720p WEBRip")
            )
        )
        assertFalse(
            StreamAutoPlaySelector.isGoodEnoughForEarlyPlay(
                stream(addonName = "AddonA", name = "Movie 480p REMUX")
            )
        )
        assertFalse(
            StreamAutoPlaySelector.isGoodEnoughForEarlyPlay(
                stream(addonName = "AddonA", name = "Movie 1080p CAM")
            )
        )
    }

    @Test
    fun `early play bar reads server stream quality from filename`() {
        val server = stream(
            addonName = "Jellyfin · PenguPlay",
            name = "HEVC MKV",
            filename = "Movie.2026.1080p.BluRay.mkv",
            serverTarget = serverTarget()
        )

        assertTrue(StreamAutoPlaySelector.isGoodEnoughForEarlyPlay(server))
    }

    @Test
    fun `default regex falls back to best caps-fitting stream when filename trips exclusion`() {
        // Declared stream is 1080p and fits the caps, but the filename
        // mentions 2160p, so the default exclusion regex rejects it;
        // selection must still auto-play it instead of showing the picker.
        val server = stream(
            addonName = "Jellyfin · PenguPlay",
            name = "1080p MKV",
            filename = "Ramayana.2026.2160p.WEB-DL.HEVC.mkv",
            videoSize = 2_630_000_000L,
            serverTarget = serverTarget()
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(server),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = PlayerSettings.DEFAULT_STREAM_AUTO_PLAY_REGEX,
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(server, selected)
    }

    @Test
    fun `custom regex picks best non-matching stream when nothing matches`() {
        val server = stream(
            addonName = "Jellyfin · PenguPlay",
            name = "1080p MKV",
            filename = "Ramayana.2026.2160p.WEB-DL.HEVC.mkv",
            videoSize = 2_630_000_000L,
            serverTarget = serverTarget()
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(server),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "HDRip",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        // The pattern orders the pool instead of filtering it: with no
        // match anywhere, the best remaining stream is still played
        // (everything else sits at the end, ahead of the picker).
        assertEquals(server, selected)
    }

    @Test
    fun `regex mode prefers prefix over codec within the size limit`() {
        // Prefix ranks ahead of resolution and codec: the REMUX wins
        // even though the WEB-DL is the codec-labelled one (codec is
        // the last preference, nothing is excluded).
        val hevcRemux = stream(
            addonName = "AddonA",
            url = "https://example.com/hevc.m3u8",
            name = "Movie 2026 1080p REMUX HEVC"
        )
        val avcWeb = stream(
            addonName = "AddonB",
            url = "https://example.com/avc.m3u8",
            name = "Movie 2026 720p WEB-DL AVC"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(hevcRemux, avcWeb),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = PlayerSettings.DEFAULT_STREAM_AUTO_PLAY_REGEX,
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(hevcRemux, selected)
    }

    @Test
    fun `selected codec preset outranks codec tier`() {
        // With an HEVC preset selected, HEVC matches rank first even
        // though the codec tier would otherwise demote them.
        val avc1080 = stream(
            addonName = "AddonA",
            url = "https://example.com/avc1080.m3u8",
            name = "Movie 2026 1080p WEB-DL AVC"
        )
        val hevc720 = stream(
            addonName = "AddonB",
            url = "https://example.com/hevc720.m3u8",
            name = "Movie 2026 720p WEB-DL HEVC"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(avc1080, hevc720),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "(hevc|x265|h\\.265)",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L
        )

        assertEquals(hevc720, selected)
    }

    @Test
    fun `within size limit outranks prefix`() {
        // Both fit the quality cap; only the WEB-DL fits the size
        // limit, so it wins despite the REMUX prefix.
        val overLimitRemux = stream(
            addonName = "AddonA",
            url = "https://example.com/big.m3u8",
            name = "Movie 2026 1080p REMUX",
            videoSize = 2_630_000_000L
        )
        val inLimitWeb = stream(
            addonName = "AddonB",
            url = "https://example.com/small.m3u8",
            name = "Movie 2026 720p WEB-DL",
            videoSize = 1_500_000_000L
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(overLimitRemux, inLimitWeb),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = PlayerSettings.DEFAULT_STREAM_AUTO_PLAY_REGEX,
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 2048L
        )

        assertEquals(inLimitWeb, selected)
    }

    @Test
    fun `audio language preference picks matching language stream`() {
        val english = stream(
            addonName = "AddonA",
            url = "https://example.com/english.m3u8",
            name = "Movie 2026 1080p WEB-DL English DD5.1"
        )
        val hindi = stream(
            addonName = "AddonA",
            url = "https://example.com/hindi.m3u8",
            name = "Movie 2026 1080p WEB-DL Hindi DD5.1"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(english, hindi),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = PlayerSettings.DEFAULT_STREAM_AUTO_PLAY_REGEX,
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L,
            audioLanguages = listOf("Hindi")
        )

        assertEquals(hindi, selected)
    }

    @Test
    fun `chosen language beats a higher quality stream in another language`() {
        val korean = stream(
            addonName = "AddonA",
            url = "https://example.com/korean.m3u8",
            name = "Show S01E01 1080p WEB-DL Korean"
        )
        val english = stream(
            addonName = "AddonA",
            url = "https://example.com/english720.m3u8",
            name = "Show S01E01 720p WEB-DL English"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(korean, english),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = PlayerSettings.DEFAULT_STREAM_AUTO_PLAY_REGEX,
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            audioLanguages = listOf("English"),
            originalAudioLanguage = "ko"
        )

        assertEquals(english, selected)
    }

    @Test
    fun `multi dual audio preference picks dual audio stream`() {
        val english = stream(
            addonName = "AddonA",
            url = "https://example.com/english2.m3u8",
            name = "Movie 2026 1080p WEB-DL English"
        )
        val dual = stream(
            addonName = "AddonA",
            url = "https://example.com/dual.m3u8",
            name = "Movie 2026 1080p WEB-DL Dual Audio Hindi-English"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(english, dual),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = PlayerSettings.DEFAULT_STREAM_AUTO_PLAY_REGEX,
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "1080p",
            maxSizeMb = 3072L,
            audioLanguages = listOf(AUTO_PLAY_AUDIO_MULTI_LABEL)
        )

        assertEquals(dual, selected)
    }

    private fun serverTarget(): ServerPlaybackTarget =
        ServerPlaybackTarget(ServerItemRef("connection-1", "item-1"), "media-source-1")

    @Test
    fun `no auto-select when every stream exceeds the quality cap`() {
        val overLimit = stream(
            addonName = "AddonA",
            url = "https://example.com/over.m3u8",
            name = "Movie 2026 1080p WEB-DL",
            videoSize = 3_000_000_000L
        )
        val inLimit = stream(
            addonName = "AddonB",
            url = "https://example.com/in.m3u8",
            name = "Movie 2026 1080p WEB-DL",
            videoSize = 1_500_000_000L
        )

        // Both exceed the 720p quality cap (one also exceeds the size
        // cap), so nothing fits the configured caps: autoplay must
        // refuse to pick either and let the picker open instead of
        // falling back to ranking the full list.
        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(overLimit, inLimit),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = PlayerSettings.DEFAULT_STREAM_AUTO_PLAY_REGEX,
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("AddonA", "AddonB"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            maxQuality = "720p",
            maxSizeMb = 2048L
        )

        assertNull(selected)
    }

    @Test
    fun `same release match finds next episode by filename tokens across addons`() {
        val current = "Series.Name.S01E02.The.Beginning.2024.1080p.WEB-DL.x264-GROUP.mkv"
        val unrelated = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "Other Show 2024 2160p REMUX HEVC",
            filename = "Other.Show.S03E09.Finale.2024.2160p.REMUX.HEVC-GRP2.mkv"
        )
        val nextEp = stream(
            addonName = "PenguPlay",
            url = "https://example.com/b.m3u8",
            name = "960p",
            filename = "Series.Name.S01E03.A.Different.Title.2024.1080p.WEB-DL.x264-GROUP.mkv"
        )

        val selected = StreamAutoPlaySelector.selectSameReleaseForNextEpisode(
            streams = listOf(unrelated, nextEp),
            currentFilename = current,
            preferredAddonName = "PenguPlay"
        )

        assertEquals(nextEp, selected)
    }

    @Test
    fun `same release match returns null when nothing is close`() {
        val current = "Series.Name.S01E02.The.Beginning.2024.1080p.WEB-DL.x264-GROUP.mkv"
        val unrelated = stream(
            addonName = "AddonA",
            url = "https://example.com/a.m3u8",
            name = "Other 2024 2160p REMUX",
            filename = "Other.Show.S03E09.Finale.2024.2160p.REMUX.HEVC-GRP2.mkv"
        )

        val selected = StreamAutoPlaySelector.selectSameReleaseForNextEpisode(
            streams = listOf(unrelated),
            currentFilename = current,
            preferredAddonName = "AddonA"
        )

        assertNull(selected)
    }

    @Test
    fun `direct stream beats higher ranked torrent when direct streams are preferred`() {
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 2.5GB",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )
        val direct = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p WEB-DL 1.5GB"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(torrent, direct),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "Movie",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("Torrentio", "Plugin"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferDirectOverTorrentOnly = true
        )

        assertEquals(direct, selected)
    }

    @Test
    fun `warmed torrent is instant-play eligible and not demoted behind direct`() {
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 2.5GB",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )
        val direct = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p WEB-DL 1.5GB"
        )
        val warmed = setOf("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")

        // Cold torrent: never instant. Warmed torrent: instant at 1080p+.
        assertFalse(StreamAutoPlaySelector.isInstantPlayStream(torrent, "2160P"))
        assertTrue(
            StreamAutoPlaySelector.isInstantPlayStream(
                torrent,
                "2160P",
                warmedInfoHashes = warmed
            )
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(torrent, direct),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "Movie",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("Torrentio", "Plugin"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferDirectOverTorrentOnly = true,
            warmedInfoHashes = warmed
        )

        assertEquals(torrent, selected)

        // Same resolution and label: the warmed torrent beats the
        // direct stream even when the direct is listed first.
        val direct1080 = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p WEB-DL 1.5GB"
        )
        val torrent1080 = stream(
            addonName = "Torrentio",
            name = "Movie 1080p WEB-DL 1.5GB",
            infoHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        )
        val selected1080 = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(direct1080, torrent1080),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "Movie",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("Torrentio", "Plugin"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferDirectOverTorrentOnly = true,
            warmedInfoHashes = setOf("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb")
        )
        assertEquals(torrent1080, selected1080)
    }

    @Test
    fun `oversized warmed torrent is not excluded by the size cap in test build`() {
        // The Ramayana pattern: the 1080p Torrentio file is over the
        // 2560MB autoplay cap, so the cap used to filter it out of the
        // pool entirely and autoplay never tried it -- while a manual
        // pick (no cap) started in seconds because its metadata was
        // already warmed on the detail page.
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 1080p BluRay 3.5GB",
            infoHash = "cccccccccccccccccccccccccccccccccccccccc"
        )
        val direct = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p WEB-DL 1.5GB"
        )
        val warmed = setOf("cccccccccccccccccccccccccccccccccccccccc")

        fun selectWith(warmedHashes: Set<String>, preferDirect: Boolean, streams: List<Stream>) =
            StreamAutoPlaySelector.selectAutoPlayStream(
                streams = streams,
                mode = StreamAutoPlayMode.REGEX_MATCH,
                regexPattern = "Movie",
                source = StreamAutoPlaySource.ALL_SOURCES,
                installedAddonNames = setOf("Torrentio", "Plugin"),
                selectedAddons = emptySet(),
                selectedPlugins = emptySet(),
                maxQuality = "1080p",
                maxSizeMb = 2560L,
                preferDirectOverTorrentOnly = preferDirect,
                warmedInfoHashes = warmedHashes
            )

        // Warmed + test build: the oversized warmed torrent is in the
        // pool and wins at the same resolution.
        assertEquals(torrent, selectWith(warmed, true, listOf(direct, torrent)))
        // Cold torrent: still cap-excluded, direct plays.
        assertEquals(direct, selectWith(emptySet(), true, listOf(direct, torrent)))
        // Regular-build semantics (direct preference off): the cap
        // still excludes the oversized torrent even when warmed
        // hashes are passed.
        assertEquals(direct, selectWith(warmed, false, listOf(direct, torrent)))
        // The exemption is size-only: a warmed 2160p torrent still
        // loses to the 1080p quality cap.
        val torrent2160 = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 3.5GB",
            infoHash = "dddddddddddddddddddddddddddddddddddddddd"
        )
        assertEquals(
            direct,
            selectWith(
                setOf("dddddddddddddddddddddddddddddddddddddddd"),
                true,
                listOf(direct, torrent2160)
            )
        )
    }
    @Test
    fun `warmed torrent competes in regex group even when its labels miss the pattern`() {
        // Torrentio streams carry sparse labels (often little more
        // than a quality tag -- no audio languages, sometimes no
        // release prefix the pattern expects), so a pattern the
        // direct streams match can leave the warmed torrent in the
        // fallback group and autoplay plays a slow direct instead,
        // while the same torrent tapped manually starts in seconds.
        // ClipBox has no filename-pattern gate on its fast path: it
        // ranks by quality/speed and falls back on stall. The test
        // build mirrors that for warmed torrents only.
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 1080p BluRay 1.5GB",
            infoHash = "eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"
        )
        val direct = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p WEB-DL 1.5GB"
        )
        val warmed = setOf("eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee")

        fun selectWith(warmedHashes: Set<String>, preferDirect: Boolean) =
            StreamAutoPlaySelector.selectAutoPlayStream(
                streams = listOf(direct, torrent),
                mode = StreamAutoPlayMode.REGEX_MATCH,
                regexPattern = "WEB-DL",
                source = StreamAutoPlaySource.ALL_SOURCES,
                installedAddonNames = setOf("Torrentio", "Plugin"),
                selectedAddons = emptySet(),
                selectedPlugins = emptySet(),
                preferDirectOverTorrentOnly = preferDirect,
                warmedInfoHashes = warmedHashes
            )

        // Only the direct matches "WEB-DL"; the warmed torrent still
        // wins in the test build (same tier/resolution, warmed step).
        assertEquals(torrent, selectWith(warmed, true))
        // Cold torrent: regex group + direct-first still exclude it.
        assertEquals(direct, selectWith(emptySet(), true))
        // Regular-build semantics unchanged: the regex group decides.
        assertEquals(direct, selectWith(warmed, false))
    }

    @Test
    fun `torrent keeps quality ranking when direct preference is off`() {
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 2.5GB",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )
        val direct = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p WEB-DL 1.5GB"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(torrent, direct),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "Movie",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("Torrentio", "Plugin"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferDirectOverTorrentOnly = false
        )

        assertEquals(torrent, selected)
    }

    @Test
    fun `torrent is still picked as last resort when no direct stream exists`() {
        val torrent720 = stream(
            addonName = "Torrentio",
            name = "Movie 720p WEB-DL 900MB",
            infoHash = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        )
        val torrent2160 = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 2.5GB",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )

        val selected = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(torrent720, torrent2160),
            mode = StreamAutoPlayMode.REGEX_MATCH,
            regexPattern = "Movie",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("Torrentio"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferDirectOverTorrentOnly = true
        )

        assertEquals(torrent2160, selected)
    }

    @Test
    fun `first stream mode also prefers a later direct stream over an earlier torrent`() {
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 2.5GB",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )
        val direct = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p WEB-DL 1.5GB"
        )

        val preferred = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(torrent, direct),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("Torrentio", "Plugin"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferDirectOverTorrentOnly = true
        )
        val unpreferred = StreamAutoPlaySelector.selectAutoPlayStream(
            streams = listOf(torrent, direct),
            mode = StreamAutoPlayMode.FIRST_STREAM,
            regexPattern = "",
            source = StreamAutoPlaySource.ALL_SOURCES,
            installedAddonNames = setOf("Torrentio", "Plugin"),
            selectedAddons = emptySet(),
            selectedPlugins = emptySet(),
            preferDirectOverTorrentOnly = false
        )

        assertEquals(direct, preferred)
        assertEquals(torrent, unpreferred)
    }

    @Test
    fun `top quality early play never locks a torrent when direct streams are preferred`() {
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 2.5GB",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )
        val direct = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p BluRay 1.5GB"
        )

        assertFalse(
            StreamAutoPlaySelector.isTopQualityForEarlyPlay(
                torrent,
                maxQuality = "ANY",
                preferDirectOverTorrentOnly = true
            )
        )
        assertTrue(
            StreamAutoPlaySelector.isTopQualityForEarlyPlay(
                torrent,
                maxQuality = "ANY",
                preferDirectOverTorrentOnly = false
            )
        )
        assertTrue(
            StreamAutoPlaySelector.isTopQualityForEarlyPlay(
                direct,
                maxQuality = "ANY",
                preferDirectOverTorrentOnly = true
            )
        )
    }

    @Test
    fun `instant play locks a direct 1080p stream without release prefix`() {
        val direct = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-1080p.m3u8",
            name = "Movie 1080p"
        )

        assertTrue(
            StreamAutoPlaySelector.isInstantPlayStream(direct, maxQuality = "ANY")
        )
    }

    @Test
    fun `instant play locks a labelled 720p HD stream but not an unlabelled one`() {
        val labelled = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-720p.m3u8",
            name = "Movie 720p WEB-DL"
        )
        val unlabelled = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-720p.m3u8",
            name = "Movie 720p"
        )

        assertTrue(
            StreamAutoPlaySelector.isInstantPlayStream(labelled, maxQuality = "ANY")
        )
        assertFalse(
            StreamAutoPlaySelector.isInstantPlayStream(unlabelled, maxQuality = "ANY")
        )
        // At a 720p cap the unlabelled 720p is already the best it can be.
        assertTrue(
            StreamAutoPlaySelector.isInstantPlayStream(unlabelled, maxQuality = "720P")
        )
    }

    @Test
    fun `instant play never locks sub-HD, CAM or torrent-only streams`() {
        val subHd = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-480p.m3u8",
            name = "Movie 480p WEB-DL"
        )
        val cam = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-cam.m3u8",
            name = "Movie 1080p CAM"
        )
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 2.5GB",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )

        assertFalse(StreamAutoPlaySelector.isInstantPlayStream(subHd, maxQuality = "ANY"))
        assertFalse(StreamAutoPlaySelector.isInstantPlayStream(cam, maxQuality = "ANY"))
        assertFalse(StreamAutoPlaySelector.isInstantPlayStream(torrent, maxQuality = "ANY"))
    }

    @Test
    fun `below HD is true for sub-HD and CAM but false for HD and torrent releases`() {
        val subHd = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-480p.m3u8",
            name = "Movie 480p WEB-DL"
        )
        val cam = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-cam.m3u8",
            name = "Movie 1080p CAM"
        )
        val hd = stream(
            addonName = "Plugin",
            url = "https://example.com/movie-720p.m3u8",
            name = "Movie 720p"
        )
        val torrent = stream(
            addonName = "Torrentio",
            name = "Movie 2160p BluRay 2.5GB",
            infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        )

        assertTrue(StreamAutoPlaySelector.isBelowHd(subHd))
        assertTrue(StreamAutoPlaySelector.isBelowHd(cam))
        assertFalse(StreamAutoPlaySelector.isBelowHd(hd))
        assertFalse(StreamAutoPlaySelector.isBelowHd(torrent))
    }

    @Test
    fun `torrent seed count parses Torrentio style labels`() {
        val seeded = stream(
            addonName = "Torrentio",
            name = "Jaws 1975 1080p BluRay H264 AAC-RARBG \uD83D\uDC64 14 \uD83D\uDCBE 2.36 GB"
        )
        val unseeded = stream(
            addonName = "Torrentio",
            name = "Jaws 1975 1080p BluRay"
        )

        assertEquals(14, StreamAutoPlaySelector.torrentSeedCount(seeded))
        assertEquals(-1, StreamAutoPlaySelector.torrentSeedCount(unseeded))
    }

    private fun stream(
        addonName: String,
        url: String? = null,
        name: String? = null,
        bingeGroup: String? = null,
        infoHash: String? = null,
        cacheState: StreamDebridCacheState? = null,
        ytId: String? = null,
        externalUrl: String? = null,
        filename: String? = null,
        videoSize: Long? = null,
        serverTarget: ServerPlaybackTarget? = null
    ): Stream = Stream(
        name = name,
        title = null,
        description = null,
        url = url,
        ytId = ytId,
        infoHash = infoHash,
        fileIdx = null,
        externalUrl = externalUrl,
        behaviorHints = StreamBehaviorHints(
            notWebReady = null,
            bingeGroup = bingeGroup,
            countryWhitelist = null,
            proxyHeaders = null,
            videoSize = videoSize,
            filename = filename
        ),
        addonName = addonName,
        addonLogo = null,
        serverTarget = serverTarget,
        debridCacheStatus = cacheState?.let {
            StreamDebridCacheStatus(
                providerId = "torbox",
                providerName = "Torbox",
                state = it
            )
        }
    )

    private fun addonStreams(
        addonName: String,
        vararg streams: Stream
    ): AddonStreams = AddonStreams(
        addonName = addonName,
        addonLogo = null,
        streams = streams.toList()
    )
}

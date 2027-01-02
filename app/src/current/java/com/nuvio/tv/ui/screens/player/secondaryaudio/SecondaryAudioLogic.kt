package com.nuvio.tv.ui.screens.player.secondaryaudio

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/*
 * Pure logic of "audio from another stream": no Android imports, so it can be tested on its own.
 */

/** A language to look for. [code] is the 2-letter code. */
internal data class WantedAudio(val code: String, val label: String)

internal object AudioPlan {
    /**
     * Which languages are worth fetching from another stream, best first. Preference is Hindi,
     * English, then the title's original language. Anything ranked at or below what the file
     * already has is not wanted; a file with Hindi needs nothing.
     *
     * [fileTracks] holds one entry per audio track: its detected codes, empty when untagged.
     * A file whose only tracks are untagged is taken to carry the original language.
     */
    fun wanted(fileTracks: List<Set<String>>, originalCode: String?, originalLabel: String?): List<WantedAudio> {
        if (fileTracks.isEmpty()) return emptyList()
        val ranked = buildList {
            add(WantedAudio("hi", "Hindi"))
            add(WantedAudio("en", "English"))
            if (originalCode != null) add(WantedAudio(originalCode, originalLabel ?: "Original"))
        }.distinctBy { it.code }
        val present = fileTracks.flatten().toMutableSet()
        if (originalCode != null && fileTracks.all { it.isEmpty() }) present += originalCode
        return ranked.takeWhile { it.code !in present }
    }
}

/** What is known about another stream before opening it. */
internal data class DonorInfo(val id: String, val languages: Set<String>, val sizeBytes: Long?)

internal object DonorRanking {
    private const val MIN_BYTES = 120L * 1024 * 1024

    /** Below this average rate for the whole file, the sound is usually poor as well. */
    private const val THIN_BITS_PER_SECOND = 500_000L

    private val fileExtension = Regex("\\.(?:m2ts|ts|mkv|mp4)(?=\\s|$|\\?)")
    private val lowQuality = Regex(
        "(?<![a-z0-9])(?:cam|camrip|hdcam|hd[ ._-]?cam|telesync|hdts|hd[ ._-]?ts|ts|telecine|hdtc|tc|" +
            "scr|dvdscr|screener|pre[ ._-]?dvd(?:rip)?|workprint|line[ ._-]?audio|sample|trailer)(?![a-z0-9])"
    )

    /**
     * Camera recordings, screeners and the like, by their release tags. Words of the title itself
     * do not count, so that a film called "Cam" is not thrown out.
     */
    fun isLowQuality(releaseText: String, contentTitle: String?): Boolean {
        var text = releaseText.lowercase().replace(fileExtension, " ")
        val titleWords = contentTitle.orEmpty().lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        if (titleWords.isNotEmpty()) {
            val title = Regex("(?<![a-z0-9])" + titleWords.joinToString("[^a-z0-9]+") + "(?![a-z0-9])")
            text = text.replace(title, " ")
        }
        return lowQuality.containsMatchIn(text)
    }

    /**
     * Streams worth trying for [code], best first: tagged with exactly that language, then
     * multi/dual audio, then (original language only) untagged. Within a group the smallest file
     * wins, because the whole file has to be downloaded to get its audio; files so small for
     * their length that the sound is likely poor come after the others.
     */
    fun rank(donors: List<DonorInfo>, code: String, isOriginal: Boolean, mainDurationMs: Long = 0): List<DonorInfo> =
        donors.mapNotNull { donor ->
            val group = when {
                code in donor.languages -> 0
                "multi" in donor.languages || "dual" in donor.languages -> 1
                isOriginal && donor.languages.isEmpty() -> 2
                else -> return@mapNotNull null
            }
            val size = donor.sizeBytes?.takeIf { it > 0 }
            // A few dozen megabytes is a sample or a trailer, not the title.
            if (size != null && size < MIN_BYTES) return@mapNotNull null
            val thin = size != null && mainDurationMs > 0 &&
                size * 8_000 / mainDurationMs < THIN_BITS_PER_SECOND
            Triple(group * 2 + if (thin) 1 else 0, size ?: Long.MAX_VALUE, donor)
        }.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }

    /** A clearly different length means another cut: its audio cannot line up. */
    fun durationCompatible(mainMs: Long, donorMs: Long): Boolean {
        if (mainMs <= 0) return true
        // A length that cannot be checked is not trusted.
        if (donorMs <= 0) return false
        // 5% lets a longer intro or a missing credit roll through.
        return abs(mainMs - donorMs) <= max(mainMs / 20, 90_000L)
    }
}

internal const val FEATURES = 3
internal const val FRAME_US = 20_000L

/**
 * Loudness of one soundtrack in 20 ms frames of media time, split in three bands. Thread safe:
 * the audio thread adds, the analysis thread takes snapshots.
 */
internal class EnvelopeRecorder(private val maxFrames: Int = 4_500) {
    private class Frame {
        val energy = DoubleArray(FEATURES)
        var count = 0
    }

    private val frames = java.util.TreeMap<Long, Frame>()
    private var lowState = 0.0
    private var highState = 0.0
    private var nextTimeUs = Long.MIN_VALUE

    @Synchronized
    fun add(mono: FloatArray, count: Int, sampleRate: Int, startUs: Long) {
        if (sampleRate <= 0 || count <= 0) return
        if (abs(startUs - nextTimeUs) > FRAME_US) {
            lowState = 0.0
            highState = 0.0
        }
        nextTimeUs = startUs + count * 1_000_000L / sampleRate
        val lowAlpha = 1.0 - Math.exp(-2.0 * Math.PI * 250.0 / sampleRate)
        val highAlpha = 1.0 - Math.exp(-2.0 * Math.PI * 3_000.0 / sampleRate)
        var index = Long.MIN_VALUE
        var frame: Frame? = null
        for (i in 0 until count) {
            val x = mono[i].toDouble()
            lowState += lowAlpha * (x - lowState)
            highState += highAlpha * (x - highState)
            val high = x - highState
            val at = (startUs + i * 1_000_000L / sampleRate) / FRAME_US
            if (at != index) {
                index = at
                frame = frames.getOrPut(at) { Frame() }
            }
            frame!!.energy[0] += lowState * lowState
            frame.energy[1] += high * high
            frame.energy[2] += x * x
            frame.count++
        }
        // Keep what is near the newest audio; what a long seek left behind cannot be compared.
        if (index == Long.MIN_VALUE) return
        while (frames.size > 0 && frames.firstKey() < index - maxFrames) frames.pollFirstEntry()
        while (frames.size > 0 && frames.lastKey() > index + maxFrames) frames.pollLastEntry()
        while (frames.size > maxFrames) {
            if (index - frames.firstKey() >= frames.lastKey() - index) frames.pollFirstEntry()
            else frames.pollLastEntry()
        }
    }

    @Synchronized
    fun clear() {
        frames.clear()
        nextTimeUs = Long.MIN_VALUE
    }

    @get:Synchronized
    val size: Int get() = frames.size

    /** Onset strength per band: how much louder each frame is than the one before it. */
    @Synchronized
    fun onsets(): Onsets? {
        if (frames.size < 2) return null
        val first = frames.firstKey()
        val length = (frames.lastKey() - first + 1).toInt()
        val values = Array(FEATURES) { FloatArray(length) }
        val present = BooleanArray(length)
        var previousIndex = Long.MIN_VALUE
        val previous = DoubleArray(FEATURES)
        for ((index, frame) in frames) {
            val level = DoubleArray(FEATURES) { ln(1e-7 + frame.energy[it] / max(1, frame.count)) }
            if (index == previousIndex + 1) {
                val at = (index - first).toInt()
                present[at] = true
                for (band in 0 until FEATURES) values[band][at] = max(0.0, level[band] - previous[band]).toFloat()
            }
            level.copyInto(previous)
            previousIndex = index
        }
        return Onsets(first, values, present)
    }
}

internal class Onsets(val firstFrame: Long, val values: Array<FloatArray>, val present: BooleanArray)

/** One band's independent answer. donor position = main position + [offsetMs]. */
internal data class BandEstimate(val offsetMs: Long, val score: Double, val confident: Boolean)

internal data class SyncEstimate(val offsetMs: Long?, val bands: List<BandEstimate>)

internal object OffsetEstimator {
    const val MAX_LAG_FRAMES = 3_000 // 60 s either way
    private const val MIN_OVERLAP = 750 // 15 s
    private const val AGREE_MS = 60L

    /**
     * Measures the offset once per band, each on its own, then compares the answers. An offset
     * is returned only when at least two confident bands agree and they are not outvoted.
     */
    fun estimate(main: Onsets, donor: Onsets): SyncEstimate {
        val bands = (0 until FEATURES).mapNotNull { band(main, donor, it) }
        val confident = bands.filter { it.confident }
        var best = emptyList<BandEstimate>()
        for (candidate in confident) {
            val group = confident.filter { abs(it.offsetMs - candidate.offsetMs) <= AGREE_MS }
            if (group.size > best.size) best = group
        }
        val agreed = best.size >= 2 && best.size * 2 > confident.size
        return SyncEstimate(if (agreed) best.map { it.offsetMs }.sorted()[best.size / 2] else null, bands)
    }

    private fun band(main: Onsets, donor: Onsets, band: Int): BandEstimate? {
        val a = main.values[band]
        val b = donor.values[band]
        // donor frame (absolute) = main frame (absolute) + lag
        val shift = main.firstFrame - donor.firstFrame
        val scores = DoubleArray(MAX_LAG_FRAMES * 2 + 1) { Double.NaN }
        val overlaps = IntArray(scores.size)
        for (lag in -MAX_LAG_FRAMES..MAX_LAG_FRAMES) {
            val base = shift + lag
            val from = max(0L, -base).toInt()
            val to = minOf(a.size.toLong(), b.size - base).toInt()
            if (to - from < MIN_OVERLAP) continue
            var n = 0
            var sa = 0.0
            var sb = 0.0
            var saa = 0.0
            var sbb = 0.0
            var sab = 0.0
            for (i in from until to) {
                val j = (i + base).toInt()
                if (!main.present[i] || !donor.present[j]) continue
                val x = a[i].toDouble()
                val y = b[j].toDouble()
                n++
                sa += x
                sb += y
                saa += x * x
                sbb += y * y
                sab += x * y
            }
            if (n < MIN_OVERLAP) continue
            val va = saa - sa * sa / n
            val vb = sbb - sb * sb / n
            if (va <= 1e-9 || vb <= 1e-9) continue
            scores[lag + MAX_LAG_FRAMES] = (sab - sa * sb / n) / sqrt(va * vb)
            overlaps[lag + MAX_LAG_FRAMES] = n
        }
        var peak = -1
        for (i in scores.indices) if (!scores[i].isNaN() && (peak < 0 || scores[i] > scores[peak])) peak = i
        if (peak < 0) return null
        var second = 0.0
        for (i in scores.indices) if (abs(i - peak) > 25 && !scores[i].isNaN()) second = max(second, scores[i])
        val score = scores[peak]
        val confident = score >= 0.12 &&
            score * sqrt(overlaps[peak].toDouble()) >= 5.0 &&
            score - second >= 0.3 * score
        return BandEstimate((peak - MAX_LAG_FRAMES) * FRAME_US / 1_000, score, confident)
    }
}

/** What the second player should do this tick to stay with the picture. */
internal sealed interface Follow {
    data class Seek(val positionMs: Long) : Follow
    data class Speed(val speed: Float) : Follow
}

internal object Follower {
    /** [jumped]: the viewer skipped, so the sound has to move at once. */
    fun decide(
        mainPositionMs: Long,
        donorPositionMs: Long,
        offsetMs: Long,
        mainSpeed: Float,
        canSeek: Boolean,
        jumped: Boolean = false
    ): Follow {
        val target = (mainPositionMs + offsetMs).coerceAtLeast(0)
        val error = donorPositionMs - target
        if (abs(error) > 250 && (canSeek || jumped)) return Follow.Seek(target)
        // Small errors are closed by playing a touch slower or faster; pitch is preserved.
        val correction = if (abs(error) < 40) 0f else (error / 2_000f).coerceIn(-0.03f, 0.03f)
        return Follow.Speed(mainSpeed * (1f - correction))
    }
}

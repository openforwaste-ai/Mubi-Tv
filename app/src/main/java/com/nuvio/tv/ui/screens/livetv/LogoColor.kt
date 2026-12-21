package com.nuvio.tv.ui.screens.livetv

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** How light the card behind a logo must be for every part of the logo to show. */
internal enum class Ground { EDGE, DEEP, MIDDLE, PALE }

internal data class LogoTone(val color: Int, val ground: Ground)

/** Already worked out, so scrolling back does not read the same logo again. */
internal val logoTones = LruCache<String, LogoTone>(512)

private const val SIDE = 24
private const val PLAIN = 0xFF5A5D68.toInt()

/** The logo's main colour: its pixels averaged, the vivid ones counting most. */
internal fun logoTone(logo: Bitmap): LogoTone {
    val small = Bitmap.createScaledBitmap(logo, SIDE, SIDE, true)
    val pixels = IntArray(SIDE * SIDE)
    small.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
    if (small !== logo) small.recycle()
    // A logo that comes with its own background gives its colour to the whole card.
    edgeColor(pixels)?.let { return LogoTone(it, Ground.EDGE) }
    val hsv = FloatArray(3)
    // Twelve hue buckets, so two different colours don't average into mud.
    val weight = FloatArray(12)
    val sums = Array(12) { FloatArray(3) }
    var opaque = 0
    var dark = 0
    var bright = 0
    for (pixel in pixels) {
        if (android.graphics.Color.alpha(pixel) < 128) continue
        opaque++
        val luma = android.graphics.Color.luminance(pixel)
        if (luma < 0.12f) dark++ else if (luma > 0.4f) bright++
        android.graphics.Color.colorToHSV(pixel, hsv)
        if (hsv[1] < 0.3f || hsv[2] < 0.25f) continue
        val bucket = (hsv[0] / 30f).toInt().coerceIn(0, 11)
        val w = hsv[1] * hsv[2]
        weight[bucket] += w
        sums[bucket][0] += android.graphics.Color.red(pixel) * w
        sums[bucket][1] += android.graphics.Color.green(pixel) * w
        sums[bucket][2] += android.graphics.Color.blue(pixel) * w
    }
    val best = weight.indices.maxBy { weight[it] }
    val total = weight[best]
    val color = if (total <= 0f) PLAIN else android.graphics.Color.rgb(
        (sums[best][0] / total).toInt(), (sums[best][1] / total).toInt(), (sums[best][2] / total).toInt()
    )
    val ground = when {
        dark <= opaque / 8 -> Ground.DEEP
        // Dark parts and white parts together need a ground between the two.
        bright >= opaque / 6 -> Ground.MIDDLE
        else -> Ground.PALE
    }
    return LogoTone(color, ground)
}

/** The colour along the picture's border, when that border is solid. */
private fun edgeColor(pixels: IntArray): Int? {
    val edge = ArrayList<Int>()
    for (i in 0 until SIDE) {
        edge += pixels[i]; edge += pixels[(SIDE - 1) * SIDE + i]
        edge += pixels[i * SIDE]; edge += pixels[i * SIDE + SIDE - 1]
    }
    if (edge.count { android.graphics.Color.alpha(it) >= 200 } < edge.size * 3 / 4) return null
    fun median(channel: (Int) -> Int) = edge.map(channel).sorted()[edge.size / 2]
    val r = median { android.graphics.Color.red(it) }
    val g = median { android.graphics.Color.green(it) }
    val b = median { android.graphics.Color.blue(it) }
    // A border that is not one colour is part of the picture, not a background.
    val close = edge.count {
        Math.abs(android.graphics.Color.red(it) - r) + Math.abs(android.graphics.Color.green(it) - g) +
            Math.abs(android.graphics.Color.blue(it) - b) < 60
    }
    return if (close >= edge.size * 3 / 4) android.graphics.Color.rgb(r, g, b) else null
}

/** The logo's colour, shaded so that the logo stands out on it. */
internal fun logoWash(tone: LogoTone?): Brush {
    if (tone == null) return Brush.linearGradient(listOf(Color(PLAIN), Color(PLAIN)))
    val base = Color(tone.color)
    val grey = Color(0xFF8C909C)
    val shades = when (tone.ground) {
        Ground.EDGE -> listOf(base, base)
        Ground.PALE -> listOf(lerp(base, Color.White, 0.92f), lerp(base, Color.White, 0.68f))
        Ground.MIDDLE -> listOf(lerp(base, grey, 0.75f), lerp(base, grey, 0.45f))
        Ground.DEEP -> listOf(lerp(base, Color.Black, 0.45f), lerp(base, Color.Black, 0.82f))
    }
    return Brush.linearGradient(shades)
}

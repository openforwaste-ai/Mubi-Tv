package com.nuvio.tv

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The opening animation, like the Apple TV app's launch: on black, our "nuvio tv" wordmark with a
 * small circular spinner turning below it. The lockup and spinner fade together when Home is ready.
 *
 * It sits above the app as a plain view, so it costs nothing to set up, never holds loading back,
 * and is gone from the window once it has played. Any key skips it.
 */
internal class OpeningAnimation private constructor(private val activity: Activity) {
    private val cover: FrameLayout
    private val spinner = LaunchSpinner(activity)
    private val spinnerHost = FrameLayout(activity).apply { alpha = 0f }

    init {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        // Apple-style launch: just the "nuvio tv" name in white, centered on black — no play-mark, no tile.
        val wordmark = ImageView(activity).apply {
            setImageResource(R.drawable.app_logo_wordmark_name)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        cover = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(wordmark, FrameLayout.LayoutParams(dp(WORDMARK_DP), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            val side = (resources.displayMetrics.heightPixels * 64f / 1080f).toInt()
            spinnerHost.addView(spinner, FrameLayout.LayoutParams(side, side, Gravity.CENTER))
            addView(spinnerHost, FrameLayout.LayoutParams(side, side, Gravity.CENTER))
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                spinnerHost.translationY = height * 0.18f
            }
        }
    }

    var visible by mutableStateOf(true)
        private set

    private var held = false
    private var ready = false
    private var leaving = false
    private var skipKey = 0

    private fun start() {
        activity.addContentView(
            cover,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        // Rotate a recorded display list on RenderThread instead of invalidating
        // the entire spinner from a UI-thread ValueAnimator at 24 steps/second.
        spinner.animate().rotation(360f * LONGEST_MS / 1000f)
            .setDuration(LONGEST_MS).setInterpolator(LinearInterpolator()).start()
        spinnerHost.animate().alpha(1f).setStartDelay(SPINNER_DELAY_MS)
            .setDuration(FADE_MS).setInterpolator(LinearInterpolator())
            .withEndAction { held = true; leaveWhenReady() }.start()
        // A safety cap so a very slow load still hands over eventually.
        cover.postDelayed({ leave() }, LONGEST_MS)
    }

    /** The first screen is up; the lockup can go once the minimum hold has passed. */
    fun onContentReady() {
        ready = true
        leaveWhenReady()
    }

    /** True when the key was spent on skipping the animation. */
    fun consumeKey(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) {
            return (skipKey == event.keyCode).also { if (it) skipKey = 0 }
        }
        if (skipKey == event.keyCode) return true
        if (leaving || event.action != KeyEvent.ACTION_DOWN) return false
        skipKey = event.keyCode
        leave()
        return true
    }

    private fun leaveWhenReady() {
        if (held && ready) leave()
    }

    private fun leave() {
        if (leaving) return
        leaving = true
        spinnerHost.animate().cancel()
        cover.animate().alpha(0f).setDuration(FADE_MS).setInterpolator(LinearInterpolator())
            .withEndAction {
                spinner.animate().cancel()
                (cover.parent as? ViewGroup)?.removeView(cover)
                visible = false
            }
            .start()
    }

    /** A static eight-stroke trail. Only the view rotation changes. */
    private class LaunchSpinner(activity: Activity) : View(activity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeCap = Paint.Cap.ROUND
        }

        override fun onDraw(canvas: Canvas) {
            val radius = width / 2f
            paint.strokeWidth = radius * 0.24f
            canvas.translate(radius, radius)
            repeat(8) { index ->
                val light = (index + 1) / 8f
                paint.alpha = (38 + 217 * light * light).toInt()
                canvas.drawLine(0f, -radius * 0.5f, 0f, -radius * 0.88f, paint)
                canvas.rotate(45f)
            }
        }
    }

    companion object {
        private const val WORDMARK_DP = 340
        private const val SPINNER_DELAY_MS = 600L
        private const val FADE_MS = 240L
        private const val LONGEST_MS = 6_000L

        /** Once per process, so coming back to the app never replays it. */
        private var played = false

        fun playOnce(activity: Activity): OpeningAnimation? {
            if (played) return null
            played = true
            if (!ValueAnimator.areAnimatorsEnabled()) return null
            return OpeningAnimation(activity).also { it.start() }
        }
    }
}

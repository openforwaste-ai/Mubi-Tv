package com.nuvio.tv.ui.screens.home

import android.animation.ValueAnimator
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nuvio.tv.OpeningAnimation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StartupSplashOverlayInstrumentedTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun onlyOneOpeningViewAppearsAndItLeavesWithoutRecomposingHome() {
        var compositions = 0
        compose.setContent {
            SideEffect { compositions++ }
            Box(Modifier.fillMaxSize())
        }
        compose.waitForIdle()
        val initialCompositions = compositions
        val root = compose.activity.findViewById<ViewGroup>(android.R.id.content)
        val initialChildren = compose.runOnIdle { root.childCount }
        val opening = compose.runOnIdle {
            val first = OpeningAnimation.playOnce(compose.activity)
            assertNull(OpeningAnimation.playOnce(compose.activity))
            if (!ValueAnimator.areAnimatorsEnabled()) assertNull(first)
            assertEquals(initialChildren + if (first == null) 0 else 1, root.childCount)
            first?.onContentReady()
            first
        }
        compose.waitUntil(timeoutMillis = 10_000) { opening?.visible != true }
        compose.runOnIdle {
            assertEquals(initialChildren, root.childCount)
            assertEquals(initialCompositions, compositions)
        }
    }
}

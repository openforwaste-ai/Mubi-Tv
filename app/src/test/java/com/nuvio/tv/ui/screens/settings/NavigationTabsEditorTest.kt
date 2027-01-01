package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import com.nuvio.tv.ui.navigation.Screen
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Drives the real "navigation tabs" editor the way a finger and a remote do. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
// No TLS here, and the app's Conscrypt has no desktop native library.
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
class NavigationTabsEditorTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf(LayoutSettingsUiState())
    private lateinit var inputMode: InputModeManager

    private val home = Screen.Home.route
    private val discover = Screen.Discover.route
    private val search = Screen.Search.route

    private fun show() {
        compose.setContent {
            inputMode = LocalInputModeManager.current
            NuvioTheme {
                // Same nesting as the settings screen: a lazy list holding the section.
                LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        Column {
                            LayoutSidebarSection(state) { event ->
                                when (event) {
                                    is LayoutSettingsEvent.SetSidebarTabOrder ->
                                        state = state.copy(sidebarTabOrder = event.order)
                                    is LayoutSettingsEvent.SetSidebarTabHidden ->
                                        state = state.copy(
                                            hiddenSidebarRoutes = if (event.hidden) {
                                                state.hiddenSidebarRoutes + event.route
                                            } else {
                                                state.hiddenSidebarRoutes - event.route
                                            }
                                        )
                                    else -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag("nav_tab_grip_$search").performScrollTo()
        compose.waitForIdle()
    }

    private fun grip(route: String) = compose.onNodeWithTag("nav_tab_grip_$route")
    private fun switch(route: String) = compose.onNodeWithTag("nav_tab_switch_$route")

    private fun indexOf(route: String) = state.sidebarTabOrder.indexOf(route)

    /** Finger drag in small steps, like a real swipe. With [holdMillis] it starts on the row's label. */
    private fun dragDown(route: String, rows: Float, holdMillis: Long = 0) {
        grip(route).performTouchInput {
            // Coordinates are the grip's: two and a half grips to the right is the label.
            down(if (holdMillis > 0) Offset(width * 2.5f, centerY) else center)
            if (holdMillis > 0) advanceEventTime(holdMillis)
            val step = Offset(0f, height * 1.7f * rows / 20f)
            repeat(20) { moveBy(step, delayMillis = 16) }
            up()
        }
        compose.waitForIdle()
    }

    @Test
    fun switchHidesAndShowsATab() {
        show()
        switch(discover).performClick()
        compose.waitForIdle()
        assertTrue("hidden after first tap", discover in state.hiddenSidebarRoutes)
        switch(discover).performClick()
        compose.waitForIdle()
        assertTrue("shown after second tap", discover !in state.hiddenSidebarRoutes)
    }

    @Test
    fun draggingTheGripReorders() {
        show()
        dragDown(home, rows = 2f)
        assertTrue("Home moved down, order=${state.sidebarTabOrder}", indexOf(home) > 0)
        switch(discover).assertIsEnabled()
    }

    @Test
    fun longPressThenDragReorders() {
        show()
        dragDown(home, rows = 2f, holdMillis = 900)
        assertTrue("Home moved down, order=${state.sidebarTabOrder}", indexOf(home) > 0)
        switch(discover).assertIsEnabled()
    }

    @Test
    fun longPressWithoutDraggingDoesNotLockTheSwitches() {
        show()
        grip(home).performTouchInput {
            down(Offset(width * 2.5f, centerY))
            advanceEventTime(900)
            move()
            up()
        }
        compose.waitForIdle()
        switch(discover).assertIsEnabled()
    }

    @Test
    fun tappingTheGripTwiceDropsTheRow() {
        show()
        grip(home).performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(500)
        grip(home).performClick()
        compose.waitForIdle()
        switch(discover).assertIsEnabled()
    }

    @Test
    fun remoteCanPickUpMoveAndDrop() {
        show()
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        grip(home).performSemanticsAction(SemanticsActions.RequestFocus)
        grip(home).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        grip(home).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        grip(home).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals("order=${state.sidebarTabOrder}", 1, indexOf(home))
        switch(discover).assertIsEnabled()
    }
}

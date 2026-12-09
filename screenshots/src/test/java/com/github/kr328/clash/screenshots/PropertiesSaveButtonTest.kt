package com.github.kr328.clash.screenshots

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.component.NoticeState
import com.github.kr328.clash.design.compose.screen.FetchProgress
import com.github.kr328.clash.design.compose.screen.PropertiesAction
import com.github.kr328.clash.design.compose.screen.PropertiesScreen
import com.github.kr328.clash.design.compose.screen.PropertiesState
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val NAVIGATION_BAR = 48

private const val KEYBOARD = 300

private const val CUTOUT = 40

private const val BAR_PADDING = 12f
private const val BAR_SIDE = 18f
private const val TEXT_BOTTOM = 28f

private const val MESSAGE = "Name must not be empty"

private const val TOLERANCE = 1f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h600dp")
class PropertiesSaveButtonTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val actions = mutableListOf<PropertiesAction>()

    private val notices = NoticeState()

    private fun show(
        keyboard: Boolean = false,
        cutout: Boolean = false,
        state: PropertiesState = PropertiesState(url = "https://example.com/sub"),
    ) {
        compose.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false) }
        compose.setContent {
            ClodClashTheme {
                PropertiesScreen(state = state, onAction = { actions += it }, notices = notices)
            }
        }
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, NAVIGATION_BAR))
                .apply {
                    if (cutout) {
                        setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(CUTOUT, 0, 0, 0))
                    }
                    if (keyboard) {
                        setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, KEYBOARD))
                        setVisible(WindowInsetsCompat.Type.ime(), true)
                    }
                }
                .build()

            ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets)
        }
        compose.waitForIdle()
    }

    private fun saveButton() = compose.onNode(
        hasClickAction() and hasAnyDescendant(hasText(compose.activity.getString(R.string.save))),
        useUnmergedTree = true,
    )

    private fun screenBottom() = compose.onRoot().getUnclippedBoundsInRoot().bottom.value

    @Test
    fun theButtonSitsAtTheBottomAboveTheNavigationBar() {
        show()

        assertEquals(screenBottom() - NAVIGATION_BAR - BAR_PADDING, saveButton().getUnclippedBoundsInRoot().bottom.value, TOLERANCE)
    }

    @Test
    fun theButtonStaysRightAboveTheKeyboard() {
        show(keyboard = true)

        assertEquals(screenBottom() - KEYBOARD - BAR_PADDING, saveButton().getUnclippedBoundsInRoot().bottom.value, TOLERANCE)
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun theButtonStaysClearOfTheCutout() {
        show(cutout = true)

        assertEquals(CUTOUT + BAR_SIDE, saveButton().getUnclippedBoundsInRoot().left.value, TOLERANCE)
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun inALowWindowTheKeyboardHidesTheButton() {
        show(keyboard = true)

        saveButton().assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun inALowWindowTheButtonIsBackWithoutTheKeyboard() {
        show()

        saveButton().assertExists()
    }

    @Test
    @Config(qualifiers = "w320dp-h460dp")
    fun inASmallPortraitWindowTheButtonStaysAboveTheKeyboard() {
        show(keyboard = true)

        assertEquals(screenBottom() - KEYBOARD - BAR_PADDING, saveButton().getUnclippedBoundsInRoot().bottom.value, TOLERANCE)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun onATabletInLandscapeTheButtonStaysAboveTheKeyboard() {
        show(keyboard = true)

        assertEquals(screenBottom() - KEYBOARD - BAR_PADDING, saveButton().getUnclippedBoundsInRoot().bottom.value, TOLERANCE)
    }

    @Test
    @Config(qualifiers = "w915dp-h412dp")
    fun inALowWindowANoticeSitsRightAboveTheKeyboard() {
        show(keyboard = true)
        compose.runOnIdle { notices.show(MESSAGE, longDuration = true) }
        compose.mainClock.advanceTimeBy(1_000)

        assertEquals(screenBottom() - KEYBOARD - TEXT_BOTTOM, compose.onNodeWithText(MESSAGE).getUnclippedBoundsInRoot().bottom.value, TOLERANCE)
    }

    @Test
    fun theButtonSaves() {
        show()

        saveButton().assertIsEnabled().performClick()

        assertEquals(listOf<PropertiesAction>(PropertiesAction.Commit), actions)
    }

    @Test
    fun theButtonIsOffWhileSaving() {
        show(state = PropertiesState(url = "https://example.com/sub", processing = FetchProgress("Saving")))

        saveButton().assertIsNotEnabled()
    }

    @Test
    fun aNoticeAppearsAboveTheButton() {
        show()
        compose.runOnIdle { notices.show(MESSAGE, longDuration = true) }
        compose.mainClock.advanceTimeBy(1_000)

        val button = saveButton().getUnclippedBoundsInRoot()
        val text = compose.onNodeWithText(MESSAGE).getUnclippedBoundsInRoot()

        assertEquals(button.top.value - BAR_PADDING - TEXT_BOTTOM, text.bottom.value, TOLERANCE)
    }

    @Test
    fun aNoticeAboveTheKeyboardDoesNotCoverTheButton() {
        show(keyboard = true)
        compose.runOnIdle { notices.show(MESSAGE, longDuration = true) }
        compose.mainClock.advanceTimeBy(1_000)

        val button = saveButton().getUnclippedBoundsInRoot()
        val text = compose.onNodeWithText(MESSAGE).getUnclippedBoundsInRoot()

        assertEquals(button.top.value - BAR_PADDING - TEXT_BOTTOM, text.bottom.value, TOLERANCE)
    }
}

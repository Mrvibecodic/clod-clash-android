package com.github.kr328.clash.screenshots

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.component.NoticeState
import com.github.kr328.clash.design.compose.screen.MainScreen
import com.github.kr328.clash.design.compose.screen.MainScreenState
import com.github.kr328.clash.design.compose.screen.MainTab
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MESSAGE = "You are on the latest version"

private const val LONG_MESSAGE = "Could not update the subscription: the server did not answer in time, please try again later"

private const val NAVIGATION_BAR = 48

private const val KEYBOARD = 300

private const val TEXT_SIDE = 32f
private const val TEXT_BOTTOM = 28f
private const val NOTICE_MAX_TEXT = 528f

private const val TOLERANCE = 1f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NoticeLayoutTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(keyboard: Boolean = false, text: String = MESSAGE, detail: String? = null) {
        val notices = NoticeState()

        compose.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false) }
        compose.setContent {
            ClodClashTheme {
                MainScreen(state = MainScreenState(selectedTab = MainTab.More), onAction = {}, notices = notices)
            }
        }
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, NAVIGATION_BAR))
                .apply {
                    if (keyboard) {
                        setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, KEYBOARD))
                        setVisible(WindowInsetsCompat.Type.ime(), true)
                    }
                }
                .build()

            ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets)
        }
        compose.runOnIdle { notices.show(text, longDuration = true, detail = detail) }
        compose.mainClock.advanceTimeBy(1_000)
    }

    private fun message(text: String = MESSAGE) = compose.onNodeWithText(text).getUnclippedBoundsInRoot()

    private fun screenRight() = compose.onRoot().getUnclippedBoundsInRoot().right.value

    private fun screenBottom() = compose.onRoot().getUnclippedBoundsInRoot().bottom.value

    private fun clickable(label: Int) =
        compose.onNode(hasClickAction() and hasAnyDescendant(hasText(compose.activity.getString(label))), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun onTabletTheNoticeIsCenteredUnderTheContentAndSitsAtTheBottom() {
        show()

        val text = message()
        val row = clickable(R.string.about)

        assertEquals((row.left.value + row.right.value) / 2, (text.left.value + text.right.value) / 2, TOLERANCE)
        assertTrue("text $text", text.right.value - text.left.value < NOTICE_MAX_TEXT - TOLERANCE)
        assertEquals(screenBottom() - NAVIGATION_BAR - TEXT_BOTTOM, text.bottom.value, TOLERANCE)
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun onPhoneTheNoticeIsCenteredAboveTheBottomBar() {
        show()

        val text = message()
        val bar = compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and
                hasAnyDescendant(hasText(compose.activity.getString(R.string.clod_tab_home))),
        ).getUnclippedBoundsInRoot()

        assertEquals(screenRight() / 2, (text.left.value + text.right.value) / 2, TOLERANCE)
        assertTrue("text $text", text.right.value - text.left.value < screenRight() - 2 * TEXT_SIDE - TOLERANCE)
        assertEquals(bar.top.value - TEXT_BOTTOM, text.bottom.value, TOLERANCE)
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun onPhoneTheNoticeStaysRightAboveTheKeyboard() {
        show(keyboard = true)

        assertEquals(screenBottom() - KEYBOARD - TEXT_BOTTOM, message().bottom.value, TOLERANCE)
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp")
    fun onPhoneALongNoticeWithDetailsTakesTheWholeWidth() {
        show(text = LONG_MESSAGE, detail = LONG_MESSAGE + ".")

        val text = message(LONG_MESSAGE)
        val button = compose.onNodeWithText(compose.activity.getString(R.string.detail)).getUnclippedBoundsInRoot()

        assertEquals(TEXT_SIDE, text.left.value, TOLERANCE)
        assertTrue("button ${button.left}, text ${text.right}", button.left.value >= text.right.value)
        assertEquals(screenRight() - TEXT_SIDE + 8f, button.right.value, TOLERANCE)
    }
}

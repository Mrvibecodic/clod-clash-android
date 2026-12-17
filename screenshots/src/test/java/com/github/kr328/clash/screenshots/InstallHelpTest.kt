package com.github.kr328.clash.screenshots

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.screen.AboutScreen
import com.github.kr328.clash.design.compose.screen.AboutState
import com.github.kr328.clash.design.compose.screen.MainAction
import com.github.kr328.clash.design.compose.screen.UpdateDialog
import com.github.kr328.clash.design.compose.screen.UpdateState
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class InstallHelpTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val actions = mutableListOf<MainAction>()

    private fun text(@StringRes id: Int) = compose.onNodeWithText(compose.activity.getString(id))

    private fun showUpdate(state: UpdateState) = compose.setContent {
        ClodClashTheme { UpdateDialog(state = state, onAction = { actions += it }) }
    }

    private fun opensAndCloses() {
        text(R.string.clod_install_help_open).performClick()
        text(R.string.clod_install_help_title).assertIsDisplayed()

        text(R.string.close).performScrollTo().performClick()
        compose.waitForIdle()

        text(R.string.clod_install_help_title).assertDoesNotExist()
        assertEquals(emptyList<MainAction>(), actions)
    }

    // Длинный список изменений прокручивается сам, строка остаётся на виду
    @Test
    @Config(qualifiers = "w360dp-h560dp")
    fun theHintStaysInSightUnderLongNotes() {
        showUpdate(UpdateState(version = "1.0", sizeBytes = 1, notes = List(60) { "- change $it" }.joinToString("\n")))

        text(R.string.clod_install_help_open).assertIsDisplayed()
        text(R.string.clod_update_install).assertIsDisplayed()
    }

    @Test
    fun theHintOpensFromTheUpdateWindowAndLeavesItOpen() {
        showUpdate(UpdateState(version = "1.0"))

        opensAndCloses()
        text(R.string.clod_update_install).assertIsDisplayed()
    }

    @Test
    fun theHintIsGoneWhileTheUpdateDownloads() {
        showUpdate(UpdateState(version = "1.0", downloading = true))

        text(R.string.clod_install_help_open).assertDoesNotExist()
    }

    @Test
    fun theHintOpensFromAbout() {
        compose.setContent {
            ClodClashTheme { AboutScreen(state = AboutState(versionName = "1.0"), onAction = { actions += it }) }
        }

        opensAndCloses()
    }
}

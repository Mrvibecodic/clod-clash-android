package com.github.kr328.clash.screenshots

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import com.github.kr328.clash.design.compose.screen.AccessControlScreen
import com.github.kr328.clash.design.compose.screen.AccessControlState
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import com.github.kr328.clash.design.model.AppInfo
import com.github.kr328.clash.design.util.AppIcons
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class AppListTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val read = CopyOnWriteArrayList<String>()
    private val icons = AppIcons { read += it; ColorDrawable() }
    private val apps = List(300) { AppInfo("com.example.app$it", "Example $it", installTime = 0, updateDate = 0) }
    private var state by mutableStateOf(AccessControlState(apps = apps, loaded = true))

    private fun show() {
        compose.setContent { ClodClashTheme { AccessControlScreen(state = state, onAction = {}, icons = icons) } }
        compose.waitForIdle()
    }

    @Test
    fun onlyVisibleIconsAreRead() {
        show()
        compose.waitUntil { read.isNotEmpty() }
        Thread.sleep(200)

        assertTrue("${read.size}", read.size < 40)
        assertEquals(read.toSet().size, read.size)
    }

    @Test
    fun resortedListStartsFromTheTop() {
        show()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(200)
        compose.onNodeWithText("Example 199").assertIsDisplayed()

        state = state.copy(apps = apps.reversed())
        compose.waitForIdle()

        compose.onNodeWithText("Example 299").assertIsDisplayed()
    }

    @Test
    fun selectionDoesNotMoveTheList() {
        show()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(200)

        state = state.copy(selected = setOf("com.example.app200"))
        compose.waitForIdle()

        compose.onNodeWithText("Example 199").assertIsDisplayed()
    }

    @Test
    fun updatedAppGetsItsNewIcon() = runBlocking {
        val old: Drawable = icons.load(apps[0])

        assertSame(old, icons.cached(apps[0]))
        assertNull(icons.cached(apps[0].copy(updateDate = 1)))
    }

    @Test
    fun removedAppGetsTheStandardIcon() = runBlocking {
        assertNotNull(AppIcons.of(compose.activity.packageManager).load(apps[0]))
    }
}

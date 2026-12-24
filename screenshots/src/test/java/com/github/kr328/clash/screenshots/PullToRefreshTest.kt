package com.github.kr328.clash.screenshots

import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.design.compose.screen.MainAction
import com.github.kr328.clash.design.compose.screen.MainScreen
import com.github.kr328.clash.design.compose.screen.MainScreenState
import com.github.kr328.clash.design.compose.screen.MainTab
import com.github.kr328.clash.design.compose.screen.ProxyGroupState
import com.github.kr328.clash.design.compose.screen.ServersState
import com.github.kr328.clash.design.compose.screen.SubscriptionItem
import com.github.kr328.clash.design.compose.screen.SubscriptionsState
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import com.github.kr328.clash.service.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.UUID

private const val GROUP = "Группа"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PullToRefreshTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val actions = mutableListOf<MainAction>()

    private lateinit var input: InputModeManager

    private var state by mutableStateOf(MainScreenState())

    private fun show(initial: MainScreenState) {
        state = initial

        compose.setContent {
            input = LocalInputModeManager.current

            ClodClashTheme {
                MainScreen(state = state, onAction = { actions += it })
            }
        }
    }

    private fun servers(count: Int = 40, change: ServersState.() -> ServersState = { this }) = MainScreenState(
        selectedTab = MainTab.Servers,
        loaded = true,
        servers = ServersState(
            groups = listOf(
                ProxyGroupState(
                    name = GROUP,
                    now = "Сервер 1",
                    selectable = true,
                    proxies = List(count) { Proxy("Сервер ${it + 1}", "Сервер ${it + 1}", "", "", 51 + it, false) },
                ),
            ),
        ).change(),
    )

    private fun list() = compose.onNode(SemanticsMatcher.keyIsDefined(VerticalScrollAxisRange))

    private fun pull() {
        list().performTouchInput { swipeDown() }
        compose.waitForIdle()
    }

    @Test
    fun pullOnServersChecksDelays() {
        show(servers())

        pull()

        assertEquals(listOf<MainAction>(MainAction.TestDelays), actions)
    }

    @Test
    fun pullOnShortListChecksDelays() {
        show(servers(count = 2))

        pull()

        assertEquals(listOf<MainAction>(MainAction.TestDelays), actions)
    }

    @Test
    fun scrollingBackToTheTopDoesNotCheck() {
        show(servers())

        list().performTouchInput { swipeUp() }
        compose.waitForIdle()
        list().performTouchInput { swipeDown(startY = centerY, endY = centerY + 60f) }
        compose.waitForIdle()

        assertEquals(emptyList<MainAction>(), actions)
    }

    @Test
    fun pullDuringCheckOrInDirectModeDoesNothing() {
        show(servers { copy(readOnly = true) })
        pull()

        compose.mainClock.autoAdvance = false
        state = servers { copy(testing = true) }
        compose.mainClock.advanceTimeBy(100)
        list().performTouchInput { swipeDown() }
        compose.mainClock.advanceTimeBy(1000)

        assertEquals(emptyList<MainAction>(), actions)
    }

    // Накопленное «потягивание» выдало бы себя на первом же коротком касании
    private fun touchBriefly() {
        list().performTouchInput { swipeDown(startY = centerY, endY = centerY + 60f) }
        compose.mainClock.advanceTimeBy(1000)

        assertEquals(emptyList<MainAction>(), actions)
    }

    @Test
    fun remoteFocusAtTheTopDoesNotPull() {
        shadowOf(compose.activity.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        show(servers())
        compose.runOnIdle { input.requestInputMode(InputMode.Keyboard) }

        compose.mainClock.autoAdvance = false
        compose.onAllNodes(hasText("Сервер 1", substring = true) and isSelectable()).onFirst().requestFocus()
        compose.mainClock.advanceTimeBy(2000)

        touchBriefly()
    }

    @Test
    fun mouseWheelAtTheTopDoesNotPull() {
        show(servers())
        list().performTouchInput { swipeUp() }
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        list().performMouseInput { moveTo(center) }
        repeat(20) {
            list().performMouseInput { scroll(-30f) }
            compose.mainClock.advanceTimeBy(50)
        }
        compose.mainClock.advanceTimeBy(2000)

        touchBriefly()
    }

    @Test
    fun swipeBetweenTabsStillWorks() {
        show(servers())

        list().performTouchInput { swipeLeft() }
        compose.waitForIdle()

        assertEquals(listOf<MainAction>(MainAction.SelectTab(MainTab.Subscriptions)), actions)
    }

    @Test
    fun pullOnSubscriptionsUpdatesThem() {
        show(
            MainScreenState(
                selectedTab = MainTab.Subscriptions,
                loaded = true,
                subscriptions = SubscriptionsState(profiles = listOf(SubscriptionItem(profile()))),
            ),
        )
        pull()

        assertEquals(listOf<MainAction>(MainAction.UpdateAllProfiles), actions)
    }

    private fun profile() = Profile(
        uuid = UUID.randomUUID(),
        name = "Подписка",
        type = Profile.Type.Url,
        source = "https://example.com/sub",
        active = true,
        interval = 0,
        upload = 0,
        download = 0,
        total = 0,
        expire = 0,
        imported = true,
        pending = false,
    )
}

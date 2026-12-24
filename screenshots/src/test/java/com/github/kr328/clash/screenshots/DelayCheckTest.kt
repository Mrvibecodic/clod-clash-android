package com.github.kr328.clash.screenshots

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.design.compose.screen.MainAction
import com.github.kr328.clash.design.compose.screen.MainScreen
import com.github.kr328.clash.design.compose.screen.MainScreenState
import com.github.kr328.clash.design.compose.screen.MainTab
import com.github.kr328.clash.design.compose.screen.ProxyGroupState
import com.github.kr328.clash.design.compose.screen.ServersState
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val GROUP = "Группа"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DelayCheckTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val actions = mutableListOf<MainAction>()

    private var state by mutableStateOf(MainScreenState())

    private fun show(initial: MainScreenState) {
        state = initial

        compose.setContent {
            ClodClashTheme {
                MainScreen(state = state, onAction = { actions += it })
            }
        }
    }

    private fun servers(change: ServersState.() -> ServersState = { this }) = MainScreenState(
        selectedTab = MainTab.Servers,
        loaded = true,
        servers = ServersState(
            groups = listOf(
                ProxyGroupState(
                    name = GROUP,
                    now = "Сервер 1",
                    selectable = true,
                    proxies = List(3) { Proxy("Сервер ${it + 1}", "Сервер ${it + 1}", "", "", 51 + it, false) },
                ),
            ),
        ).change(),
    )

    private fun delay(text: String) = compose.onNode(hasText(text) and hasClickAction() and !isSelectable())

    @Test
    fun tapOnDelayChecksThatServerAndDoesNotSelectIt() {
        show(servers())

        delay("52 ms").performClick()

        assertEquals(listOf<MainAction>(MainAction.TestDelay(GROUP, "Сервер 2")), actions)
    }

    @Test
    fun tapWhileBeingCheckedDoesNothing() {
        show(servers { copy(checking = setOf(GROUP to "Сервер 2")) })

        compose.mainClock.autoAdvance = false
        delay("52 ms").performClick()
        compose.mainClock.advanceTimeBy(500)

        assertEquals(emptyList<MainAction>(), actions)
    }

    @Test
    fun tapDuringGroupCheckDoesNotSelectServer() {
        show(servers { copy(testing = true) })

        compose.mainClock.autoAdvance = false
        delay("52 ms").performClick()
        compose.mainClock.advanceTimeBy(500)

        assertEquals(emptyList<MainAction>(), actions)
    }
}

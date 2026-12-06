package com.github.kr328.clash.screenshots

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.component.ConnectionStatus
import com.github.kr328.clash.design.compose.screen.MainScreen
import com.github.kr328.clash.design.compose.screen.MainScreenState
import com.github.kr328.clash.design.compose.screen.MainTab
import com.github.kr328.clash.design.compose.screen.ProxyGroupState
import com.github.kr328.clash.design.compose.screen.ServersState
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val servers = (1..30).map { Proxy("Server $it", "Server $it", "VLESS", "VLESS", 40 + it, false) }

private fun group(now: String, proxies: List<Proxy> = servers) =
    ProxyGroupState(name = "Proxy", now = now, selectable = true, proxies = proxies)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class ServerCardScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var selected by mutableStateOf(0)

    private var tab by mutableStateOf(MainTab.Servers)

    private fun show(
        groups: List<ProxyGroupState>,
        card: Boolean = true,
        connected: Boolean = false,
        main: String? = null,
    ) {
        compose.setContent {
            ClodClashTheme {
                MainScreen(
                    state = MainScreenState(
                        status = if (connected) ConnectionStatus.Connected else ConnectionStatus.Disconnected,
                        selectedTab = tab,
                        servers = ServersState(groups = groups, selected = selected, main = main, currentCard = card),
                    ),
                    onAction = {},
                )
            }
        }
        compose.waitForIdle()
    }

    private fun upper(id: Int) = compose.activity.getString(id).uppercase(Locale.getDefault())

    private val label: String
        get() = upper(R.string.clod_home_selected_server)

    private fun top(text: String): Float =
        compose.onNodeWithText(text, substring = true, useUnmergedTree = true).getUnclippedBoundsInRoot().top.value

    // Первая строка списка — у верхнего края списка, не спрятана прокруткой
    private fun assertFirstRowOnTop() = assertRowOnTop("Server 1")

    private fun assertRowOnTop(name: String) {
        val row = compose.onNode(hasText("\u2068$name\u2069"), useUnmergedTree = true).getUnclippedBoundsInRoot().top.value
        val top = list().getUnclippedBoundsInRoot().top.value

        assertTrue("first row at $row, list at $top", row >= top && row - top < 40f)
    }

    private fun list() = compose.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(VerticalScrollAxisRange))

    private fun count(text: String): Int =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun selectedServerBelowTheScreenIsShownAboveTheList() {
        show(listOf(group("Server 25")))

        assertEquals(1, count(label))
        compose.onNodeWithText("Server 25", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun tapOnTheCardScrollsToTheServerAndHidesTheCard() {
        show(listOf(group("Server 25")))

        compose.onNodeWithText(label, useUnmergedTree = true).performClick()
        compose.waitForIdle()

        assertEquals(0, count(label))
        compose.onNodeWithText("Server 25", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun cardComesBackWhenTheServerScrollsAway() {
        show(listOf(group("Server 2")))

        assertEquals(0, count(label))

        list().performScrollToIndex(29)
        compose.waitForIdle()

        assertEquals(1, count(label))
    }

    @Test
    fun noCardWhenTheServerIsInSight() {
        show(listOf(group("Server 2")))

        assertEquals(0, count(label))
    }

    @Test
    fun noCardWhenTheSettingIsOff() {
        show(listOf(group("Server 25")), card = false)

        assertEquals(0, count(label))
    }

    @Test
    fun noCardWhenTheGroupHasNoSelection() {
        // Балансировка: у группы нет одного выбранного сервера
        show(listOf(group("")))

        assertEquals(0, count(label))
    }

    @Test
    fun rowsStayInPlaceWhileTheCardSlidesIn() {
        show(listOf(group("Server 2")))

        compose.mainClock.autoAdvance = false
        list().performScrollToIndex(5)
        compose.mainClock.advanceTimeByFrame()
        val before = top("Server 6")

        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()

        assertEquals(1, count(label))
        assertEquals(before, top("Server 6"), 1f)
    }

    @Test
    fun connectedToOnlyForTheMainGroup() {
        val youtube = ProxyGroupState(name = "YouTube", now = "Server 26", selectable = true, proxies = servers)

        show(listOf(group("Server 25"), youtube), connected = true, main = "Proxy")
        assertEquals(1, count(upper(R.string.clod_home_connected_to)))

        selected = 1
        compose.waitForIdle()

        assertEquals(0, count(upper(R.string.clod_home_connected_to)))
        assertEquals(1, count(label))
    }

    @Test
    fun cardStaysWhenSwitchingBetweenGroupsWithHiddenSelection() {
        val other = ProxyGroupState(name = "Other", now = "Server 27", selectable = true, proxies = servers)

        show(listOf(group("Server 25"), other))
        compose.mainClock.autoAdvance = false
        selected = 1

        // Ни в одном кадре смены группы карточка не пропадает до раскладки нового списка
        repeat(10) {
            compose.mainClock.advanceTimeByFrame()
            assertEquals(1, count(label))
        }
        compose.onNodeWithText("Server 27", substring = true, useUnmergedTree = true).assertIsDisplayed()

        // Новый список открывается с начала, карточка его не прокрутила
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        assertFirstRowOnTop()
    }

    @Test
    fun firstDecisionPushesTheRowsInsteadOfScrollingThem() {
        show(listOf(group("Server 25")))

        assertEquals(1, count(label))
        assertFirstRowOnTop()
    }

    @Test
    fun returningToTheTabKeepsTheListWhereItWas() {
        show(listOf(group("Server 25")))
        tab = MainTab.Home
        compose.waitForIdle()
        tab = MainTab.Servers
        compose.waitForIdle()

        assertEquals(1, count(label))
        assertFirstRowOnTop()
    }

    @Test
    fun tapBringsAServerFromAboveToTheTopOfTheList() {
        show(listOf(group("Server 3")))
        list().performScrollToIndex(20)
        compose.waitForIdle()

        compose.onNodeWithText(label, useUnmergedTree = true).performClick()
        compose.waitForIdle()

        assertEquals(0, count(label))
        assertRowOnTop("Server 3")
    }

    @Test
    fun noCardWhenTheSelectedServerHasNoRow() {
        // Выбрана заглушка, которой в списке нет: прокручивать не к чему
        show(listOf(group("Hidden placeholder")))

        assertEquals(0, count(label))
    }

    @Test
    fun noCardWhileAnotherRowOfTheSameNameIsInSight() {
        val twins = servers.take(3) + servers.drop(3).take(26) + Proxy("Server 2", "Server 2", "VLESS", "VLESS", 99, false)

        show(listOf(group("Server 2", twins)))
        // Первая строка ушла за верх, вторая с тем же именем — на экране
        list().performScrollToIndex(29)
        compose.waitForIdle()

        assertEquals(0, count(label))
    }
}

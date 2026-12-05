package com.github.kr328.clash.screenshots

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.screen.MainAction
import com.github.kr328.clash.design.compose.screen.MainScreen
import com.github.kr328.clash.design.compose.screen.MainScreenState
import com.github.kr328.clash.design.compose.screen.MainTab
import com.github.kr328.clash.design.compose.screen.ProxyGroupState
import com.github.kr328.clash.design.compose.screen.ServersState
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun named(vararg names: String) = names.map { name ->
    ProxyGroupState(
        name = name,
        now = "Node",
        selectable = true,
        proxies = listOf(Proxy("Node", "Node", "Shadowsocks", "Shadowsocks", 50, false)),
    )
}

private val few = named("Все", "🇩🇪 Германия", "Игры")

private val crowded = named(
    "🇩🇪 Германия", "🇳🇱 Нидерланды", "🇫🇮 Финляндия", "🎮", "Только для стриминга",
    "🇺🇸 США", "▶️ YouTube", "Резервные серверы", "🇬🇧 Великобритания", "🇯🇵 Япония",
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class GroupStripTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val chosen = mutableListOf<Int>()

    private val tabs = mutableListOf<MainTab>()

    private var selected by mutableStateOf(0)

    private fun show(
        groups: List<ProxyGroupState>,
        compact: Boolean,
        selected: Int = 0,
        rtl: Boolean = false,
        icons: Map<String, String> = emptyMap(),
    ) {
        this.selected = selected

        compose.setContent {
            ClodClashTheme {
                CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    MainScreen(
                        state = MainScreenState(
                            selectedTab = MainTab.Servers,
                            servers = ServersState(groups = groups, selected = this.selected, compactGroups = compact, icons = icons),
                        ),
                        onAction = { action ->
                            when (action) {
                                is MainAction.SelectGroup -> chosen += action.index
                                is MainAction.SelectTab -> tabs += action.tab
                                else -> Unit
                            }
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun shown(text: String): Boolean =
        compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun strip() = compose.onNode(hasScrollAction() and !hasScrollToIndexAction())

    @Test
    fun withoutSettingManyGroupsStayInDropDown() {
        show(crowded, compact = false)

        assertEquals(false, shown("🇳🇱 Нидерланды"))
        assertEquals(false, compact("🇳🇱 Нидерланды"))
        val index = compose.activity.getString(R.string.clod_group_index, 1, crowded.size)
        assertTrue(compose.onAllNodes(hasText(index, ignoreCase = true)).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun fittingGroupsKeepFullNames() {
        show(few, compact = true)

        assertEquals(true, shown("🇩🇪 Германия"))
    }

    private fun compact(name: String): Boolean =
        compose.onAllNodes(hasContentDescription(name) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun crowdedGroupsAreAllInOneStrip() {
        show(crowded, compact = true)

        crowded.forEach { assertEquals(it.name, true, compact(it.name)) }
        assertEquals(false, shown("🇳🇱 Нидерланды"))
        compose.onNode(hasContentDescription("🇩🇪 Германия")).assertIsSelected()
    }

    @Test
    fun tapOnShrunkGroupSelectsIt() {
        show(crowded, compact = true)

        compose.onNode(hasContentDescription("🇫🇮 Финляндия") and hasClickAction()).performClick()
        compose.waitForIdle()

        assertEquals(listOf(2), chosen)
    }

    @Test
    fun selectedGroupAtTheEndIsScrolledIntoView() {
        show(crowded, compact = true, selected = crowded.lastIndex)

        val range = strip().fetchSemanticsNode().config[HorizontalScrollAxisRange]
        assertEquals(range.maxValue(), range.value(), 0f)
        compose.onNode(hasContentDescription("🇯🇵 Япония") and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun swipeOnCompactStripDoesNotChangeTab() {
        show(crowded, compact = true)

        repeat(3) {
            strip().performTouchInput {
                swipeLeft(startX = right - 1f, endX = left + 1f)
            }
            compose.waitForIdle()
        }

        assertEquals(emptyList<MainTab>(), tabs)
        assertTrue(strip().fetchSemanticsNode().config[HorizontalScrollAxisRange].value() > 0f)
    }

    @Test
    fun selectedGroupAtTheEndIsScrolledIntoViewRightToLeft() {
        show(crowded, compact = true, selected = crowded.lastIndex, rtl = true)

        val range = strip().fetchSemanticsNode().config[HorizontalScrollAxisRange]
        assertEquals(range.maxValue(), range.value(), 0f)
        compose.onNode(hasContentDescription("🇯🇵 Япония") and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun firstGroupStaysInViewRightToLeft() {
        show(crowded, compact = true, rtl = true)

        assertEquals(0f, strip().fetchSemanticsNode().config[HorizontalScrollAxisRange].value(), 0f)
    }

    @Test
    fun groupChosenLaterIsScrolledIntoView() {
        show(crowded, compact = true)

        selected = crowded.lastIndex
        compose.waitForIdle()

        val range = strip().fetchSemanticsNode().config[HorizontalScrollAxisRange]
        assertEquals(range.maxValue(), range.value(), 0f)
    }

    @Test
    fun visibleSelectedGroupDoesNotMoveTheStrip() {
        show(crowded, compact = true, selected = 1)

        assertEquals(0f, strip().fetchSemanticsNode().config[HorizontalScrollAxisRange].value(), 0f)
    }

    private fun chipWidth(name: String): Dp =
        compose.onNode(hasContentDescription(name) and hasClickAction()).getUnclippedBoundsInRoot().width

    @Test
    fun sameEmojiWithBrokenIconsKeepsNames() {
        // Значки не грузятся — в кружках одинаковые флаги, и названия должны остаться
        val groups = crowded + named("🇩🇪 Берлин")
        val broken = mapOf(
            "🇩🇪 Германия" to "http://127.0.0.1:9/de.png",
            "🇩🇪 Берлин" to "http://127.0.0.1:9/berlin.png",
        )

        show(groups, compact = true, selected = 3, icons = broken)

        assertTrue(chipWidth("🇩🇪 Германия") > 48.dp)
        assertTrue(chipWidth("🇩🇪 Берлин") > 48.dp)
        assertTrue(chipWidth("🇳🇱 Нидерланды") < 44.dp)
    }
}

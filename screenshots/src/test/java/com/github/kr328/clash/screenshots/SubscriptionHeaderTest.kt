package com.github.kr328.clash.screenshots

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.screen.MainScreen
import com.github.kr328.clash.design.compose.screen.MainScreenState
import com.github.kr328.clash.design.compose.screen.MainTab
import com.github.kr328.clash.design.compose.screen.SubscriptionItem
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import com.github.kr328.clash.service.model.PanelInfo
import com.github.kr328.clash.service.model.Profile
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val GIB = 1024L * 1024 * 1024

private fun item(used: Long, expire: Long) = SubscriptionItem(
    profile = Profile(
        uuid = UUID.fromString("00000000-0000-0000-0000-000000000001"),
        name = "Example",
        type = Profile.Type.Url,
        source = "https://sub.example.com/1",
        active = true,
        interval = 0,
        upload = 0,
        download = used,
        total = 100 * GIB,
        expire = expire,
        imported = true,
        pending = false,
        fetchedAt = System.currentTimeMillis(),
    ),
    panel = PanelInfo(title = "Example"),
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class SubscriptionHeaderTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(item: SubscriptionItem) {
        compose.setContent {
            ClodClashTheme {
                MainScreen(state = MainScreenState(selectedTab = MainTab.Home, active = item), onAction = {})
            }
        }
        compose.waitForIdle()
    }

    private fun texts(): List<String> = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .flatMap { node -> node.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
        .map { it.text }

    private fun string(id: Int) = compose.activity.getString(id)

    @Test
    fun lowTrafficIsSaidInTheHeaderToo() {
        show(item(used = 93 * GIB, expire = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(20)))

        assertTrue(texts().toString(), texts().any { it.startsWith(string(R.string.clod_sub_low_traffic) + " · ") })
    }

    @Test
    fun expiredHeaderShowsNoTrafficLeft() {
        show(item(used = 30 * GIB, expire = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2)))

        val expired = string(R.string.clod_sub_expired)

        // «Истекла» в шапке — одно слово, без остатка трафика; ещё одно — метка предупреждающей карточки
        assertEquals(texts().toString(), 2, texts().count { it == expired })
        assertTrue(texts().toString(), texts().none { it.startsWith("$expired · ") })
    }
}

package com.github.kr328.clash.screenshots

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.design.compose.component.ConnectionStatus
import com.github.kr328.clash.design.compose.component.PowerButton
import com.github.kr328.clash.design.compose.theme.ClodClashTheme
import com.github.kr328.clash.design.model.ToggleIntent
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val STAGE = "stage"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w412dp-h915dp")
class PowerGlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val focus = FocusRequester()
    private var visible by mutableStateOf(true)
    private lateinit var input: InputModeManager

    private fun show(status: ConnectionStatus = ConnectionStatus.Connected) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            input = LocalInputModeManager.current

            ClodClashTheme(darkTheme = false) {
                Box(Modifier.testTag(STAGE).size(240.dp).background(Color.White), Alignment.Center) {
                    PowerButton(
                        status = status,
                        intent = ToggleIntent.Stop,
                        onClick = {},
                        modifier = Modifier.focusRequester(focus),
                        visible = visible,
                    )
                }
            }
        }
        advance(100)
    }

    private fun advance(millis: Long) {
        compose.mainClock.advanceTimeBy(millis)
    }

    // Яркость фона под свечением: рядом с кнопкой и дальше границы самой кнопки
    private fun beside(dp: Int = 72): Int {
        val file = File.createTempFile("glow", ".png")

        compose.onNodeWithTag(STAGE).captureRoboImage(file)

        val image = BitmapFactory.decodeFile(file.path)

        file.delete()

        val scale = image.width / 240f

        return image.getPixel((image.width / 2f + dp * scale).toInt(), image.height / 2)
    }

    @Test
    fun breathes() {
        show()

        val low = beside()

        advance(1400)

        assertNotEquals(low, beside())
    }

    @Test
    fun reachesBeyondTheButton() {
        show()
        advance(1300)

        assertNotEquals(android.graphics.Color.WHITE, beside(dp = 85))
        assertEquals(android.graphics.Color.WHITE, beside(dp = 100))
    }

    @Test
    fun disconnectedDoesNotGlow() {
        show(ConnectionStatus.Disconnected)

        assertEquals(android.graphics.Color.WHITE, beside())
    }

    @Test
    fun standsStillInPowerSaving() {
        show()

        val power = compose.activity.getSystemService(PowerManager::class.java)

        shadowOf(power).setIsPowerSaveMode(true)
        compose.activity.sendBroadcast(Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        advance(200)

        val steady = beside()

        assertNotEquals(android.graphics.Color.WHITE, steady)

        advance(700)
        assertEquals(steady, beside())

        advance(700)
        assertEquals(steady, beside())
    }

    @Test
    fun standsStillWithoutAnimations() {
        Settings.Global.putFloat(compose.activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        show()

        val steady = beside()

        advance(1000)

        assertEquals(steady, beside())
    }

    @Test
    fun hiddenPageKeepsTheLastFrame() {
        show()
        advance(700)

        visible = false
        advance(50)

        val last = beside()

        advance(700)

        assertEquals(last, beside())
    }

    @Test
    fun remoteControlReachesTheButton() {
        show()

        // Пальцем кнопку не сфокусировать — только пультом или клавиатурой
        compose.runOnUiThread {
            input.requestInputMode(InputMode.Keyboard)
            focus.requestFocus()
        }
        advance(50)

        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).assertIsFocused()
    }
}

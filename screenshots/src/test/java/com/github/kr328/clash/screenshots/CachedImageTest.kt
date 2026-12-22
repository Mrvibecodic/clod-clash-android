package com.github.kr328.clash.screenshots

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import com.github.kr328.clash.design.compose.component.rememberImage
import com.github.kr328.clash.design.util.GroupIcons
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CachedImageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val shown = mutableListOf<Int?>()
    private var path by mutableStateOf<String?>(null)
    private var version by mutableIntStateOf(0)

    private fun logo(name: String, side: Int): File = folder.root.resolve(name).also { file ->
        file.outputStream().use {
            Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun show() {
        compose.setContent {
            val image: ImageBitmap? = rememberImage(path, version, cached = GroupIcons::cachedLocal) {
                GroupIcons.loadLocal(File(it))
            }

            if (shown.isEmpty() || shown.last() != image?.width) shown += image?.width
        }
    }

    // Картинку читает фоновый поток: waitForIdle его не ждёт, но доносит до экрана смену пути
    private fun waitFor(width: Int?) {
        compose.waitForIdle()
        compose.waitUntil(5_000) { shown.isNotEmpty() && shown.last() == width }
    }

    @Test
    fun loadedImageIsThereFromTheFirstFrame() {
        path = logo("known", 8).path
        GroupIcons.loadLocal(File(path!!))

        show()
        compose.waitForIdle()

        assertEquals(8, shown.first())
    }

    @Test
    fun unknownImageComesLater() {
        path = logo("new", 9).path

        show()
        waitFor(9)

        assertEquals(listOf(null, 9), shown)
    }

    @Test
    fun replacedLogoIsShownWithoutAGap() {
        val file = logo("replaced", 10)

        path = file.path
        GroupIcons.loadLocal(file)
        show()

        logo("replaced", 11)
        version++
        waitFor(11)

        assertEquals(listOf<Int?>(10, 11), shown)
    }

    @Test
    fun anotherImageDoesNotShowThePreviousOne() {
        val first = logo("first", 12)
        val second = logo("second", 13)

        GroupIcons.loadLocal(first)
        assertNotNull(GroupIcons.loadLocal(second))
        path = first.path
        show()

        path = second.path
        waitFor(13)
        assertEquals(listOf<Int?>(12, 13), shown)

        path = null
        waitFor(null)
    }
}

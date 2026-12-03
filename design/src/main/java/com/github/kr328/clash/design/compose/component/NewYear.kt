package com.github.kr328.clash.design.compose.component

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.sin

// Где на Главной центр кнопки питания и конец содержимого (по вертикали, в
// координатах прокручиваемого содержимого): пишет раскладка, читает только рисование
@Stable
class NewYearAnchors {
    var buttonCenter by mutableFloatStateOf(Float.NaN)
    var contentEnd by mutableFloatStateOf(Float.NaN)
}

// NaN — анимация стоит: всё светится ровно
@Composable
private fun rememberTwinkle(visible: Boolean): State<Float> {
    val context = LocalContext.current
    val phase = remember { mutableFloatStateOf(Float.NaN) }
    var powerSave by remember { mutableStateOf(false) }
    var reduceMotion by remember { mutableStateOf(false) }

    fun read() {
        powerSave = ContextCompat.getSystemService(context, PowerManager::class.java)?.isPowerSaveMode == true
        reduceMotion = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    LifecycleResumeEffect(context) {
        read()

        onPauseOrDispose { }
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                read()
            }
        }

        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        onDispose { context.unregisterReceiver(receiver) }
    }

    val active = visible && !powerSave && !reduceMotion

    // Кадры Compose стоят, пока экран не на переднем плане, — цикл стоит вместе с ними
    LaunchedEffect(active) {
        if (!active) {
            phase.floatValue = Float.NaN

            return@LaunchedEffect
        }

        var start = -1L

        while (true) {
            withFrameMillis { now ->
                if (start < 0) start = now

                phase.floatValue = ((now - start) % TWINKLE_WRAP_MS) / 1000f
            }

            delay(TWINKLE_FRAME_MS)
        }
    }

    return phase
}

private const val TWINKLE_FRAME_MS = 25L
private const val TWINKLE_WRAP_MS = 3_600_000L

private fun bulbAlpha(phase: Float, k: Int): Float =
    if (phase.isNaN()) 1f else 0.6f + 0.4f * sin(phase * 2.24f + k * 1.6f)

private fun sparkAlpha(phase: Float, k: Int): Float =
    if (phase.isNaN()) 1f else 0.45f + 0.55f * (0.5f + 0.5f * sin(phase * 1.96f + k * 2.1f))

// Рисунок 162×78 dp; круг кнопки в нём начинается с (2, 12)
fun Modifier.newYearHat(hat: Painter): Modifier = drawWithContent {
    drawContent()

    translate(-2.dp.toPx(), -12.dp.toPx()) {
        with(hat) { draw(Size(162.dp.toPx(), 78.dp.toPx())) }
    }
}

enum class SnowCap(val data: String) {
    Banner(
        "M0 14 C 6 6 18 4 28 9 C 40 2 60 3 72 9 C 86 3 104 4 116 10 C 130 4 150 2 164 9 C 178 4 196 4 208 10 " +
            "C 222 3 244 3 258 9 C 272 4 292 5 304 10 C 318 4 340 4 352 9 C 360 6 366 9 368 14 " +
            "C 340 12 300 13 260 12 C 200 13 120 12 60 13 C 30 12 10 13 0 14 Z",
    ),
    Card(
        "M0 14 C 10 7 26 5 40 10 C 56 4 80 4 96 10 C 116 5 142 5 158 11 C 176 6 206 5 224 10 " +
            "C 246 4 272 4 290 10 C 310 5 336 6 352 10 C 360 8 366 10 368 14 " +
            "C 300 12 200 13 100 12 C 50 13 20 12 0 14 Z",
    ),
}

@Composable
fun Modifier.newYearSnowCap(cap: SnowCap): Modifier {
    val palette = newYearPalette()

    return drawWithCache {
        val shape = path(cap.data)
        val inset = 6.dp.toPx()
        val sx = (size.width - inset * 2) / 368f
        val sy = 16.dp.toPx() / 16f
        val top = -9.dp.toPx()
        val drop = 1.dp.toPx()
        val outline = Stroke(width = 0.6.dp.toPx() / sy)

        onDrawWithContent {
            drawContent()

            if (size.height <= 0f || sx <= 0f) return@onDrawWithContent

            translate(inset, top) {
                scale(sx, sy, pivot = Offset.Zero) {
                    translate(0f, drop / sy) { drawPath(shape, palette.capShadow) }
                    drawPath(shape, palette.snowCap)

                    if (palette.twilight) drawPath(shape, palette.capShadow, alpha = 0.6f, style = outline)
                }
            }
        }
    }
}

// Слои позади содержимого вкладки. Статика (пейзаж) растром из кэша, мерцание —
// в своём слое, чтобы не перерисовывать саму Главную
@Composable
fun NewYearBackdrop(
    visible: Boolean,
    maxColumnWidth: Dp,
    scroll: () -> Int,
    anchors: NewYearAnchors,
) {
    val palette = newYearPalette()
    val twinkle = rememberTwinkle(visible)
    val cache = remember { SceneCache() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Ширина в dp после округления до пикселей может недотянуть до предела на доли
        val fadeEdges = maxWidth >= maxColumnWidth - 0.5.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .edgeFade(fadeEdges)
                .drawBehind {
                    drawSky(palette)

                    val clip = sceneClip(anchors, scroll()) ?: return@drawBehind

                    drawScene(palette, cache, clip)
                },
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .edgeFade(fadeEdges)
                .drawWithCache {
                    val garland = Garland(size.width, density)

                    onDrawBehind {
                        val phase = twinkle.value
                        val offset = scroll().toFloat()

                        translate(0f, -offset) { garland.draw(this, palette, phase) }

                        val center = anchors.buttonCenter

                        if (!center.isNaN()) {
                            translate(size.width / 2f, center - offset) { drawButtonStars(palette, phase) }
                        }

                        val clip = sceneClip(anchors, scroll())

                        if (clip != null && clip <= SKY_TOP) {
                            val top = size.height - SCENE_HEIGHT.dp.toPx()

                            clipRect(top = top + clip.dp.toPx()) {
                                translate(0f, top) { drawSceneStars(palette, phase, size.width / SCENE_WIDTH.dp.toPx()) }
                            }
                        }
                    }
                },
        )
    }
}

private const val SCENE_HEIGHT = 330f

// Колонка уже окна (планшет): края украшений гаснут, а не обрываются
private fun Modifier.edgeFade(fade: Boolean): Modifier =
    if (!fade) {
        graphicsLayer()
    } else {
        graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
            drawContent()

            val edge = (48.dp.toPx() / size.width).coerceIn(0f, 0.5f)

            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    edge to Color.Black,
                    1f - edge to Color.Black,
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }

// Свободно меньше — пейзажа нет. Небо (луна, сани) — выше SCENE_SPLIT и пропадает
// целиком, когда не помещается; земля (холмы, ёлки, домик) опускается вниз
private const val SCENE_MIN_FREE = 120f
private const val SCENE_SPLIT = 140f
private const val SKY_TOP = 40f
private const val GROUND_TOP = 145f

// Верх видимой части пейзажа в его координатах (dp) или null, если места нет
private fun DrawScope.sceneClip(anchors: NewYearAnchors, scroll: Int): Float? {
    val end = anchors.contentEnd

    if (end.isNaN()) return null

    val free = (size.height - (end - scroll)) / density

    if (free < SCENE_MIN_FREE) return null

    return (SCENE_HEIGHT - free).coerceAtLeast(0f)
}

private fun DrawScope.drawSky(palette: NewYearPalette) {
    val center = Offset(size.width * 0.8f, size.height * 0.62f)
    val rx = size.width * 0.8f
    val ry = size.height * 0.4f

    scale(1f, ry / rx, pivot = center) {
        drawCircle(
            brush = Brush.radialGradient(0f to palette.sky, 0.7f to Color.Transparent, center = center, radius = rx),
            radius = rx,
            center = center,
        )
    }
}

private class SceneCache {
    var key: Any? = null
    var bitmap: ImageBitmap? = null
}

private fun DrawScope.drawScene(palette: NewYearPalette, cache: SceneCache, clip: Float) {
    val height = SCENE_HEIGHT.dp.toPx()
    val top = size.height - height
    val key = listOf(size.width, height, palette)

    if (cache.key != key) {
        val bitmap = ImageBitmap(size.width.toInt().coerceAtLeast(1), height.toInt().coerceAtLeast(1))

        CanvasDrawScope().draw(this, layoutDirection, Canvas(bitmap), Size(size.width, height)) {
            scale(density, pivot = Offset.Zero) {
                drawLandscape(palette, size.width / density)
            }
        }

        cache.key = key
        cache.bitmap = bitmap
    }

    val bitmap = cache.bitmap ?: return
    val clipTop = top + clip.dp.toPx()
    val split = SCENE_SPLIT.dp.toPx().toInt()
    val sink = (clip - GROUND_TOP).coerceAtLeast(0f).dp.toPx()

    clipRect(top = clipTop) {
        if (palette.twilight) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color(0x00D6CCFA),
                    0.45f to Color(0x8CD6CCFA),
                    1f to Color(0xBFC4B6F6),
                    startY = clipTop,
                    endY = size.height,
                ),
                topLeft = Offset(0f, clipTop),
            )
        }

        if (clip <= SKY_TOP) {
            drawImage(
                bitmap,
                srcSize = IntSize(bitmap.width, split),
                dstOffset = IntOffset(0, top.toInt()),
                dstSize = IntSize(bitmap.width, split),
            )
        }

        drawImage(
            bitmap,
            srcOffset = IntOffset(0, split),
            srcSize = IntSize(bitmap.width, bitmap.height - split),
            dstOffset = IntOffset(0, (top + split + sink).toInt()),
            dstSize = IntSize(bitmap.width, bitmap.height - split),
        )
    }
}

private class Star(val x: Float, val y: Float, val r: Float, val alpha: Float)
private class Spark(val x: Float, val y: Float, val s: Float, val twinkle: Int)

// Вокруг кнопки — от её центра, только по бокам
private val ButtonStars = listOf(
    Star(-178f, -65f, 1.3f, 0.7f), Star(-142f, -31f, 1f, 0.5f), Star(-96f, -75f, 1.2f, 0.6f),
    Star(-164f, 27f, 1.4f, 0.8f), Star(-110f, 57f, 1f, 0.45f), Star(-78f, -3f, 0.9f, 0.5f),
    Star(-186f, 83f, 1f, 0.5f), Star(94f, -75f, 1f, 0.5f), Star(146f, -49f, 1.4f, 0.8f),
    Star(182f, -9f, 1f, 0.5f), Star(112f, 31f, 1.2f, 0.6f), Star(170f, 65f, 1f, 0.45f),
    Star(132f, -3f, 0.9f, 0.5f), Star(190f, -69f, 1.1f, 0.6f),
)
private val ButtonSparks = listOf(
    Spark(-130f, -53f, 0.9f, 0), Spark(-88f, 41f, 0.7f, -1), Spark(-170f, -11f, 0.6f, 1),
    Spark(160f, 17f, 0.9f, 2), Spark(112f, -39f, 0.6f, -1), Spark(190f, 49f, 0.7f, 3),
)

// Над пейзажем — в его координатах
private val SceneStars = listOf(
    Star(60f, -17f, 1f, 0.5f), Star(150f, 15f, 1.2f, 0.6f), Star(250f, 0f, 1f, 0.5f),
    Star(30f, 55f, 1.3f, 0.7f), Star(390f, -5f, 1f, 0.45f), Star(110f, 95f, 1f, 0.5f),
    Star(220f, 75f, 1.1f, 0.55f),
)
private val SceneSparks = listOf(Spark(180f, 43f, 0.7f, 4), Spark(60f, 25f, 0.6f, -1))

private fun DrawScope.drawStars(stars: List<Star>, sparks: List<Spark>, palette: NewYearPalette, phase: Float, k: Float) {
    val unit = density

    stars.forEach {
        drawCircle(palette.star, radius = it.r * unit, center = Offset(it.x * k * unit, it.y * unit), alpha = it.alpha)
    }
    sparks.forEach {
        val alpha = if (it.twinkle < 0) 1f else sparkAlpha(phase, it.twinkle)

        translate(it.x * k * unit, it.y * unit) {
            scale(it.s * unit, pivot = Offset.Zero) { drawPath(SparkPath, palette.spark, alpha = alpha) }
        }
    }
}

private fun DrawScope.drawButtonStars(palette: NewYearPalette, phase: Float) =
    drawStars(ButtonStars, ButtonSparks, palette, phase, 1f)

private fun DrawScope.drawSceneStars(palette: NewYearPalette, phase: Float, k: Float) =
    drawStars(SceneStars, SceneSparks, palette, phase, k)

private class Garland(width: Float, density: Float) {
    private val step = 33f * density
    private val count = (floor((width - 50f * density) / step).toInt() + 1).coerceAtLeast(1)
    private val start = (width - (count - 1) * step) / 2f
    private val nodeY = 1f * density
    private val sagY = 7f * density

    private val wire = Path().apply {
        var x = start - step

        while (x > 0f) x -= step * 2

        moveTo(x, nodeY)

        while (x < width + step) {
            quadraticTo(x + step, sagY, x + step * 2, nodeY)

            x += step * 2
        }
    }

    private val bulbs = List(count) { k ->
        val x = start + step * k
        val wireY = if (k % 2 == 0) (nodeY + 2 * sagY + nodeY) / 4f else nodeY

        Offset(x, wireY + 4f * density)
    }

    private val bulbSize = Size(5f * density, 7f * density)
    private val halo = 4.5f * density
    private val stroke = Stroke(width = 1.2f * density)

    fun draw(scope: DrawScope, palette: NewYearPalette, phase: Float) = with(scope) {
        drawPath(wire, palette.wire, alpha = 0.55f, style = stroke)

        bulbs.forEachIndexed { k, center ->
            val color = palette.bulbs[k % palette.bulbs.size]
            val alpha = bulbAlpha(phase, k)

            drawCircle(color, radius = halo, center = center, alpha = 0.3f * alpha)
            drawOval(
                color,
                topLeft = Offset(center.x - bulbSize.width / 2f, center.y - bulbSize.height / 2f),
                size = bulbSize,
                alpha = alpha,
            )
        }
    }
}

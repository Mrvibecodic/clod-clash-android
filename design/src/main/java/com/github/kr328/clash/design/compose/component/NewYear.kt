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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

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

// Слои позади содержимого вкладки. Звёздное небо и пейзаж стоят на месте, гирлянда
// едет с содержимым. Статика (звёзды, пейзаж) рисуется один раз, мерцание — в своём
// слое, чтобы не перерисовывать саму Главную
@Composable
fun NewYearBackdrop(
    visible: Boolean,
    maxColumnWidth: Dp,
    scroll: () -> Int,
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
                .drawWithCache {
                    val sky = StarField(size, sceneHeight(size, density), density)

                    onDrawBehind {
                        sky.drawStars(this, palette)
                        drawScene(palette, cache)
                    }
                },
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .edgeFade(fadeEdges)
                .drawWithCache {
                    val garland = Garland(size.width, density)
                    val sky = StarField(size, sceneHeight(size, density), density)

                    onDrawBehind {
                        val phase = twinkle.value

                        sky.drawSparks(this, palette, phase)

                        translate(0f, -scroll().toFloat()) { garland.draw(this, palette, phase) }
                    }
                },
        )
    }
}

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

private class SceneCache {
    var key: Any? = null
    var bitmap: ImageBitmap? = null
}

// Пейзаж прижат к низу и не выше доли экрана; бледный, чтобы не мешать тексту над ним
private const val SCENE_SHARE = 0.28f
private const val SCENE_ALPHA = 0.55f

private fun sceneHeight(size: Size, density: Float): Float =
    floor(minOf(SCENE_HEIGHT * density, size.height * SCENE_SHARE))

private fun DrawScope.drawScene(palette: NewYearPalette, cache: SceneCache) {
    val height = sceneHeight(size, density)

    if (height < 1f || size.width < 1f) return

    val top = size.height - height
    val key = listOf(size.width, height, palette)

    if (cache.key != key) {
        val bitmap = ImageBitmap(size.width.toInt(), height.toInt())

        CanvasDrawScope().draw(this, layoutDirection, Canvas(bitmap), Size(size.width, height)) {
            scale(density, pivot = Offset.Zero) {
                drawLandscape(palette, size.width / density, height / density)
            }
        }

        cache.key = key
        cache.bitmap = bitmap
    }

    val bitmap = cache.bitmap ?: return

    if (palette.twilight) {
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color(0x00D6CCFA),
                0.45f to Color(0x8CD6CCFA),
                1f to Color(0xBFC4B6F6),
                startY = top,
                endY = size.height,
            ),
            topLeft = Offset(0f, top),
            alpha = SCENE_ALPHA,
        )
    }

    drawImage(bitmap, topLeft = Offset(0f, top), alpha = SCENE_ALPHA)
}

private class Star(val x: Float, val y: Float, val r: Float, val alpha: Float)
private class Spark(val x: Float, val y: Float, val s: Float, val twinkle: Int)

// Звёздное небо от шапки до холмов пейзажа: по звезде в клетке сетки со случайным
// сдвигом — ровно по всему небу, без комков и пустот. Зерно постоянное: при том же
// размере звёзды всегда на тех же местах
private class StarField(size: Size, sceneHeight: Float, density: Float) {
    val stars = ArrayList<Star>()
    val sparks = ArrayList<Spark>()

    init {
        val cell = STAR_CELL * density
        // Шапку украшает гирлянда, а искра среди её текста читалась бы как лишняя буква
        val top = STAR_TOP * density
        // Звёзды опускаются до гребня дальних холмов, не на сами холмы
        val bottom = size.height - sceneHeight * (1f - SKY_IN_SCENE)
        val columns = (size.width / cell).toInt().coerceAtLeast(1)
        val rows = ((bottom - top) / cell).toInt().coerceAtLeast(0)
        val w = size.width / columns
        val h = if (rows > 0) (bottom - top) / rows else 0f
        val random = Random(STAR_SEED)

        for (row in 0 until rows) {
            for (column in 0 until columns) {
                // Отступ от краёв клетки, чтобы соседи не слипались
                val x = (column + 0.15f + 0.7f * random.nextFloat()) * w
                val y = top + (row + 0.15f + 0.7f * random.nextFloat()) * h

                if (random.nextFloat() < SPARK_SHARE) {
                    val twinkle = random.nextInt(-1, 5)

                    sparks += Spark(x, y, (0.55f + 0.35f * random.nextFloat()) * density, twinkle)
                } else {
                    stars += Star(x, y, (0.9f + 0.5f * random.nextFloat()) * density, 0.45f + 0.35f * random.nextFloat())
                }
            }
        }
    }

    fun drawStars(scope: DrawScope, palette: NewYearPalette) {
        stars.forEach { scope.drawCircle(palette.star, radius = it.r, center = Offset(it.x, it.y), alpha = it.alpha) }
    }

    fun drawSparks(scope: DrawScope, palette: NewYearPalette, phase: Float) = with(scope) {
        sparks.forEach {
            val alpha = if (it.twinkle < 0) 1f else sparkAlpha(phase, it.twinkle)

            translate(it.x, it.y) {
                scale(it.s, pivot = Offset.Zero) { drawPath(SparkPath, palette.spark, alpha = alpha) }
            }
        }
    }
}

// Клетка сетки звёзд и начало неба под шапкой (dp), доля мерцающих искр среди звёзд и
// доля высоты пейзажа над гребнем дальних холмов, куда ещё заходят звёзды
private const val STAR_CELL = 64f
private const val STAR_TOP = 96f
private const val SPARK_SHARE = 0.2f
private const val SKY_IN_SCENE = 0.2f
private const val STAR_SEED = 2027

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

package com.github.kr328.clash.design.util

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Цвета провайдера в ARGB: [main] — обводка, полоса, кнопка; [second] — вторая точка градиента. */
data class Accent(val main: Int, val second: Int)

private const val HUE_BUCKETS = 24
private const val BUCKET_DEGREES = 360f / HUE_BUCKETS

// Сколько оттенков по обе стороны складывается с центральным: логотип в градиент
// не должен рассыпаться на соседние корзины
private const val WINDOW = 1

// Второй цвет — свой оттенок логотипа, если он не ближе 45° к главному и весит
// хоть сколько-то; иначе главный, повёрнутый на 40°
private const val SECOND_MIN_DISTANCE = 3
private const val SECOND_MIN_SHARE = 0.15f
private const val SECOND_SHIFT_DEGREES = 40f

private const val MIN_ALPHA = 128
private const val MIN_CHROMA = 40
private const val MIN_LIGHTNESS = 0.12f
private const val MAX_LIGHTNESS = 0.92f

// Цветных пикселей меньше этой доли непрозрачных — логотип серый, своего цвета у него нет
private const val MIN_COLORED_SHARE = 0.02f

/**
 * Цвет бренда по пикселям логотипа или эмодзи: самый весомый насыщенный оттенок.
 * Прозрачные, серые, почти белые и почти чёрные пиксели — фон и обводка, они не
 * считаются. `null` — цвета нет (серый или пустой логотип).
 */
fun accentOf(pixels: IntArray): Accent? {
    val weight = FloatArray(HUE_BUCKETS)
    val red = FloatArray(HUE_BUCKETS)
    val green = FloatArray(HUE_BUCKETS)
    val blue = FloatArray(HUE_BUCKETS)

    var opaque = 0
    var colored = 0

    for (pixel in pixels) {
        if (pixel ushr 24 < MIN_ALPHA) continue

        opaque++

        val r = pixel shr 16 and 0xFF
        val g = pixel shr 8 and 0xFF
        val b = pixel and 0xFF
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val chroma = hi - lo
        val lightness = (hi + lo) / 510f

        if (chroma < MIN_CHROMA || lightness < MIN_LIGHTNESS || lightness > MAX_LIGHTNESS) continue

        colored++

        val saturation = chroma / (255f * (1 - abs(2 * lightness - 1)))
        val bucket = (hueOf(r, g, b, hi, chroma) / BUCKET_DEGREES).toInt() % HUE_BUCKETS
        // Насыщенный пиксель весит больше блёклого: бренд — это яркое пятно, а не тень
        val w = saturation * saturation

        weight[bucket] += w
        red[bucket] += r * w
        green[bucket] += g * w
        blue[bucket] += b * w
    }

    if (colored == 0 || colored < opaque * MIN_COLORED_SHARE) return null

    fun windowWeight(center: Int): Float =
        (-WINDOW..WINDOW).sumOf { weight[(center + it).mod(HUE_BUCKETS)].toDouble() }.toFloat()

    fun windowColor(center: Int): Int {
        var w = 0f
        var r = 0f
        var g = 0f
        var b = 0f

        for (offset in -WINDOW..WINDOW) {
            val i = (center + offset).mod(HUE_BUCKETS)
            w += weight[i]
            r += red[i]
            g += green[i]
            b += blue[i]
        }

        return rgb((r / w).roundToInt(), (g / w).roundToInt(), (b / w).roundToInt())
    }

    val first = (0 until HUE_BUCKETS).maxBy { windowWeight(it) }
    val firstWeight = windowWeight(first)
    val main = windowColor(first)

    val second = (0 until HUE_BUCKETS)
        .filter { hueDistance(it, first) >= SECOND_MIN_DISTANCE }
        .filter { weight[it] > 0f && windowWeight(it) >= firstWeight * SECOND_MIN_SHARE }
        .maxByOrNull { windowWeight(it) }
        ?.let { windowColor(it) }
        ?: rotateHue(main, SECOND_SHIFT_DEGREES)

    return Accent(main, second)
}

/** Цвета монограммы: оттенок из названия — у подписки свой и между запусками тот же. */
fun monogramAccent(title: String): Accent {
    val hue = title.hashCode().mod(360).toFloat()

    return Accent(hsl(hue, 0.70f, 0.58f), hsl((hue + 45f) % 360f, 0.68f, 0.50f))
}

/** Первая буква или цифра названия заглавной — монограмма; `null`, если их нет. */
fun monogramOf(title: String): String? {
    var i = 0

    while (i < title.length) {
        val cp = title.codePointAt(i)

        if (Character.isLetterOrDigit(cp)) {
            return String(Character.toChars(cp)).uppercase()
        }

        i += Character.charCount(cp)
    }

    return null
}

/**
 * Цвет провайдера, различимый на [background]: полоса, обводка и кнопка, а не
 * текст, поэтому хватает 3:1. Оттенок сохраняется — меняется только светлота.
 */
fun ensureContrast(color: Int, background: Int, minimum: Double = 3.0): Int {
    if (contrast(color, background) >= minimum) return color

    val hsl = toHsl(color)
    val darker = luminance(background) > 0.5
    var lightness = hsl[2]

    repeat(25) {
        lightness = (lightness + if (darker) -0.04f else 0.04f).coerceIn(0f, 1f)

        val candidate = hsl(hsl[0], hsl[1], lightness)

        if (contrast(candidate, background) >= minimum) return candidate
    }

    return hsl(hsl[0], hsl[1], lightness)
}

/** Чёрный или белый — что читается на [color] лучше. */
fun contentOn(color: Int): Int =
    if (contrast(BLACK, color) >= contrast(WHITE, color)) NEAR_BLACK else WHITE

/** Есть ли у картинки непрозрачные углы: такой логотип — сам плашка и заполняет аватар целиком. */
fun hasOpaqueCorners(pixels: IntArray, width: Int, height: Int): Boolean {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return false

    val corners = intArrayOf(0, width - 1, (height - 1) * width, height * width - 1)

    return corners.all { pixels[it] ushr 24 >= 200 }
}

/**
 * Размытие квадратной картинки [size]×[size]: два прохода усреднения окном
 * 2·[radius]+1 по строкам и столбцам. Цвета усредняются с учётом прозрачности,
 * чтобы край не темнел.
 */
fun blurred(pixels: IntArray, size: Int, radius: Int): IntArray {
    var current = pixels.copyOf()

    repeat(2) {
        current = boxPass(current, size, radius, horizontal = true)
        current = boxPass(current, size, radius, horizontal = false)
    }

    return current
}

private fun boxPass(source: IntArray, size: Int, radius: Int, horizontal: Boolean): IntArray {
    val out = IntArray(source.size)

    for (line in 0 until size) {
        for (pos in 0 until size) {
            var a = 0L
            var r = 0L
            var g = 0L
            var b = 0L
            var n = 0

            for (k in pos - radius..pos + radius) {
                n++

                if (k !in 0 until size) continue

                val p = if (horizontal) source[line * size + k] else source[k * size + line]
                val alpha = (p ushr 24).toLong()

                a += alpha
                r += (p shr 16 and 0xFF) * alpha
                g += (p shr 8 and 0xFF) * alpha
                b += (p and 0xFF) * alpha
            }

            val target = if (horizontal) line * size + pos else pos * size + line

            out[target] = if (a == 0L) {
                0
            } else {
                ((a / n).toInt() shl 24) or ((r / a).toInt() shl 16) or ((g / a).toInt() shl 8) or (b / a).toInt()
            }
        }
    }

    return out
}

/** Относительная яркость по WCAG. */
fun luminance(color: Int): Double {
    fun channel(c: Int): Double {
        val v = c / 255.0

        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    return 0.2126 * channel(color shr 16 and 0xFF) +
        0.7152 * channel(color shr 8 and 0xFF) +
        0.0722 * channel(color and 0xFF)
}

fun contrast(a: Int, b: Int): Double {
    val la = luminance(a)
    val lb = luminance(b)

    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

private const val BLACK = 0xFF000000.toInt()
private const val NEAR_BLACK = 0xFF111114.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()

private fun hueDistance(a: Int, b: Int): Int {
    val d = abs(a - b) % HUE_BUCKETS

    return min(d, HUE_BUCKETS - d)
}

private fun hueOf(r: Int, g: Int, b: Int, hi: Int, chroma: Int): Float {
    val h = when (hi) {
        r -> ((g - b).toFloat() / chroma).mod(6f)
        g -> (b - r).toFloat() / chroma + 2f
        else -> (r - g).toFloat() / chroma + 4f
    }

    return (h * 60f).mod(360f)
}

private fun rgb(r: Int, g: Int, b: Int): Int =
    (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

private fun rotateHue(color: Int, degrees: Float): Int {
    val hsl = toHsl(color)

    return hsl((hsl[0] + degrees).mod(360f), hsl[1], hsl[2])
}

private fun toHsl(color: Int): FloatArray {
    val r = color shr 16 and 0xFF
    val g = color shr 8 and 0xFF
    val b = color and 0xFF
    val hi = max(r, max(g, b))
    val lo = min(r, min(g, b))
    val chroma = hi - lo
    val lightness = (hi + lo) / 510f
    val saturation = if (chroma == 0) 0f else chroma / (255f * (1 - abs(2 * lightness - 1)))
    val hue = if (chroma == 0) 0f else hueOf(r, g, b, hi, chroma)

    return floatArrayOf(hue, saturation.coerceIn(0f, 1f), lightness)
}

internal fun hsl(hue: Float, saturation: Float, lightness: Float): Int {
    val c = (1 - abs(2 * lightness - 1)) * saturation
    val x = c * (1 - abs((hue / 60f).mod(2f) - 1))
    val m = lightness - c / 2

    val (r, g, b) = when ((hue / 60f).toInt().mod(6)) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }

    return rgb(((r + m) * 255).roundToInt(), ((g + m) * 255).roundToInt(), ((b + m) * 255).roundToInt())
}

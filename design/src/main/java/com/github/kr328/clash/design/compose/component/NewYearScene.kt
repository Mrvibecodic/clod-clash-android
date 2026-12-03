package com.github.kr328.clash.design.compose.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import com.github.kr328.clash.design.compose.theme.ClodTheme

internal class NewYearPalette(
    val hills: List<Color>,
    val tree: Color,
    val treeSnow: Color,
    val snowCap: Color,
    val capShadow: Color,
    val moon: Color,
    val sky: Color,
    val wire: Color,
    val house: Color,
    val star: Color,
    val spark: Color,
    val sleigh: Color,
    val trail: Color,
    val bulbs: List<Color>,
    val twilight: Boolean,
)

private val DarkPalette = NewYearPalette(
    hills = listOf(Color(0xFF15152A), Color(0xFF1B1B34), Color(0xFF22223F)),
    tree = Color(0xFF0F0F22),
    treeSnow = Color(0xFFC9CCE6),
    snowCap = Color(0xFFEEF1FF),
    capShadow = Color(0x40281E5A),
    moon = Color(0xFFF3EBD2),
    sky = Color(0x1A5A43E7),
    wire = Color(0xFFACA9B5),
    house = Color(0xFF0F0F22),
    star = Color(0xFFFFFFFF),
    spark = Color(0xFFFFE9B8),
    sleigh = Color(0xFF2E2D5C),
    trail = Color(0xFFFFD98A),
    bulbs = listOf(Color(0xFFFFC86B), Color(0xFFFF6B6B), Color(0xFF6BE3A4), Color(0xFF7FC8FF)),
    twilight = false,
)

private val LightPalette = NewYearPalette(
    hills = listOf(Color(0xFFE4DDF7), Color(0xFFD3C9F1), Color(0xFFC2B5EA)),
    tree = Color(0xFF6F62C2),
    treeSnow = Color(0xFFFFFFFF),
    snowCap = Color(0xFFFFFFFF),
    capShadow = Color(0x594F46E5),
    moon = Color(0xFFF4C96A),
    sky = Color(0x297C60F0),
    wire = Color(0xFF8D8A99),
    house = Color(0xFF6F62C2),
    star = Color(0xFF7C6CF5),
    spark = Color(0xFFE0A93A),
    sleigh = Color(0xFF6F62C2),
    trail = Color(0xFFE0A93A),
    bulbs = listOf(Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFF10B981), Color(0xFF3B82F6)),
    twilight = true,
)

@Composable
internal fun newYearPalette(): NewYearPalette = if (ClodTheme.extraColors.dark) DarkPalette else LightPalette

internal fun path(data: String): Path = PathParser().parsePathString(data).toPath()

internal const val SCENE_WIDTH = 412f

private val HillPaths = listOf(
    "M0 190 C 70 150 140 160 210 182 C 280 204 350 160 412 172 L412 330 L0 330 Z",
    "M0 238 C 90 206 170 216 240 236 C 310 256 370 222 412 228 L412 330 L0 330 Z",
    "M0 286 C 100 262 200 270 280 284 C 340 294 380 280 412 282 L412 330 L0 330 Z",
)

private const val TREE = "M0 -40 L13 -18 H7 L17 0 H-17 L-7 -18 H-13 Z"
private const val TREE_SNOW = "M0 -40 L6 -30 Q0 -27 -6 -30 Z M-7 -18 H7 L9.5 -13.5 Q0 -10 -9.5 -13.5 Z"

private const val SLEIGH =
    "M3 13 C 3 7 6 5 10 5 L 12 9 L 30 9 C 33 9 34.5 7 35 4.5 C 37.5 5 38.5 7.5 37.5 10.5 L 35.5 16.5 " +
        "C 35 18 33.8 19 32 19 L 8 19 C 5 19 3 16.5 3 13 Z " +
        "M13.5 9 C 13 4.5 15.5 1.6 19 1.6 C 22.2 1.6 24 4 23.6 9 Z " +
        "M25.6 2.6 C 26 0.2 28.4 -1 30.6 0.2 L 32.6 2.2 L 29.6 2.4 Z " +
        "M27 6 L 29.6 6 L 30 9 L 26.4 9 Z"
private const val SLEIGH_LINES =
    "M0 22.5 C 0 25 1.6 26 4 26 L 37 26 C 40 26 42 24 42.6 21.5 M10 19 L 9 26 M 31 19 L 32 26"
private const val REINS = "M37 10 C 46 9 56 8 66 7 C 76 6 86 5 96 4 C 106 3 114 2 122 1.5"

private const val DEER =
    "M25.5 12.5 C 28 10 29.5 7.5 31 5.6 L 34.5 7.4 C 32.5 9.5 30.5 12.5 28.5 15.5 Z " +
        "M30.2 4.8 C 32.4 3.6 35.5 3.7 37.8 5 C 38.6 5.5 38.4 6.6 37.4 6.7 L 33.6 7.4 Z " +
        "M8.6 13.4 C 7 12.6 6 11.4 5.6 10.4 C 7.2 10.9 8.4 11.6 9.6 12.6 Z"
private const val DEER_LEGS = "M24.5 18 L 30 21.5 L 33 21 M22.5 18.6 L 26 23.6 M12 18 L 6 20.8 L 3 20 M14 18.6 L 9.5 24"
private const val DEER_ANTLERS =
    "M31.4 4.6 L 29.6 0.6 M 30.4 2.4 L 28 2.2 M 30 1.4 L 31.2 -0.6 M32.6 4.4 L 33.6 0.4 M 33.2 2 L 35.4 1.2"

private const val SPARK =
    "M0 -5 C 0.6 -1.2 1.2 -0.6 5 0 C 1.2 0.6 0.6 1.2 0 5 C -0.6 1.2 -1.2 0.6 -5 0 C -1.2 -0.6 -0.6 -1.2 0 -5 Z"

internal val SparkPath by lazy { path(SPARK) }

// Пейзаж в своих координатах 412×330 (dp): холмы тянутся по ширине, остальное —
// в натуральном размере на тех же долях ширины
internal fun DrawScope.drawLandscape(palette: NewYearPalette, width: Float) {
    val k = width / SCENE_WIDTH

    fun x(value: Float) = value * k

    val moon = Offset(x(318f), 72f)

    drawCircle(
        brush = Brush.radialGradient(
            0f to Color(0x38F3EBD2),
            1f to Color(0x00F3EBD2),
            center = moon,
            radius = 62f,
        ),
        radius = 62f,
        center = moon,
    )
    drawCircle(palette.moon, radius = 26f, center = moon, alpha = 0.95f)

    listOf(
        Triple(150f, 128f, 1.1f) to 0.35f, Triple(166f, 121f, 1.4f) to 0.45f, Triple(181f, 116f, 1f) to 0.5f,
        Triple(194f, 108f, 1.6f) to 0.6f, Triple(206f, 104f, 1.1f) to 0.7f, Triple(216f, 97f, 1.5f) to 0.8f,
    ).forEach { (dot, alpha) ->
        drawCircle(palette.trail, radius = dot.third, center = Offset(x(dot.first), dot.second), alpha = alpha)
    }
    listOf(Triple(174f, 110f, 0.55f), Triple(200f, 116f, 0.45f)).forEach { (sx, sy, s) ->
        translate(x(sx), sy) { scale(s, pivot = Offset.Zero) { drawPath(SparkPath, palette.trail) } }
    }

    translate(x(226f), 74f) {
        rotate(-14f, pivot = Offset.Zero) {
            drawPath(path(SLEIGH), palette.sleigh)
            drawPath(path(SLEIGH_LINES), palette.sleigh, style = Stroke(width = 1.5f, cap = StrokeCap.Round))
            drawPath(path(REINS), palette.sleigh, style = Stroke(width = 0.8f))
            drawCircle(palette.sleigh, radius = 2.4f, center = Offset(27.5f, 3.6f))

            listOf(Offset(56f, -10f), Offset(84f, -13f), Offset(112f, -16f)).forEach { at ->
                translate(at.x, at.y) { scale(0.78f, pivot = Offset.Zero) { drawDeer(palette.sleigh) } }
            }
        }
    }

    scale(k, 1f, pivot = Offset.Zero) {
        HillPaths.forEachIndexed { i, data -> drawPath(path(data), palette.hills[i]) }
    }

    listOf(
        Triple(48f, 214f, 1.05f), Triple(76f, 222f, 0.75f), Triple(360f, 196f, 1.15f),
        Triple(386f, 206f, 0.8f), Triple(300f, 262f, 0.6f),
    ).forEach { (tx, ty, s) ->
        translate(x(tx), ty) {
            scale(s, pivot = Offset.Zero) {
                drawPath(path(TREE), palette.tree)
                drawPath(path(TREE_SNOW), palette.treeSnow, alpha = 0.85f)
            }
        }
    }

    translate(x(176f), 228f) {
        drawPath(path("M0 0 V-22 L18 -36 L36 -22 V0 Z"), palette.house)
        drawPath(path("M-3 -21 L18 -38 L39 -21 L36 -18 L18 -32 L0 -18 Z"), palette.treeSnow, alpha = 0.9f)
        drawRoundRect(Color(0xFFFFC86B), topLeft = Offset(12f, -16f), size = Size(12f, 10f), cornerRadius = CornerRadius(1.5f))
        drawRoundRect(palette.house, topLeft = Offset(12f, -16f), size = Size(12f, 10f), cornerRadius = CornerRadius(1.5f), style = Stroke(1.2f))
        drawPath(path("M18 -16 V-6 M12 -11 H24"), palette.house, style = Stroke(1.2f))
    }

    val window = Offset(x(176f) + 18f, 217f)

    drawCircle(
        brush = Brush.radialGradient(0f to Color(0x59FFC86B), 1f to Color(0x00FFC86B), center = window, radius = 30f),
        radius = 30f,
        center = window,
    )
}

private fun DrawScope.drawDeer(color: Color) {
    drawOval(color, topLeft = Offset(8f, 10.4f), size = Size(20f, 9.2f))
    drawPath(path(DEER), color)
    drawPath(path(DEER_LEGS), color, style = Stroke(width = 1.5f, cap = StrokeCap.Round))
    drawPath(path(DEER_ANTLERS), color, style = Stroke(width = 1.1f, cap = StrokeCap.Round))
}

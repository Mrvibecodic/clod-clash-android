package com.github.kr328.clash.design.compose.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
    val wire: Color,
    val house: Color,
    val roof: Color,
    val window: Color,
    val star: Color,
    val spark: Color,
    val bulbs: List<Color>,
    val twilight: Boolean,
)

private val DarkPalette = NewYearPalette(
    hills = listOf(Color(0xFF25244F), Color(0xFF2F2D66), Color(0xFFCDD1EE)),
    tree = Color(0xFF17163A),
    treeSnow = Color(0xFFDCE0F5),
    snowCap = Color(0xFFEEF1FF),
    capShadow = Color(0x40281E5A),
    wire = Color(0xFFACA9B5),
    house = Color(0xFF1D1B48),
    roof = Color(0xFFE4E7F7),
    window = Color(0xFFFFC86B),
    star = Color(0xFFFFFFFF),
    spark = Color(0xFFFFE9B8),
    bulbs = listOf(Color(0xFFFFC86B), Color(0xFFFF6B6B), Color(0xFF6BE3A4), Color(0xFF7FC8FF)),
    twilight = false,
)

private val LightPalette = NewYearPalette(
    hills = listOf(Color(0xFFE2DAF7), Color(0xFFCFC4F0), Color(0xFFB9AAE8)),
    tree = Color(0xFF6F62C2),
    treeSnow = Color(0xFFFFFFFF),
    snowCap = Color(0xFFFFFFFF),
    capShadow = Color(0x594F46E5),
    wire = Color(0xFF8D8A99),
    house = Color(0xFF7A6CCB),
    roof = Color(0xFFFFFFFF),
    window = Color(0xFFF5A524),
    star = Color(0xFF7C6CF5),
    spark = Color(0xFFE0A93A),
    bulbs = listOf(Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFF10B981), Color(0xFF3B82F6)),
    twilight = true,
)

@Composable
internal fun newYearPalette(): NewYearPalette = if (ClodTheme.extraColors.dark) DarkPalette else LightPalette

internal fun path(data: String): Path = PathParser().parsePathString(data).toPath()

private const val SCENE_WIDTH = 412f
internal const val SCENE_HEIGHT = 160f

// Земля, холмы, ёлки и дома (dp, по нижнему краю): холмы тянутся по ширине и высоте,
// ёлки и дома стоят на долях ширины и уменьшаются вместе с высотой
private val HillPaths = listOf(
    "M0 64 C 70 34 140 42 210 58 C 280 74 350 40 412 50 L412 160 L0 160 Z",
    "M0 100 C 90 78 170 86 240 98 C 310 110 370 88 412 92 L412 160 L0 160 Z",
    "M0 132 C 100 116 200 122 280 130 C 340 136 380 126 412 128 L412 160 L0 160 Z",
)

private const val TREE = "M0 -40 L13 -18 H7 L17 0 H-17 L-7 -18 H-13 Z"
private const val TREE_SNOW = "M0 -40 L6 -30 Q0 -27 -6 -30 Z M-7 -18 H7 L9.5 -13.5 Q0 -10 -9.5 -13.5 Z"
private const val HOUSE = "M0 0 V-22 L18 -36 L36 -22 V0 Z"
private const val ROOF = "M-3 -21 L18 -38 L39 -21 L36 -18 L18 -32 L0 -18 Z"
private const val WINDOW_FRAME = "M18 -16 V-6 M12 -11 H24"

private const val SPARK =
    "M0 -5 C 0.6 -1.2 1.2 -0.6 5 0 C 1.2 0.6 0.6 1.2 0 5 C -0.6 1.2 -1.2 0.6 -5 0 C -1.2 -0.6 -0.6 -1.2 0 -5 Z"

internal val SparkPath by lazy { path(SPARK) }

// Доля ширины, низ (dp из 160), масштаб, слой: 0 — за средним холмом, 1 — перед ним, 2 — перед землёй
private class Prop(val x: Float, val y: Float, val scale: Float, val layer: Int)

private val Trees = listOf(
    Prop(0.05f, 66f, 1.15f, 0), Prop(0.11f, 72f, 0.8f, 0), Prop(0.88f, 58f, 1.25f, 0), Prop(0.94f, 64f, 0.85f, 0),
    Prop(0.42f, 98f, 0.72f, 1), Prop(0.66f, 104f, 0.9f, 1),
    Prop(0.30f, 140f, 0.68f, 2), Prop(0.97f, 142f, 0.75f, 2), Prop(0.02f, 144f, 0.85f, 2),
)
private val Houses = listOf(Prop(0.20f, 118f, 1f, 1), Prop(0.55f, 124f, 0.8f, 1), Prop(0.80f, 112f, 0.95f, 1))

internal fun DrawScope.drawLandscape(palette: NewYearPalette, width: Float, height: Float) {
    val s = height / SCENE_HEIGHT

    for (layer in 0..2) {
        scale(width / SCENE_WIDTH, s, pivot = Offset.Zero) { drawPath(path(HillPaths[layer]), palette.hills[layer]) }

        Trees.filter { it.layer == layer }.forEach { drawTree(palette, it.x * width, it.y * s, it.scale * s) }
        Houses.filter { it.layer == layer }.forEach { drawHouse(palette, it.x * width, it.y * s, it.scale * s) }
    }
}

private fun DrawScope.drawTree(palette: NewYearPalette, x: Float, y: Float, s: Float) {
    translate(x, y) {
        scale(s, pivot = Offset.Zero) {
            drawPath(path(TREE), palette.tree)
            drawPath(path(TREE_SNOW), palette.treeSnow, alpha = 0.85f)
        }
    }
}

private fun DrawScope.drawHouse(palette: NewYearPalette, x: Float, y: Float, s: Float) {
    val window = Offset(x, y - 11f * s)

    drawCircle(
        brush = Brush.radialGradient(0f to Color(0x66FFC86B), 1f to Color(0x00FFC86B), center = window, radius = 26f * s),
        radius = 26f * s,
        center = window,
    )

    translate(x - 18f * s, y) {
        scale(s, pivot = Offset.Zero) {
            drawRect(palette.house, topLeft = Offset(25f, -40f), size = Size(5f, 12f))
            drawPath(path(HOUSE), palette.house)
            drawPath(path(ROOF), palette.roof, alpha = 0.92f)
            drawRoundRect(palette.window, topLeft = Offset(12f, -16f), size = Size(12f, 10f), cornerRadius = CornerRadius(1.5f))
            drawPath(path(WINDOW_FRAME), palette.house, style = Stroke(1.2f))
        }
    }
}

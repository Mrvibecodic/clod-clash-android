package com.github.kr328.clash.design.compose.screen

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Rect as AndroidRect
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.theme.ClodTheme
import com.github.kr328.clash.design.util.Accent
import com.github.kr328.clash.design.util.GroupIcons
import com.github.kr328.clash.design.util.accentOf
import com.github.kr328.clash.design.util.blurred
import com.github.kr328.clash.design.util.contentOn
import com.github.kr328.clash.design.util.ensureContrast
import com.github.kr328.clash.design.util.groupLabel
import com.github.kr328.clash.design.util.hasOpaqueCorners
import com.github.kr328.clash.design.util.monogramAccent
import com.github.kr328.clash.design.util.monogramOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Collections

/** Чем подписка показывает себя: логотип провайдера, эмодзи из названия или буква. */
@Immutable
sealed interface SubscriptionAvatar {
    data class Logo(val bitmap: ImageBitmap, val filled: Boolean) : SubscriptionAvatar

    data class Emoji(val text: String) : SubscriptionAvatar

    data class Monogram(val letter: String) : SubscriptionAvatar

    // Логотип ещё читается с диска: пустая плашка, чтобы буква не мелькнула перед ним
    data object Pending : SubscriptionAvatar
}

@Immutable
data class SubscriptionLook(
    /** Заголовок карточки: без эмодзи, если оно стало аватаром. */
    val title: String,
    val avatar: SubscriptionAvatar,
    val accent: Accent,
    /** Размытая копия логотипа или эмодзи для ореола; `null` — только градиент. */
    val glow: ImageBitmap?,
)

private class Painted(
    val avatar: SubscriptionAvatar,
    val accent: Accent?,
    val glow: ImageBitmap?,
)

// Логотип и эмодзи разбираются один раз: карточки в списке пересоздаются при
// прокрутке, и без кеша аватар моргал бы плашкой при каждом появлении
private object SubscriptionLooks {
    private const val LIMIT = 32
    private const val SAMPLE = 32
    private const val GLOW_CANVAS = 24
    private const val GLOW_MARK = 14
    private const val GLOW_RADIUS = 2
    private const val EMOJI_CANVAS = 64

    // Запоминается и «нечего показать» (логотип SVG или битый, эмодзи нет): иначе
    // файл читался бы заново при каждом появлении карточки
    private val cache = Collections.synchronizedMap(
        object : LinkedHashMap<String, Done>(0, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Done>): Boolean = size > LIMIT
        },
    )

    fun cached(key: String): Done? = cache[key]

    fun paint(key: String, logoPath: String?, emoji: String?): Done {
        cache[key]?.let { return it }

        val painted = logoPath?.let { path -> GroupIcons.loadLocal(File(path))?.let { fromLogo(it) } }
            ?: emoji?.let { fromEmoji(it) }

        return Done(painted).also { cache[key] = it }
    }

    private fun fromLogo(image: ImageBitmap): Painted {
        val source = image.asAndroidBitmap()
        val sample = Bitmap.createScaledBitmap(source, SAMPLE, SAMPLE, true)
        val pixels = IntArray(SAMPLE * SAMPLE).also { sample.getPixels(it, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE) }

        if (sample !== source) sample.recycle()

        return Painted(
            avatar = SubscriptionAvatar.Logo(image, filled = hasOpaqueCorners(pixels, SAMPLE, SAMPLE)),
            accent = accentOf(pixels),
            glow = glowOf(source),
        )
    }

    private fun fromEmoji(emoji: String): Painted {
        val canvas = Bitmap.createBitmap(EMOJI_CANVAS, EMOJI_CANVAS, Bitmap.Config.ARGB_8888)
        val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            textSize = EMOJI_CANVAS * 0.8f
            textAlign = AndroidPaint.Align.CENTER
        }
        val metrics = paint.fontMetrics
        val baseline = EMOJI_CANVAS / 2f - (metrics.ascent + metrics.descent) / 2f

        AndroidCanvas(canvas).drawText(emoji, EMOJI_CANVAS / 2f, baseline, paint)

        val pixels = IntArray(EMOJI_CANVAS * EMOJI_CANVAS)
            .also { canvas.getPixels(it, 0, EMOJI_CANVAS, 0, 0, EMOJI_CANVAS, EMOJI_CANVAS) }
        val accent = accentOf(pixels)
        val glow = if (accent != null) glowOf(canvas) else null

        canvas.recycle()

        return Painted(SubscriptionAvatar.Emoji(emoji), accent, glow)
    }

    // Ореол — крошечная размытая копия: растянутая на всю карточку с билинейной
    // фильтрацией, она выглядит как размытие и не требует Android 12 (blur там
    // только с API 31)
    private fun glowOf(source: Bitmap): ImageBitmap {
        val glow = Bitmap.createBitmap(GLOW_CANVAS, GLOW_CANVAS, Bitmap.Config.ARGB_8888)
        val inset = (GLOW_CANVAS - GLOW_MARK) / 2f

        AndroidCanvas(glow).drawBitmap(
            source,
            AndroidRect(0, 0, source.width, source.height),
            RectF(inset, inset, inset + GLOW_MARK, inset + GLOW_MARK),
            AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG or AndroidPaint.ANTI_ALIAS_FLAG),
        )

        val pixels = IntArray(GLOW_CANVAS * GLOW_CANVAS)
            .also { glow.getPixels(it, 0, GLOW_CANVAS, 0, 0, GLOW_CANVAS, GLOW_CANVAS) }

        glow.setPixels(blurred(pixels, GLOW_CANVAS, GLOW_RADIUS), 0, GLOW_CANVAS, 0, 0, GLOW_CANVAS, GLOW_CANVAS)

        return glow.asImageBitmap()
    }
}

// null — ещё читается; Done(null) — прочитано, но ни логотипа, ни цветного эмодзи нет
private class Done(val painted: Painted?)

@Composable
internal fun rememberSubscriptionLook(item: SubscriptionItem): SubscriptionLook {
    val raw = item.title
    val logoPath = item.logoPath
    val label = remember(raw) { groupLabel(raw) }
    val key = "$logoPath|${item.profile.fetchedAt}|${label.emoji}"

    val done by produceState(SubscriptionLooks.cached(key), key) {
        value = try {
            // Логотип читается с диска — пул IO, а не Default
            withContext(Dispatchers.IO) { SubscriptionLooks.paint(key, logoPath, label.emoji) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Subscription look: $e", e)

            Done(null)
        }
    }

    return remember(raw, label, done, logoPath) {
        val painted = done?.painted
        val avatar = when {
            painted != null -> painted.avatar
            // Логотип ещё читается — пустая плашка, чтобы буква или эмодзи не
            // мелькнули перед ним. Не прочитался (SVG) — эмодзи или буква
            done == null && (logoPath != null || label.emoji != null) -> SubscriptionAvatar.Pending
            label.emoji != null -> SubscriptionAvatar.Emoji(label.emoji)
            else -> SubscriptionAvatar.Monogram(monogramOf(raw) ?: "•")
        }
        // Эмодзи ушло в аватар — в заголовке остаётся текст; название из одного
        // эмодзи остаётся как есть
        val title = if (avatar is SubscriptionAvatar.Emoji && label.text.isNotEmpty()) label.text else raw

        SubscriptionLook(
            title = title,
            avatar = avatar,
            accent = painted?.accent ?: monogramAccent(raw),
            glow = painted?.glow,
        )
    }
}

/**
 * Цвета провайдера, подогнанные под фон карточки: [main] различим на [on],
 * [text] — тот же оттенок, читаемый мелким текстом.
 */
@Immutable
data class AccentColors(val main: Color, val second: Color, val content: Color, val text: Color)

@Composable
internal fun SubscriptionLook.colors(on: Color): AccentColors {
    val background = on.toArgb()
    val dark = ClodTheme.extraColors.dark

    return remember(accent, background, dark) {
        val main = ensureContrast(accent.main, background)
        // Под подписью карточка подкрашена цветом провайдера и сверху его свечение —
        // смешивается так же, как рисуется: подкраска, потом свечение поверх
        val glow = if (dark) GLOW_DARK else GLOW_LIGHT
        val under = Color(main).copy(alpha = glow).compositeOver(lerp(on, Color(main), CARD_TINT)).toArgb()

        AccentColors(
            main = Color(main),
            second = Color(ensureContrast(accent.second, background)),
            content = Color(contentOn(main)),
            text = Color(ensureContrast(accent.main, under, TEXT_CONTRAST)),
        )
    }
}

// Насколько карточка окрашена цветом провайдера и насколько густо его свечение в углу
internal const val CARD_TINT = 0.07f
private const val GLOW_DARK = 0.30f
private const val GLOW_LIGHT = 0.20f

// Мелкому тексту нужно 4,5:1 — полосе и обводке хватает 3:1
private const val TEXT_CONTRAST = 4.5

private val GRAYSCALE = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

@Composable
internal fun SubscriptionAvatarView(
    look: SubscriptionLook,
    colors: AccentColors,
    size: Dp,
    dimmed: Boolean,
    selectedRing: Color?,
    modifier: Modifier = Modifier,
) {
    val corner = RoundedCornerShape(size * 0.31f)
    val tint = if (dimmed) Color.Gray else colors.main
    val plate = lerp(MaterialTheme.colorScheme.surfaceContainerHighest, tint, 0.22f)

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(corner)
                .then(
                    when (val avatar = look.avatar) {
                        is SubscriptionAvatar.Monogram -> Modifier.background(
                            if (dimmed) {
                                Brush.linearGradient(listOf(Color.Gray, Color.DarkGray))
                            } else {
                                Brush.linearGradient(listOf(colors.main, colors.second))
                            },
                        )

                        is SubscriptionAvatar.Logo -> if (avatar.filled) Modifier else Modifier.background(plate)
                        else -> Modifier.background(plate)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when (val avatar = look.avatar) {
                is SubscriptionAvatar.Logo -> Image(
                    bitmap = avatar.bitmap,
                    contentDescription = null,
                    contentScale = if (avatar.filled) ContentScale.Crop else ContentScale.Fit,
                    colorFilter = if (dimmed) GRAYSCALE else null,
                    modifier = if (avatar.filled) {
                        Modifier.size(size)
                    } else {
                        Modifier
                            .size(size)
                            .padding(size * 0.18f)
                    },
                )

                is SubscriptionAvatar.Emoji -> {
                    // Эмодзи — картинка: крупный шрифт системы её не раздувает
                    val fontSize = with(LocalDensity.current) { (size * 0.56f).toSp() }

                    Text(
                        text = avatar.text,
                        fontSize = fontSize,
                        lineHeight = fontSize,
                        modifier = if (dimmed) Modifier.grayscale() else Modifier,
                    )
                }

                is SubscriptionAvatar.Monogram -> {
                    val fontSize = with(LocalDensity.current) { (size * 0.46f).toSp() }

                    Text(
                        text = avatar.letter,
                        fontSize = fontSize,
                        lineHeight = fontSize,
                        fontWeight = FontWeight.Bold,
                        color = if (dimmed) Color.White else colors.content,
                    )
                }

                SubscriptionAvatar.Pending -> Unit
            }
        }

        if (selectedRing != null) {
            val badge = size * 0.42f

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = size * 0.1f, y = size * 0.1f)
                    .size(badge)
                    .border(2.dp, selectedRing, CircleShape)
                    .clip(CircleShape)
                    .background(if (dimmed) Color.Gray else colors.main),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_baseline_check),
                    contentDescription = null,
                    tint = if (dimmed) Color.White else colors.content,
                    modifier = Modifier.size(badge * 0.66f),
                )
            }
        }
    }
}

// Серое эмодзи у истёкшей подписки: шрифт цветной, обесцветить его можно только слоем
private fun Modifier.grayscale(): Modifier = drawWithContent {
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { colorFilter = GRAYSCALE })
        drawContent()
        canvas.restore()
    }
}

/**
 * Ореол: свечение цвета провайдера из верхнего угла в начале строки и размытый
 * логотип, уходящий за верхний край в её конце. Кладётся под содержимое карточки.
 */
@Composable
internal fun SubscriptionGlow(
    look: SubscriptionLook,
    colors: AccentColors,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
) {
    val dark = ClodTheme.extraColors.dark
    val main = if (dimmed) Color.Gray else colors.main
    val second = if (dimmed) Color.Gray else colors.second
    val glow = look.glow

    Canvas(modifier = modifier) {
        // Справа налево ореол зеркальный: свечение от начала строки, логотип за её концом
        val rtl = layoutDirection == LayoutDirection.Rtl
        val start = if (rtl) size.width else 0f
        val end = size.width - start

        drawRect(
            Brush.radialGradient(
                colors = listOf(main.copy(alpha = if (dark) GLOW_DARK else GLOW_LIGHT), Color.Transparent),
                center = Offset(start, 0f),
                radius = size.width * 0.85f,
            ),
        )
        drawRect(
            Brush.radialGradient(
                colors = listOf(second.copy(alpha = if (dark) 0.20f else 0.13f), Color.Transparent),
                center = Offset(end, 0f),
                radius = size.width * 0.65f,
            ),
        )

        if (glow != null) {
            val side = 220.dp.toPx()
            val x = if (rtl) side * 0.72f - side else size.width - side * 0.72f

            drawImage(
                image = glow,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(glow.width, glow.height),
                dstOffset = IntOffset(x.toInt(), (-side * 0.32f).toInt()),
                dstSize = IntSize(side.toInt(), side.toInt()),
                alpha = if (dimmed) 0.25f else if (dark) 0.55f else 0.38f,
                colorFilter = if (dimmed) GRAYSCALE else null,
                filterQuality = FilterQuality.Low,
            )
        }
    }
}

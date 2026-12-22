package com.github.kr328.clash.design.compose.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.theme.ClodTheme
import com.github.kr328.clash.design.compose.theme.TimerTextStyle
import com.github.kr328.clash.design.model.ToggleIntent
import com.github.kr328.clash.design.model.enabled
import com.github.kr328.clash.design.model.label

enum class ConnectionStatus {
    Disconnected,
    Connecting,
    Connected,
    Disconnecting,
}


private const val FACE_HIGHLIGHT = 0.22f

internal val POWER_DIAMETER = 134.dp

internal fun powerFaceCenter(accent: Color, dark: Boolean): Color =
    lerp(accent, if (dark) Color.White else Color.Black, FACE_HIGHLIGHT)

private const val GLOW_REACH = 1.45f
private const val GLOW_LOW = 0.25f
private const val GLOW_HIGH = 0.55f

internal const val GLOW_PERIOD_MS = 2_800L

// Туда и обратно за период; часы стоят — ровно посередине
internal fun glowAlpha(seconds: Float): Float {
    if (seconds.isNaN()) return (GLOW_LOW + GLOW_HIGH) / 2f

    val half = GLOW_PERIOD_MS / 2000f
    val turn = seconds / half % 2f

    return lerp(GLOW_LOW, GLOW_HIGH, FastOutSlowInEasing.transform(if (turn <= 1f) turn else 2f - turn))
}

// Свой слой, где меняется только прозрачность: ни кнопка, ни экран под свечением не
// перерисовываются
@Composable
private fun PowerGlow(color: Color, running: Boolean) {
    val seconds = rememberSlowClock(running)

    Spacer(
        modifier = Modifier
            .requiredSize(POWER_DIAMETER * GLOW_REACH)
            .graphicsLayer {
                alpha = glowAlpha(seconds.value)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .drawWithCache {
                val brush = Brush.radialGradient(listOf(color, Color.Transparent))

                onDrawBehind { drawCircle(brush) }
            },
    )
}

@Composable
fun PowerButton(
    status: ConnectionStatus,
    intent: ToggleIntent,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    visible: Boolean = true,
) {
    val extra = ClodTheme.extraColors

    val haptic = LocalHapticFeedback.current

    val scheme = MaterialTheme.colorScheme
    val off = status == ConnectionStatus.Disconnected

    val accent = when (status) {
        ConnectionStatus.Disconnected -> scheme.surfaceContainer
        ConnectionStatus.Connecting -> extra.statusConnecting
        ConnectionStatus.Connected -> extra.statusConnected
        ConnectionStatus.Disconnecting -> extra.statusConnecting
    }
    val animatedAccent by animateColorAsState(accent, label = "powerAccent")
    val iconTint by animateColorAsState(if (off) scheme.primary else extra.onStatus, label = "powerIcon")
    val ringAlpha by animateFloatAsState(if (off) 1f else 0f, label = "powerRing")
    val ringOuter = scheme.secondaryContainer
    val ringInner = scheme.outlineVariant

    val faceBrush = remember(animatedAccent, extra.dark, off) {
        if (off) {
            SolidColor(animatedAccent)
        } else {
            Brush.radialGradient(
                colors = listOf(
                    powerFaceCenter(animatedAccent, extra.dark),
                    animatedAccent,
                ),
            )
        }
    }

    Box(modifier = modifier.size(POWER_DIAMETER), contentAlignment = Alignment.Center) {
        if (!off) PowerGlow(animatedAccent, running = visible)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(faceBrush)
                .drawWithContent {
                    drawContent()
                    val alpha = ringAlpha
                    if (alpha <= 0f) return@drawWithContent
                    val radius = size.minDimension / 2f
                    drawCircle(
                        color = ringOuter,
                        radius = radius - 1.5.dp.toPx(),
                        alpha = alpha,
                        style = Stroke(width = 3.dp.toPx()),
                    )
                    drawCircle(
                        color = ringInner,
                        radius = radius - 10.dp.toPx(),
                        alpha = alpha,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
                .semantics { if (!intent.enabled) disabled() }
                .clickable(role = Role.Button) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                    onClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    painter = painterResource(R.drawable.ic_power),
                    contentDescription = stringResource(intent.label()),
                    tint = iconTint,
                    modifier = Modifier.size(POWER_DIAMETER * if (caption == null) 0.34f else 0.30f),
                )
                if (caption != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = caption,
                        style = TimerTextStyle,
                        color = extra.onStatus,
                    )
                }
            }
        }
    }
}

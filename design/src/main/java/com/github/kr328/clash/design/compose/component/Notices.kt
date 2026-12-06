package com.github.kr328.clash.design.compose.component

import androidx.annotation.StringRes
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.design.R
import kotlinx.coroutines.delay

private const val NOTICE_SHORT_MILLIS = 2500L
private const val NOTICE_LONG_MILLIS = 5000L

private val NOTICE_MAX_WIDTH = 560.dp
private val NOTICE_MARGIN = 16.dp

enum class NoticeKind { Info, Error }

internal fun noticeDetailTitle(kind: NoticeKind): Int = when (kind) {
    NoticeKind.Info -> R.string.detail
    NoticeKind.Error -> R.string.error
}

@Immutable
data class Notice(
    val id: Long,
    val text: String,
    val longDuration: Boolean,
    val detail: String?,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val kind: NoticeKind,
)

@Stable
class NoticeState {
    var current by mutableStateOf<Notice?>(null)
        private set

    private var counter: Long = 0

    fun show(
        text: String,
        longDuration: Boolean,
        detail: String? = null,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        kind: NoticeKind = NoticeKind.Info,
    ) {
        counter += 1

        current = Notice(counter, text, longDuration, detail, actionLabel, onAction, kind)
    }

    fun dismiss(id: Long) {
        if (current?.id == id) {
            current = null
        }
    }
}

@Composable
fun NoticeHost(state: NoticeState, modifier: Modifier = Modifier) {
    val notice = state.current

    var shown by remember { mutableStateOf<Notice?>(null) }
    var detail by remember { mutableStateOf<Notice?>(null) }

    LaunchedEffect(notice?.id) {
        val active = notice ?: return@LaunchedEffect

        shown = active

        delay(if (active.longDuration) NOTICE_LONG_MILLIS else NOTICE_SHORT_MILLIS)

        state.dismiss(active.id)
    }

    val margin = with(LocalDensity.current) { NOTICE_MARGIN.roundToPx() }

    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn() + slideInVertically { minOf(it / 2, margin) },
        exit = fadeOut() + slideOutVertically { minOf(it / 2, margin) },
        modifier = modifier,
    ) {
        val message = shown ?: notice ?: return@AnimatedVisibility

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 6.dp,
            modifier = Modifier
                .padding(start = NOTICE_MARGIN, end = NOTICE_MARGIN, bottom = NOTICE_MARGIN)
                .widthIn(max = NOTICE_MAX_WIDTH),
        ) {
            var truncated by remember(message.id) { mutableStateOf(false) }

            // «Подробнее» есть смысл показывать, только если в диалоге будет что-то сверх плашки:
            // другой текст или тот же, но обрезанный шестью строками
            val actionLabel = message.actionLabel
                ?: message.detail
                    ?.takeIf { it != message.text || truncated }
                    ?.let { stringResource(R.string.detail) }

            Row(
                modifier = Modifier
                    .animateContentSize()
                    .padding(start = 16.dp, end = if (actionLabel != null) 8.dp else 16.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { truncated = it.hasVisualOverflow },
                    modifier = Modifier.weight(1f, fill = false),
                )

                if (actionLabel != null) {
                    Spacer(Modifier.width(8.dp))

                    TextButton(
                        onClick = {
                            state.dismiss(message.id)

                            val handler = message.onAction

                            if (handler != null) {
                                handler()
                            } else {
                                detail = message.takeIf { it.detail != null }
                            }
                        },
                    ) {
                        Text(
                            text = actionLabel,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }

    detail?.let { opened ->
        val text = opened.detail ?: return@let

        DetailDialog(title = noticeDetailTitle(opened.kind), text = text, onDismiss = { detail = null })
    }
}

@Composable
internal fun DetailDialog(@StringRes title: Int, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) }
        },
    )
}

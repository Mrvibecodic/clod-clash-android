package com.github.kr328.clash.design.compose.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.core.model.LogMessage
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.component.ActivityScaffold
import com.github.kr328.clash.design.compose.component.ConfirmDialog
import com.github.kr328.clash.design.compose.component.ProgressBar
import com.github.kr328.clash.design.compose.component.SearchField
import com.github.kr328.clash.design.compose.component.requestFocusAfterFrame
import com.github.kr328.clash.design.util.format
import com.github.kr328.clash.design.util.logMatches
import com.github.kr328.clash.design.util.matchRanges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Immutable
data class LogcatState(
    val messages: List<LogMessage> = emptyList(),
    val streaming: Boolean = false,
    val firstLine: Long = 0,
)

@Immutable
data class LogcatExport(
    val written: Int,
    val total: Int,
)

sealed interface LogcatAction {
    data object Back : LogcatAction
    data object Close : LogcatAction
    data object Delete : LogcatAction
    data object Export : LogcatAction
    data class Copy(val message: LogMessage) : LogcatAction
}

@Composable
fun LogcatScreen(
    state: LogcatState,
    onAction: (LogcatAction) -> Unit,
    modifier: Modifier = Modifier,
    export: LogcatExport? = null,
) {
    val listState = rememberLazyListState()

    var deleting by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val searchButton = remember { FocusRequester() }
    // Закрытый поиск возвращает фокус на свою кнопку: поле исчезает, и пульт
    // иначе остаётся без фокуса
    var refocus by remember { mutableStateOf(false) }

    val stopSearch = {
        searching = false
        query = ""
        refocus = true
    }

    LaunchedEffect(refocus) {
        if (refocus) {
            searchButton.requestFocusAfterFrame()

            refocus = false
        }
    }

    BackHandler(enabled = searching, onBack = stopSearch)

    // Сохранённый журнал бывает в сотни тысяч строк: поиск идёт в фоне и ждёт,
    // пока запрос допишут. Найденное показывается по тем строкам, в которых
    // искали, — запись тем временем могла сдвинуть номера
    val found by produceState<LogSearch?>(null, state, query) {
        value = if (query.isBlank()) {
            null
        } else {
            delay(SEARCH_DEBOUNCE_MS)

            LogSearch(state, query, withContext(Dispatchers.Default) { logMatches(state.messages, query) })
        }
    }

    val source = found?.source ?: state
    // null — показан весь журнал
    val rows = found?.rows
    val count = rows?.size ?: source.messages.size

    val atBottom = {
        val info = listState.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1

        last < 0 || last >= info.totalItemsCount - 2
    }

    LaunchedEffect(source.messages, rows) {
        if (state.streaming && count > 0 && atBottom()) {
            listState.scrollToItem(count - 1)
        }
    }

    ActivityScaffold(
        title = stringResource(R.string.logcat),
        onBack = { if (searching) stopSearch() else onAction(LogcatAction.Back) },
        modifier = modifier,
        backDescription = if (searching) stringResource(R.string.close) else null,
        titleContent = if (searching) {
            { SearchField(query = query, onQuery = { query = it }) }
        } else {
            null
        },
        actions = {
            if (!searching) {
                IconButton(
                    onClick = { searching = true },
                    modifier = Modifier.focusRequester(searchButton),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_search),
                        contentDescription = stringResource(R.string.search),
                    )
                }
            }

            if (state.streaming) {
                IconButton(onClick = { onAction(LogcatAction.Close) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_stop),
                        contentDescription = stringResource(R.string.clod_logcat_stop),
                    )
                }
            } else {
                IconButton(onClick = { deleting = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_delete),
                        contentDescription = stringResource(R.string.delete),
                    )
                }
                IconButton(onClick = { onAction(LogcatAction.Export) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_publish),
                        contentDescription = stringResource(R.string.export),
                    )
                }
            }
        },
    ) { padding ->
        // Файл журнала пуст (запись остановили сразу): так и сказать, а не
        // показывать пустой экран; идущая запись ещё наполнится
        if (!state.streaming && state.messages.isEmpty()) {
            Text(
                text = stringResource(R.string.clod_log_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(padding)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            )
        }

        if (found?.rows?.isEmpty() == true && source.messages.isNotEmpty()) {
            Text(
                text = stringResource(R.string.clod_nothing_found),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(padding)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            )
        }

        LazyColumn(state = listState, contentPadding = padding) {
            items(count, key = { source.firstLine + (rows?.get(it) ?: it) }) {
                val message = source.messages[rows?.get(it) ?: it]

                LogRow(
                    message = message,
                    query = found?.query.orEmpty(),
                    onCopy = { onAction(LogcatAction.Copy(message)) },
                )
            }
        }
    }

    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.delete),
            text = stringResource(R.string.clod_log_delete_message),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                deleting = false
                onAction(LogcatAction.Delete)
            },
            onDismiss = { deleting = false },
        )
    }

    export?.let { ExportProgressDialog(it) }
}

@Composable
private fun ExportProgressDialog(export: LogcatExport) {
    AlertDialog(
        onDismissRequest = {},
        text = {
            ProgressBar(
                progress = if (export.total > 0) export.written.toFloat() / export.total else null,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {},
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LogRow(message: LogMessage, query: String, onCopy: () -> Unit) {
    val context = LocalContext.current
    val mark = MaterialTheme.colorScheme.primaryContainer
    val text = remember(message.message, query, mark) { highlighted(message.message, query, SpanStyle(background = mark)) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {},
                onLongClickLabel = stringResource(R.string.clod_copy),
                onLongClick = onCopy,
            )
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(levelLabel(message.level)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = message.time.format(context, includeDate = false),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun levelLabel(level: LogMessage.Level): Int = when (level) {
    LogMessage.Level.Debug -> R.string.debug
    LogMessage.Level.Info -> R.string.info
    LogMessage.Level.Warning -> R.string.warning
    LogMessage.Level.Error -> R.string.error
    LogMessage.Level.Silent -> R.string.silent
    LogMessage.Level.Unknown -> R.string.clod_log_level_unknown
}

private fun highlighted(text: String, query: String, style: SpanStyle): AnnotatedString {
    val ranges = matchRanges(text, query)

    if (ranges.isEmpty()) return AnnotatedString(text)

    return buildAnnotatedString {
        append(text)

        ranges.forEach { addStyle(style, it.first, it.last + 1) }
    }
}

private class LogSearch(val source: LogcatState, val query: String, val rows: IntArray)

private const val SEARCH_DEBOUNCE_MS = 200L

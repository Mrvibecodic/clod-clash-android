package com.github.kr328.clash.design.compose.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput

// Потянуть список вниз. Ход работы показывает кнопка в шапке вкладки, поэтому
// значок виден, только пока тянут: на весь замер он закрывал бы первую строку.
// Прокрутку от пульта ТВ и колеса мыши Compose не отличает от пальца, а отпускания
// у неё нет: значок остался бы висеть — поэтому жест включён, только пока касаются
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PullToRefresh(enabled: Boolean, onRefresh: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberPullToRefreshState()
    var touched by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        touched = awaitPointerEvent(PointerEventPass.Initial).changes
                            .any { it.pressed && it.type != PointerType.Mouse }
                    }
                }
            }
            .pullToRefresh(
                isRefreshing = false,
                state = state,
                enabled = enabled && touched,
                onRefresh = { if (enabled) onRefresh() },
            ),
    ) {
        content()

        PullToRefreshDefaults.Indicator(
            state = state,
            isRefreshing = false,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

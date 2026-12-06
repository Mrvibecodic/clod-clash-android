package com.github.kr328.clash.design.compose.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.screen.MainAction
import com.github.kr328.clash.design.compose.screen.MainTab
import com.github.kr328.clash.design.model.HomeRoute
import com.github.kr328.clash.design.util.bidiIsolated

@Composable
internal fun RouteRow(
    route: HomeRoute,
    label: String,
    leading: Painter,
    marksOnly: Boolean,
    pingBounds: PingBounds,
    freeze: Map<String, String>,
    onAction: (MainAction) -> Unit,
    // Нажатие на строку с группой route
    onOpen: (group: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenLabel: String? = null,
) {
    if (route is HomeRoute.Direct) {
        SelectorRow(
            label = stringResource(R.string.clod_mode),
            value = stringResource(R.string.clod_home_direct),
            leading = painterResource(R.drawable.ic_baseline_vpn_lock),
            onClick = { onAction(MainAction.SelectTab(MainTab.More)) },
            modifier = modifier,
        )

        return
    }

    val group = when (route) {
        is HomeRoute.Server -> route.group
        is HomeRoute.Bypass -> route.group
        is HomeRoute.Blocked -> route.group
        is HomeRoute.MobileOnly -> route.group
        HomeRoute.Direct, HomeRoute.None -> return
    }

    val delay = (route as? HomeRoute.Server)?.delay
    val mark = (route as? HomeRoute.Server)?.name?.let { freeze[it] }

    SelectorRow(
        modifier = modifier,
        label = label,
        value = when (route) {
            is HomeRoute.Server -> (route.title ?: stringResource(R.string.proxy)).bidiIsolated()
            is HomeRoute.Blocked -> stringResource(R.string.clod_home_blocked)
            is HomeRoute.MobileOnly -> stringResource(R.string.clod_servers_mobile_only)
            else -> stringResource(R.string.clod_home_bypass)
        },
        leading = leading,
        caption = (route as? HomeRoute.Server)?.via?.let { stringResource(R.string.clod_home_via, it.bidiIsolated()) },
        onClick = { onOpen(group) },
        onClickLabel = onOpenLabel,
        trailing = if (delay != null || mark != null) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (mark != null) {
                        // Зона касания как в списке: промах нажал бы саму строку
                        FreezePill(
                            on = MaterialTheme.colorScheme.surfaceContainerLow,
                            onClick = { onAction(MainAction.ShowFreeze) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                        if (delay != null) Spacer(Modifier.width(6.dp))
                    }
                    if (delay != null) {
                        // Та же пилюля, что в списке серверов: одна шкала, один вид
                        DelayPill(
                            delay = delay,
                            on = MaterialTheme.colorScheme.surfaceContainerLow,
                            marksOnly = marksOnly,
                            bounds = pingBounds,
                        )
                    }
                }
            }
        } else {
            null
        },
    )
}

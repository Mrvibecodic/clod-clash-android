package com.github.kr328.clash.design.compose.screen

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.design.R

@Immutable
data class ReliabilityState(
    val batteryIgnored: Boolean = false,
    val alwaysOn: Boolean? = null,
)

@Composable
private fun ReliabilityStep(
    title: String,
    subtitle: String,
    iconRes: Int,
    done: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (done) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            painter = painterResource(
                if (done) R.drawable.ic_baseline_check else R.drawable.ic_chevron_right,
            ),
            contentDescription = null,
            tint = if (done) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

// «Постоянный VPN» для сторонних приложений есть с Android 7, а узнать, включён
// ли он, система даёт только с Android 10: до него вместо состояния — подсказка,
// где его включить
private val alwaysOnExists = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
private val alwaysOnReadable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

@Composable
private fun alwaysOnSubtitle(alwaysOn: Boolean?): String = when {
    alwaysOn == true -> stringResource(R.string.clod_reliability_always_on_enabled)
    alwaysOn == false -> stringResource(R.string.clod_reliability_always_on_disabled)
    alwaysOnReadable -> stringResource(R.string.clod_reliability_always_on_unknown)
    else -> stringResource(R.string.clod_reliability_always_on_manual)
}

@Composable
fun ReliabilityRows(state: ReliabilityState, onAction: (MainAction) -> Unit) {
    ReliabilityStep(
        title = stringResource(R.string.clod_reliability_battery),
        subtitle = if (state.batteryIgnored) {
            stringResource(R.string.clod_reliability_battery_allowed)
        } else {
            stringResource(R.string.clod_reliability_battery_limited)
        },
        iconRes = R.drawable.ic_baseline_battery,
        done = state.batteryIgnored,
        onClick = { onAction(MainAction.ReliabilityAllowBattery) },
    )
    if (alwaysOnExists) {
        ReliabilityStep(
            title = stringResource(R.string.clod_reliability_always_on),
            subtitle = alwaysOnSubtitle(state.alwaysOn),
            iconRes = R.drawable.ic_baseline_vpn_lock,
            done = state.alwaysOn == true,
            onClick = { onAction(MainAction.ReliabilityOpenVpnSettings) },
        )
    }
}

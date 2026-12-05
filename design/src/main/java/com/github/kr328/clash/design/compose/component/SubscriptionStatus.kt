package com.github.kr328.clash.design.compose.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.theme.ClodTheme
import com.github.kr328.clash.design.util.formatDate
import com.github.kr328.clash.service.model.PanelInfo
import com.github.kr328.clash.service.model.Profile
import java.util.concurrent.TimeUnit

enum class NoServersReason {
    DeviceLimit,

    DeviceNotIdentified,

    Expired,

    Traffic,

    Provider,
}

private const val HWID_LIMIT_REACHED = "limit"
private const val HWID_NOT_SUPPORTED = "not-supported"

fun Profile.usedTraffic(): Long {
    val sum = upload.coerceAtLeast(0) + download.coerceAtLeast(0)

    return if (sum < 0) Long.MAX_VALUE else sum
}

// expire == 0 — срока у подписки нет
fun Profile.expiredAt(now: Long): Boolean = expire in 1 until now

fun Profile.exhausted(used: Long): Boolean = total > 0 && used >= total

// Израсходовано не меньше percent процентов лимита
fun Profile.lowTraffic(used: Long, percent: Int): Boolean = total > 0 && used.toDouble() * 100 >= total.toDouble() * percent

sealed interface TrafficLimit {
    data class Limited(val total: Long) : TrafficLimit
    data object Unlimited : TrafficLimit
    data object Unknown : TrafficLimit
}

fun Profile.trafficLimit(): TrafficLimit = when {
    total > 0 -> TrafficLimit.Limited(total)
    quota -> TrafficLimit.Unlimited
    else -> TrafficLimit.Unknown
}

fun noServersReason(profile: Profile?, panel: PanelInfo?, now: Long): NoServersReason? {
    when (panel?.hwidState) {
        HWID_LIMIT_REACHED -> return NoServersReason.DeviceLimit
        HWID_NOT_SUPPORTED -> return NoServersReason.DeviceNotIdentified
    }

    if (panel?.noServers != true) return null

    if (profile != null) {
        if (profile.expiredAt(now)) return NoServersReason.Expired

        if (profile.exhausted(profile.usedTraffic())) return NoServersReason.Traffic
    }

    return NoServersReason.Provider
}

@Composable
fun NoServersCard(
    reason: NoServersReason,
    panel: PanelInfo?,
    profile: Profile?,
    onOpenUrl: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val warning = reason == NoServersReason.Traffic

    val accent = if (warning) ClodTheme.extraColors.statusConnecting else MaterialTheme.colorScheme.error

    AccentCard(
        accent = accent,
        icon = painterResource(iconOf(reason)),
        title = stringResource(noServersTitle(reason)),
        message = noServersMessage(reason, panel, profile),
        modifier = modifier,
    ) {
        Actions(
            reason = reason,
            panel = panel,
            onOpenUrl = onOpenUrl,
            onOpenSettings = onOpenSettings,
        )
    }
}

@Composable
private fun Actions(
    reason: NoServersReason,
    panel: PanelInfo?,
    onOpenUrl: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val support = panel?.supportUrl.orEmpty()
    val portal = panel?.portalUrl.orEmpty()

    val primary: Pair<Int, () -> Unit>? = when {
        reason == NoServersReason.DeviceNotIdentified -> R.string.clod_open_settings to onOpenSettings
        reason == NoServersReason.DeviceLimit && support.isNotBlank() -> R.string.clod_support to { onOpenUrl(support) }
        portal.isNotBlank() -> R.string.clod_portal to { onOpenUrl(portal) }
        support.isNotBlank() -> R.string.clod_support to { onOpenUrl(support) }
        else -> null
    }

    val secondary: Pair<Int, () -> Unit>? = when {
        support.isNotBlank() && primary?.first != R.string.clod_support ->
            R.string.clod_support to { onOpenUrl(support) }

        portal.isNotBlank() && primary?.first != R.string.clod_portal ->
            R.string.clod_portal to { onOpenUrl(portal) }

        else -> null
    }

    if (primary == null && secondary == null) return

    Spacer(Modifier.height(12.dp))

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        primary?.let { (label, action) ->
            Button(
                onClick = action,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(label),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        secondary?.let { (label, action) ->
            OutlinedButton(onClick = action) {
                Text(
                    text = stringResource(label),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun iconOf(reason: NoServersReason): Int = when (reason) {
    NoServersReason.DeviceLimit, NoServersReason.DeviceNotIdentified -> R.drawable.ic_baseline_key
    NoServersReason.Expired -> R.drawable.ic_baseline_update
    NoServersReason.Traffic -> R.drawable.ic_baseline_swap_vert
    NoServersReason.Provider -> R.drawable.ic_outline_info
}

internal fun noServersTitle(reason: NoServersReason): Int = when (reason) {
    NoServersReason.DeviceLimit -> R.string.clod_no_servers_device_title
    NoServersReason.DeviceNotIdentified -> R.string.clod_no_servers_unidentified_title
    NoServersReason.Expired -> R.string.clod_no_servers_expired_title
    NoServersReason.Traffic -> R.string.clod_no_servers_traffic_title
    NoServersReason.Provider -> R.string.clod_no_servers_provider_title
}

@Composable
internal fun noServersMessage(reason: NoServersReason, panel: PanelInfo?, profile: Profile?): String = when (reason) {
    NoServersReason.DeviceLimit -> stringResource(R.string.clod_no_servers_device)

    NoServersReason.DeviceNotIdentified -> stringResource(R.string.clod_no_servers_unidentified)

    NoServersReason.Expired ->
        stringResource(R.string.clod_no_servers_expired_date, formatDate(profile?.expire ?: 0))

    NoServersReason.Traffic -> {
        val refill = refillMillis(panel)

        if (refill > 0) {
            stringResource(R.string.clod_no_servers_traffic_date, formatDate(refill))
        } else {
            stringResource(R.string.clod_no_servers_traffic)
        }
    }

    NoServersReason.Provider -> stringResource(R.string.clod_no_servers_provider)
}

private fun refillMillis(panel: PanelInfo?): Long {
    val seconds = panel?.refillDate ?: 0

    return if (seconds > 0) TimeUnit.SECONDS.toMillis(seconds) else 0
}

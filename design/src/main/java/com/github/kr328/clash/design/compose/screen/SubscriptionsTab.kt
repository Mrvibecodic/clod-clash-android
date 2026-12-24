package com.github.kr328.clash.design.compose.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.kr328.clash.core.util.toBytesString
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.component.ConfirmDialog
import com.github.kr328.clash.design.compose.component.NoServersReason
import com.github.kr328.clash.design.compose.component.Pill
import com.github.kr328.clash.design.compose.component.RadioOption
import com.github.kr328.clash.design.compose.component.SyncIcon
import com.github.kr328.clash.design.compose.component.PullToRefresh
import com.github.kr328.clash.design.compose.component.SyncIconButton
import com.github.kr328.clash.design.compose.component.TrafficLimit
import com.github.kr328.clash.design.compose.component.chipStripScroll
import com.github.kr328.clash.design.compose.component.exhausted
import com.github.kr328.clash.design.compose.component.expiredAt
import com.github.kr328.clash.design.compose.component.lowTraffic
import com.github.kr328.clash.design.compose.component.noServersMessage
import com.github.kr328.clash.design.compose.component.noServersReason
import com.github.kr328.clash.design.compose.component.noServersTitle
import com.github.kr328.clash.design.compose.component.trafficLimit
import com.github.kr328.clash.design.compose.component.usedTraffic
import com.github.kr328.clash.design.compose.theme.ClodTheme
import com.github.kr328.clash.design.compose.theme.statusContainer
import com.github.kr328.clash.design.compose.theme.statusText
import com.github.kr328.clash.design.util.bidiIsolated
import com.github.kr328.clash.design.util.formatDate
import com.github.kr328.clash.design.util.localeCollator
import com.github.kr328.clash.design.util.relativeTime
import com.github.kr328.clash.service.model.PanelInfo
import com.github.kr328.clash.service.model.Profile
import com.github.kr328.clash.service.subscription.SubscriptionAlerts
import com.github.kr328.clash.service.subscription.wholeDaysLeft
import java.util.concurrent.TimeUnit

internal enum class SubscriptionState {
    Draft,
    Active,
    LowTraffic,
    Expiring,
    Exhausted,
    Expired,
}

internal fun subscriptionState(profile: Profile, now: Long, lowTrafficPercent: Int? = null): SubscriptionState {
    if (!profile.imported) return SubscriptionState.Draft

    val expiry = expiryState(profile, now)
    val traffic = trafficState(profile, lowTrafficPercent)

    return when {
        expiry == SubscriptionState.Expired -> expiry
        traffic == SubscriptionState.Exhausted -> traffic
        expiry != null -> expiry
        else -> traffic ?: SubscriptionState.Active
    }
}

/** Беда со сроком: Expired, Expiring или `null`. */
internal fun expiryState(profile: Profile, now: Long): SubscriptionState? = when {
    profile.expiredAt(now) -> SubscriptionState.Expired
    profile.expire > 0 && profile.expire - now <= TimeUnit.DAYS.toMillis(3) -> SubscriptionState.Expiring
    else -> null
}

/** Беда с трафиком: Exhausted, LowTraffic или `null`. */
internal fun trafficState(profile: Profile, lowTrafficPercent: Int? = null): SubscriptionState? {
    val used = profile.usedTraffic()

    return when {
        profile.exhausted(used) -> SubscriptionState.Exhausted
        lowTrafficPercent != null && profile.lowTraffic(used, lowTrafficPercent) -> SubscriptionState.LowTraffic
        else -> null
    }
}

/**
 * Порог «мало трафика» — старший из порогов напоминаний провайдера ниже 100%:
 * карточка предупреждает тогда же, когда и уведомление. Пустой список — провайдер
 * напоминания выключил, и карточка тоже молчит.
 */
internal fun lowTrafficPercent(panel: PanelInfo?): Int? =
    (panel?.notifyTrafficPercent ?: SubscriptionAlerts.DEFAULT_TRAFFIC_PERCENT)
        .filter { it in 1..99 }
        .maxOrNull()

internal fun SubscriptionItem.state(now: Long): SubscriptionState =
    subscriptionState(profile, now, lowTrafficPercent(panel))

@Composable
internal fun SubscriptionState.color(): Color = when (this) {
    SubscriptionState.Draft -> ClodTheme.extraColors.statusStopped
    SubscriptionState.Active -> ClodTheme.extraColors.statusConnected
    SubscriptionState.LowTraffic, SubscriptionState.Expiring -> ClodTheme.extraColors.statusConnecting
    SubscriptionState.Exhausted, SubscriptionState.Expired -> MaterialTheme.colorScheme.error
}

@Composable
internal fun SubscriptionState.label(): String = stringResource(
    when (this) {
        SubscriptionState.Draft -> R.string.clod_sub_draft
        SubscriptionState.Active -> R.string.clod_sub_active
        SubscriptionState.LowTraffic -> R.string.clod_sub_low_traffic
        SubscriptionState.Expiring -> R.string.clod_sub_expiring
        SubscriptionState.Exhausted -> R.string.clod_sub_exhausted
        SubscriptionState.Expired -> R.string.clod_sub_expired
    },
)

@Composable
internal fun expiryLeft(expire: Long, now: Long): String? {
    if (expire <= 0 || expire <= now) return null

    val days = wholeDaysLeft(expire - now)

    return if (days > 0) {
        stringResource(R.string.clod_sub_days, days)
    } else {
        stringResource(R.string.clod_sub_last_day)
    }
}

@Composable
internal fun expiryDate(profile: Profile, now: Long): String = stringResource(
    if (profile.expiredAt(now)) R.string.clod_sub_expired_at else R.string.clod_sub_until,
    formatDate(profile.expire),
)

@Composable
fun SubscriptionsTab(state: SubscriptionsState, onAction: (MainAction) -> Unit, loaded: Boolean) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.clod_tab_subscriptions),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (state.profiles.isNotEmpty()) {
                SyncIconButton(
                    spinning = state.updating,
                    contentDescription = stringResource(R.string.clod_sub_update_all),
                    onClick = { onAction(MainAction.UpdateAllProfiles) },
                )
                IconButton(onClick = { onAction(MainAction.NewProfile) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_add),
                        contentDescription = stringResource(R.string.clod_sub_add),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (state.profiles.isEmpty()) {
            // До первого чтения «подписок нет» — неправда: данные ещё не пришли
            if (loaded) EmptySubscriptions(onAction) else Waiting()
            return@Column
        }

        val counts = remember(state.profiles) {
            state.profiles.mapNotNull { it.group }.groupingBy { it }.eachCount()
        }
        val groups = remember(counts) {
            counts.keys.sortedWith(localeCollator())
        }
        if (groups.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .chipStripScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = state.selectedGroup == null,
                    onClick = { onAction(MainAction.SelectSubscriptionGroup(null)) },
                    label = {
                        Text(
                            stringResource(R.string.clod_group_all) +
                                " · " + state.profiles.size,
                        )
                    },
                )
                groups.forEach { group ->
                    val count = counts[group] ?: 0
                    FilterChip(
                        selected = state.selectedGroup == group,
                        onClick = { onAction(MainAction.SelectSubscriptionGroup(group)) },
                        label = { Text("$group · $count") },
                    )
                }
            }
        }

        val visible = remember(state.profiles, state.selectedGroup) {
            state.profiles.filter {
                state.selectedGroup == null || it.group == state.selectedGroup
            }
        }

        PullToRefresh(
            enabled = !state.updating,
            onRefresh = { onAction(MainAction.UpdateAllProfiles) },
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .selectableGroup(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items = visible, key = { it.profile.uuid.toString() }) { item ->
                    SubscriptionCard(
                        item = item,
                        known = groups,
                        updating = item.profile.uuid in state.updatingUuids,
                        onAction = onAction,
                    )
                }
            }
        }
    }
}

@Composable
private fun SubscriptionCard(
    item: SubscriptionItem,
    known: List<String>,
    updating: Boolean,
    onAction: (MainAction) -> Unit,
) {
    val profile = item.profile
    val clock = LocalClock.current
    val now = remember(profile, clock) { item.panelNow() }
    val status = item.state(now)
    val missed = remember(profile, clock) { item.missedUpdates(clock) }
    val look = rememberSubscriptionLook(item)
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }

    if (deleting) {
        ConfirmDialog(
            title = stringResource(R.string.delete),
            text = stringResource(R.string.clod_sub_delete_message, item.title.bidiIsolated()),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                deleting = false
                onAction(MainAction.DeleteProfile(profile))
            },
            onDismiss = { deleting = false },
        )
    }

    if (picking) {
        GroupPicker(
            current = item.group,
            known = known,
            onDismiss = { picking = false },
            onPick = {
                picking = false
                onAction(MainAction.SetSubscriptionGroup(profile, it))
            },
        )
    }

    SubscriptionSurface(
        item = item,
        look = look,
        status = status,
        now = now,
        selected = profile.active,
        missed = missed,
        stale = missed >= 2,
        updating = updating,
        onAction = onAction,
        // Рябь и фокус пульта — по скруглённой форме карточки, а не прямоугольником
        modifier = Modifier
            .clip(SUBSCRIPTION_CARD_SHAPE)
            .selectable(selected = profile.active, role = Role.RadioButton) {
                onAction(MainAction.ActivateProfile(profile))
            },
    ) {
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_baseline_more_vert),
                    contentDescription = stringResource(R.string.clod_sub_menu),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (item.updatable) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.update)) },
                        enabled = !updating,
                        onClick = {
                            menuOpen = false
                            onAction(MainAction.UpdateProfile(profile))
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.edit)) },
                    onClick = {
                        menuOpen = false
                        onAction(MainAction.EditProfile(profile))
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.clod_group_move)) },
                    onClick = {
                        menuOpen = false
                        picking = true
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    onClick = {
                        menuOpen = false
                        deleting = true
                    },
                )
            }
        }
    }
}

@Composable
fun ActiveSubscriptionCard(
    item: SubscriptionItem,
    showActions: Boolean,
    onAction: (MainAction) -> Unit,
) {
    val profile = item.profile
    val clock = LocalClock.current
    val now = remember(profile, clock) { item.panelNow() }
    val status = subscriptionState(profile, now)
    val critical = status != SubscriptionState.Active

    if (!critical) return
    if (profile.total <= 0L && profile.expire <= 0L) return

    val used = profile.usedTraffic()
    val panel = item.panel

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.title.bidiIsolated(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (profile.expire > 0) {
                    StatusBadge(
                        text = expiryLeft(profile.expire, now) ?: status.label(),
                        color = status.color(),
                        on = MaterialTheme.colorScheme.surfaceContainerLow,
                    )
                }
            }

            // Карточка есть только при лимите трафика или сроке, так строка
            // «трафик · срок» здесь не пропадает никогда
            UsageBlock(
                profile = profile,
                used = used,
                expiry = if (profile.expire > 0) expiryDate(profile, now) else null,
                expiryStyle = MaterialTheme.typography.bodySmall.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                gap = 8.dp,
            )

            if (showActions && panel != null &&
                (panel.portalUrl.isNotBlank() || panel.supportUrl.isNotBlank())
            ) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (panel.portalUrl.isNotBlank()) {
                        Button(
                            onClick = { onAction(MainAction.OpenUrl(panel.portalUrl)) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(R.string.clod_portal),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (panel.supportUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = { onAction(MainAction.OpenUrl(panel.supportUrl)) },
                            modifier = if (panel.portalUrl.isBlank()) {
                                Modifier.weight(1f)
                            } else {
                                Modifier
                            },
                        ) {
                            Text(
                                text = stringResource(R.string.clod_support),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageBlock(
    profile: Profile,
    used: Long,
    expiry: String?,
    expiryStyle: TextStyle,
    gap: Dp,
    trackColor: Color = ProgressIndicatorDefaults.linearTrackColor,
) {
    val traffic = trafficText(profile, used)

    if (traffic != null || expiry != null) {
        Spacer(Modifier.height(gap))

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (traffic != null) {
                Text(
                    text = traffic,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (expiry != null) {
                Text(text = expiry, style = expiryStyle)
            }
        }
    }

    if (profile.total > 0) {
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { (used.toFloat() / profile.total).coerceIn(0f, 1f) },
            color = MaterialTheme.colorScheme.primary,
            trackColor = trackColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
        )
    }
}

/**
 * Карточка подписки во вкладке «Подписки»: цвет и ореол провайдера, плитки
 * «Трафик» и «Срок», при беде — пояснение и кнопки провайдера.
 */
@Composable
private fun SubscriptionSurface(
    item: SubscriptionItem,
    look: SubscriptionLook,
    status: SubscriptionState,
    now: Long,
    selected: Boolean,
    missed: Int,
    stale: Boolean,
    updating: Boolean,
    onAction: (MainAction) -> Unit,
    modifier: Modifier = Modifier,
    menu: @Composable () -> Unit,
) {
    val profile = item.profile
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    val colors = look.colors(base)
    val draft = status == SubscriptionState.Draft
    val dimmed = status == SubscriptionState.Expired
    val container = if (draft || dimmed) base else lerp(base, colors.main, CARD_TINT)
    val warn = ClodTheme.extraColors.statusConnecting
    val reason = noServersReason(profile, item.panel, now)
        ?.takeIf { it != NoServersReason.Expired && it != NoServersReason.Traffic }
    val large = largeFont()
    val badge = @Composable {
        StatusBadge(
            text = if (reason != null) stringResource(R.string.clod_no_servers) else status.label(),
            color = if (reason != null) MaterialTheme.colorScheme.error else status.color(),
            on = container,
        )
    }

    Card(
        shape = SUBSCRIPTION_CARD_SHAPE,
        colors = CardDefaults.cardColors(containerColor = container),
        border = when {
            stale -> BorderStroke(2.dp, warn)
            selected && !draft -> BorderStroke(2.dp, if (dimmed) MaterialTheme.colorScheme.outline else colors.main)
            draft -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            else -> null
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        Box {
            if (!draft) {
                SubscriptionGlow(look = look, colors = colors, dimmed = dimmed, modifier = Modifier.matchParentSize())
            }

            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SubscriptionAvatarView(
                        look = look,
                        colors = colors,
                        size = 48.dp,
                        dimmed = dimmed || draft,
                        selectedRing = if (selected && !draft) container else null,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = look.title.bidiIsolated(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = if (large) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Subtitle(
                            item = item,
                            selected = selected,
                            missed = missed,
                            accent = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else colors.text,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 6.dp)
                            .size(18.dp),
                    ) {
                        if (updating) {
                            SyncIcon(
                                spinning = true,
                                contentDescription = stringResource(R.string.clod_sub_updating),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (!large) badge()
                    menu()
                }

                // Крупный шрифт: метка рядом с названием отняла бы у него почти всю
                // ширину, и имя ломалось бы посреди слова — она уходит строкой ниже
                if (large) {
                    Spacer(Modifier.height(8.dp))
                    badge()
                }

                if (draft) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.clod_sub_draft_activate),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Metrics(item = item, now = now, colors = colors, dimmed = dimmed)
                }

                // Метка «Нет серверов» без пояснения оставляла бы гадать — оба пояснения сразу
                if (stale) {
                    Alert(
                        color = warn,
                        icon = R.drawable.ic_baseline_sync,
                        title = stringResource(R.string.clod_sub_stale_title),
                        text = stringResource(R.string.clod_sub_stale_detail, relativeTime(profile.fetchedAt, LocalClock.current)),
                    )
                }
                if (reason != null) {
                    Alert(
                        color = MaterialTheme.colorScheme.error,
                        icon = if (reason == NoServersReason.Provider) R.drawable.ic_outline_info else R.drawable.ic_baseline_key,
                        title = stringResource(noServersTitle(reason)),
                        text = noServersMessage(reason, item.panel, profile),
                    )
                }

                CardActions(
                    item = item,
                    status = status,
                    reason = reason,
                    stale = stale,
                    updating = updating,
                    colors = colors,
                    dimmed = dimmed,
                    onAction = onAction,
                )
            }
        }
    }
}

private val SUBSCRIPTION_CARD_SHAPE = RoundedCornerShape(20.dp)

@Composable
private fun Subtitle(item: SubscriptionItem, selected: Boolean, missed: Int, accent: Color) {
    val profile = item.profile
    val clock = LocalClock.current
    val warn = ClodTheme.extraColors.statusConnecting
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val rest = buildList {
        item.group?.let { add(it.bidiIsolated()) }
        if (missed != 1 && item.updatable && profile.fetchedAt > 0) {
            add(stringResource(R.string.clod_sub_updated, relativeTime(profile.fetchedAt, clock)))
        }
    }

    val text = buildAnnotatedString {
        if (selected) {
            withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Medium)) {
                append(stringResource(R.string.clod_sub_in_use))
            }
        }
        if (missed == 1) {
            if (length > 0) append(" · ")
            withStyle(SpanStyle(color = warn.statusText())) {
                append("● ")
                append(stringResource(R.string.clod_sub_stale, relativeTime(profile.fetchedAt, clock)))
            }
        }
        rest.forEach {
            if (length > 0) append(" · ")
            append(it)
        }
    }

    if (text.isEmpty()) return

    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = muted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Metrics(
    item: SubscriptionItem,
    now: Long,
    colors: AccentColors,
    dimmed: Boolean,
) {
    val profile = item.profile
    val used = profile.usedTraffic()
    val limit = profile.trafficLimit()
    val traffic = limit !is TrafficLimit.Unknown || used > 0
    val expiry = profile.expire > 0

    if (!traffic && !expiry) return

    Spacer(Modifier.height(12.dp))

    // Ни лимита, ни срока — плитки пустовали бы, хватает строки
    if (limit !is TrafficLimit.Limited && !expiry) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_baseline_swap_vert),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = trafficText(profile, used).orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.clod_sub_no_expiry),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        return
    }

    // Крупный шрифт: в половине ширины число, остаток и дата обрезались бы
    // многоточием — плитки встают друг под другом во всю ширину
    if (largeFont()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (traffic) {
                TrafficTile(item, used, limit, now, colors, dimmed, Modifier.fillMaxWidth())
            }
            if (expiry) {
                ExpiryTile(profile, now, Modifier.fillMaxWidth())
            }
        }

        return
    }

    Row(
        modifier = Modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (traffic) {
            TrafficTile(
                item = item,
                used = used,
                limit = limit,
                now = now,
                colors = colors,
                dimmed = dimmed,
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxHeight(),
            )
        }
        if (expiry) {
            ExpiryTile(
                profile = profile,
                now = now,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

private const val LARGE_FONT_SCALE = 1.3f

@Composable
private fun largeFont(): Boolean = LocalDensity.current.fontScale >= LARGE_FONT_SCALE

@Composable
private fun TrafficTile(
    item: SubscriptionItem,
    used: Long,
    limit: TrafficLimit,
    now: Long,
    colors: AccentColors,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
) {
    // Своя беда плитки, а не общая метка: у истекающей подписки с малым остатком
    // подсвечены обе плитки. Истёкшая карточка серая целиком
    val tone = when (trafficState(item.profile, lowTrafficPercent(item.panel)).takeIf { !dimmed }) {
        SubscriptionState.Exhausted -> MaterialTheme.colorScheme.error
        SubscriptionState.LowTraffic -> ClodTheme.extraColors.statusConnecting
        else -> null
    }

    when (limit) {
        is TrafficLimit.Limited -> {
            val left = (limit.total - used).coerceAtLeast(0)
            // Дата обнуления в прошлом — провайдер ещё не прислал новую: молчим
            val refill = item.panel?.refillDate?.takeIf { it > 0 }?.let { TimeUnit.SECONDS.toMillis(it) }?.takeIf { it > now }

            Tile(
                icon = R.drawable.ic_baseline_swap_vert,
                label = stringResource(R.string.clod_quota_traffic),
                value = left.toBytesString(),
                note = stringResource(R.string.clod_sub_left_of, limit.total.toBytesString()),
                tone = tone?.statusText(),
                // Полоса — остаток: пустеет по мере расхода, как батарейка
                progress = left.toFloat() / limit.total,
                bar = when {
                    tone != null -> SolidColor(tone)
                    dimmed -> SolidColor(MaterialTheme.colorScheme.outline)
                    else -> Brush.horizontalGradient(listOf(colors.main, colors.second))
                },
                extra = refill?.let { stringResource(R.string.clod_sub_refill, formatDate(it)) },
                dimmed = dimmed,
                modifier = modifier,
            )
        }

        TrafficLimit.Unlimited -> Tile(
            icon = R.drawable.ic_baseline_swap_vert,
            label = stringResource(R.string.clod_quota_traffic),
            value = "∞",
            note = stringResource(R.string.clod_sub_unlimited_used, used.toBytesString()),
            tone = null,
            progress = null,
            bar = null,
            extra = null,
            dimmed = dimmed,
            modifier = modifier,
        )

        TrafficLimit.Unknown -> Tile(
            icon = R.drawable.ic_baseline_swap_vert,
            label = stringResource(R.string.clod_quota_traffic),
            value = used.toBytesString(),
            note = stringResource(R.string.clod_sub_used),
            tone = null,
            progress = null,
            bar = null,
            extra = null,
            dimmed = dimmed,
            modifier = modifier,
        )
    }
}

@Composable
private fun ExpiryTile(profile: Profile, now: Long, modifier: Modifier = Modifier) {
    val state = expiryState(profile, now)
    val expired = state == SubscriptionState.Expired
    val tone = when (state) {
        SubscriptionState.Expired -> MaterialTheme.colorScheme.error
        SubscriptionState.Expiring -> ClodTheme.extraColors.statusConnecting
        else -> null
    }

    Tile(
        icon = R.drawable.ic_baseline_update,
        // Не «Expires in», как на Главной: у истёкшей там стоит «Expired»
        label = stringResource(R.string.clod_sub_term),
        value = if (expired) {
            stringResource(R.string.clod_sub_expired)
        } else {
            expiryLeft(profile.expire, now) ?: stringResource(R.string.clod_sub_last_day)
        },
        note = if (expired) formatDate(profile.expire) else expiryDate(profile, now),
        tone = tone?.statusText(),
        progress = null,
        bar = null,
        extra = null,
        dimmed = false,
        modifier = modifier,
    )
}

@Composable
private fun Tile(
    icon: Int,
    label: String,
    value: String,
    note: String,
    tone: Color?,
    progress: Float?,
    bar: Brush?,
    extra: String?,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val glass = MaterialTheme.colorScheme.surface.copy(alpha = if (ClodTheme.extraColors.dark) 0.55f else 0.7f)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val lines = if (largeFont()) 2 else 1

    Column(
        modifier = modifier
            .clip(shape)
            .background(glass)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .alpha(if (dimmed) 0.55f else 1f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painter = painterResource(icon), contentDescription = null, tint = muted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = muted,
                maxLines = lines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(2.dp))
        // Слово вместо числа («меньше суток», «Истекла») крупным шрифтом в половину
        // карточки не помещается
        Text(
            text = bigValue(value, muted),
            style = if (value.any { it.isDigit() } || value == "∞") {
                MaterialTheme.typography.headlineSmall
            } else {
                MaterialTheme.typography.titleMedium
            },
            fontWeight = FontWeight.SemiBold,
            color = tone ?: MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = muted,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
        )
        if (progress != null && bar != null) {
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)),
            ) {
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0.03f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(bar),
                    )
                }
            }
        }
        if (extra != null) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_baseline_sync),
                    contentDescription = null,
                    tint = muted,
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = extra,
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    maxLines = lines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// «61,6 GiB» и «24 дн»: число крупно, единица мельче и приглушённо
private fun bigValue(value: String, unitColor: Color): AnnotatedString {
    val split = value.lastIndexOf(' ')

    if (split <= 0 || value.none { it.isDigit() }) return AnnotatedString(value)

    return buildAnnotatedString {
        append(value.substring(0, split))
        withStyle(SpanStyle(fontSize = 14.sp, color = unitColor)) {
            append(value.substring(split))
        }
    }
}

@Composable
private fun Alert(color: Color, icon: Int, title: String, text: String) {
    val shape = RoundedCornerShape(14.dp)

    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color.statusContainer(MaterialTheme.colorScheme.surface))
            .border(1.dp, color.copy(alpha = 0.3f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(painter = painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = color.statusText())
            Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CardActions(
    item: SubscriptionItem,
    status: SubscriptionState,
    reason: NoServersReason?,
    stale: Boolean,
    updating: Boolean,
    colors: AccentColors,
    dimmed: Boolean,
    onAction: (MainAction) -> Unit,
) {
    val panel = item.panel
    val portal = panel?.portalUrl.orEmpty()
    val support = panel?.supportUrl.orEmpty()
    // Кнопки провайдера — только когда с подпиской беда: на здоровой карточке они шум
    val trouble = reason != null || status in TROUBLE

    val actions = buildList<Pair<String, () -> Unit>> {
        if (stale && item.updatable) add(stringResource(R.string.update) to { onAction(MainAction.UpdateProfile(item.profile)) })
        if (reason == NoServersReason.DeviceNotIdentified) {
            add(stringResource(R.string.clod_open_settings) to { onAction(MainAction.OpenAppSettings) })
        }
        if (trouble) {
            // Лимит устройств решает поддержка, остальное — личный кабинет
            val links = listOf(R.string.clod_portal to portal, R.string.clod_support to support)
                .let { if (reason == NoServersReason.DeviceLimit) it.reversed() else it }
                .filter { it.second.isNotBlank() }

            links.forEach { (label, url) -> add(stringResource(label) to { onAction(MainAction.OpenUrl(url)) }) }
        }
    }.take(2)

    if (actions.isEmpty()) return

    val primary = when {
        stale -> ClodTheme.extraColors.statusConnecting to MaterialTheme.colorScheme.surface
        dimmed -> MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.onError
        else -> colors.main to colors.content
    }

    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEachIndexed { index, (label, action) ->
            if (index == 0) {
                Button(
                    onClick = action,
                    enabled = !(stale && updating && index == 0),
                    colors = ButtonDefaults.buttonColors(containerColor = primary.first, contentColor = primary.second),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                FilledTonalButton(onClick = action) {
                    Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val TROUBLE = setOf(
    SubscriptionState.LowTraffic,
    SubscriptionState.Expiring,
    SubscriptionState.Exhausted,
    SubscriptionState.Expired,
)

@Composable
internal fun trafficText(profile: Profile, used: Long): String? = when (val limit = profile.trafficLimit()) {
    is TrafficLimit.Limited -> used.toBytesString() + " / " + limit.total.toBytesString()
    TrafficLimit.Unlimited -> used.toBytesString() + " · " + stringResource(R.string.clod_sub_unlimited)
    TrafficLimit.Unknown -> if (used > 0) used.toBytesString() else null
}

@Composable
private fun GroupPicker(
    current: String?,
    known: List<String>,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    var fresh by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.clod_group_move)) },
        confirmButton = {
            TextButton(
                onClick = { onPick(fresh) },
                enabled = fresh.isNotBlank(),
            ) {
                Text(stringResource(R.string.clod_group_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
        text = {
            Column(Modifier.selectableGroup()) {
                RadioOption(
                    label = stringResource(R.string.clod_group_none),
                    selected = current == null,
                    onClick = { onPick(null) },
                )
                known.forEach { group ->
                    RadioOption(
                        label = group,
                        selected = group == current,
                        onClick = { onPick(group) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = fresh,
                    onValueChange = { fresh = it },
                    label = { Text(stringResource(R.string.clod_group_new)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

@Composable
internal fun StatusBadge(text: String, color: Color, on: Color) {
    Pill(
        container = color.statusContainer(on),
        contentColor = color.statusText(),
        horizontal = 8.dp,
        vertical = 3.dp,
        fontWeight = FontWeight.Medium,
    ) {
        Text(text)
    }
}

@Composable
private fun EmptySubscriptions(onAction: (MainAction) -> Unit) {
    EmptyState(
        title = stringResource(R.string.clod_no_subscriptions),
        hint = stringResource(R.string.clod_no_subscriptions_hint),
    ) {
        Button(onClick = { onAction(MainAction.NewProfile) }) {
            Icon(
                painter = painterResource(R.drawable.ic_baseline_add),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.clod_sub_add))
        }
    }
}

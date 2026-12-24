package com.github.kr328.clash.design.compose.screen

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.common.compat.isTelevision
import com.github.kr328.clash.common.log.Log
import com.github.kr328.clash.core.model.Proxy
import com.github.kr328.clash.core.model.TunnelState
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.util.GroupLabel
import com.github.kr328.clash.design.util.bidiIsolated
import com.github.kr328.clash.design.util.compactChipText
import com.github.kr328.clash.design.util.groupLabel
import com.github.kr328.clash.design.util.measuringMinutes
import com.github.kr328.clash.design.compose.component.NoServersCard
import com.github.kr328.clash.design.compose.component.ProxyRow
import com.github.kr328.clash.design.compose.component.chipStripScroll
import com.github.kr328.clash.design.compose.component.PullToRefresh
import com.github.kr328.clash.design.compose.component.pingBounds
import com.github.kr328.clash.design.compose.component.noServersReason
import com.github.kr328.clash.design.compose.component.GroupIcon
import com.github.kr328.clash.design.compose.component.RouteRow
import com.github.kr328.clash.design.compose.component.SelectorRow
import com.github.kr328.clash.design.compose.component.ToolbarSpinner
import com.github.kr328.clash.design.compose.component.rememberGroupIcon
import com.github.kr328.clash.design.compose.component.requestFocusAfterFrame
import com.github.kr328.clash.design.model.BUILTIN_OUTBOUNDS
import com.github.kr328.clash.design.model.HomeRoute
import com.github.kr328.clash.design.model.RowSight
import com.github.kr328.clash.design.model.homeRoute
import com.github.kr328.clash.design.model.mainGroupOf
import com.github.kr328.clash.design.model.proxySubtitle
import com.github.kr328.clash.design.model.rowSight
import com.github.kr328.clash.design.model.serverCardShown
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun ServersTab(
    state: ServersState,
    active: SubscriptionItem?,
    onAction: (MainAction) -> Unit,
    loaded: Boolean,
    mode: TunnelState.Mode,
    @StringRes routeLabel: Int,
) {
    // Решение о карточке выбранного сервера переживает смену группы, поворот и уход с
    // вкладки: до первой раскладки нового списка карточка остаётся как была, а не
    // появляется рывком. Настройку выключили — прежнее решение больше не верно
    var cardShown by rememberSaveable(state.currentCard) { mutableStateOf<Boolean?>(null) }

    val noServers = active?.let { noServersReason(it.profile, it.panel, it.panelNow()) }

    val descriptions = active?.panel?.descriptions.orEmpty()
    val protocols = active?.panel?.protocols.orEmpty()
    // Подпись протокола прячет подписка, чьи серверы показаны (clod-hide-badges)
    val hideBadges = active?.panel?.hideBadges == true
    val mobileOnly = active?.panel?.mobileOnly.orEmpty().toSet()

    val testable = state.groups.isNotEmpty() && !state.readOnly && noServers == null

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.clod_tab_servers),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                // Серверы — без вложенных групп и встроенных DIRECT/REJECT
                val count = state.groups.getOrNull(state.selected)?.proxies.orEmpty().count { proxy ->
                    !proxy.isGroup && proxy.name !in BUILTIN_OUTBOUNDS && state.groups.none { it.name == proxy.name }
                }

                if (state.testing && state.measuring > 0) {
                    Text(
                        text = if (state.measured > 0) {
                            stringResource(R.string.clod_delays_measured, state.measured, state.measuring)
                        } else {
                            pluralStringResource(
                                R.plurals.clod_delays_measuring,
                                state.measuring,
                                state.measuring,
                                measuringMinutes(state.measuring),
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (count > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.clod_nodes_count, count, count),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // Во время замера кнопка остаётся на месте (крутилка внутри неё) и
            // держит фокус: на ТВ пульт иначе теряет его
            IconButton(
                onClick = { if (!state.testing) onAction(MainAction.TestDelays) },
                enabled = testable,
            ) {
                if (state.testing) {
                    ToolbarSpinner(size = 24.dp)
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_flash_on),
                        contentDescription = stringResource(R.string.clod_test_delays),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (noServers != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                NoServersCard(
                    reason = noServers,
                    panel = active.panel,
                    profile = active.profile,
                    onOpenUrl = { onAction(MainAction.OpenUrl(it)) },
                    onOpenSettings = { onAction(MainAction.OpenAppSettings) },
                )
            }

            return@Column
        }

        if (state.groups.isEmpty()) {
            if (loaded) {
                EmptyServers(
                    when {
                        state.failed -> R.string.clod_no_servers_query_failed
                        active != null -> R.string.clod_no_servers_in_subscription
                        else -> R.string.clod_no_servers_hint
                    },
                )
            } else {
                Waiting()
            }
            return@Column
        }

        GroupSelector(state = state, onAction = onAction)

        if (state.offline) {
            Text(
                text = stringResource(
                    when {
                        state.readOnly -> R.string.clod_servers_direct
                        state.loading -> R.string.clod_servers_loading
                        else -> R.string.clod_servers_offline
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )
        }

        val group = state.groups.getOrNull(state.selected)
        if (group?.allHidden == true) {
            Text(
                text = stringResource(R.string.clod_servers_mobile_only),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            )
            return@Column
        }
        if (group == null || group.proxies.isEmpty()) {
            if (group?.read == false) Waiting() else EmptyServers(R.string.clod_no_servers_in_group)
            return@Column
        }

        val proxies = remember(group.proxies, state.favorites) {
            if (state.favorites.isEmpty()) {
                group.proxies
            } else {
                group.proxies.sortedByDescending { it.name in state.favorites }
            }
        }

        key(state.selected) {
            val list = rememberLazyListState()
            // Одноимённые узлы подсвечены все — строк выбранного может быть несколько
            val chosen = remember(proxies, group.now) { proxies.indices.filter { proxies[it].name == group.now } }
            // Строка, куда уходит фокус пульта с карточки
            val rowFocus = remember { FocusRequester() }
            var focusRow by remember { mutableStateOf<Int?>(null) }

            if (state.currentCard) {
                ServerCard(
                    state = state,
                    group = group,
                    active = active,
                    mode = mode,
                    // «Подключено к» — только у главной группы, как на Главной
                    label = stringResource(
                        if (mainGroupOf(state.groups.map { it.name }, state.main) == group.name) {
                            routeLabel
                        } else {
                            R.string.clod_home_selected_server
                        },
                    ),
                    list = list,
                    chosen = chosen,
                    rowFocus = rowFocus,
                    onFocusRow = { focusRow = it },
                    shown = cardShown,
                    onShown = { cardShown = it },
                    onAction = onAction,
                )
            }

            PullToRefresh(
                enabled = testable && !state.testing,
                onRefresh = { onAction(MainAction.TestDelays) },
            ) {
                LazyColumn(
                    state = list,
                    modifier = Modifier
                        .fillMaxSize()
                        .selectableGroup(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Без ключа по имени: ядро допускает одноимённые узлы из разных провайдеров,
                    // а одинаковый ключ роняет список
                    itemsIndexed(items = proxies) { index, proxy ->
                        ProxyRow(
                            modifier = if (index == focusRow) Modifier.focusRequester(rowFocus) else Modifier,
                            title = proxy.title,
                            subtitle = proxySubtitle(
                                proxy,
                                descriptions[proxy.name],
                                protocols[proxy.name],
                                hideBadges,
                                // Заглушки панели в списке нет — и в подписи группы тоже
                                current = proxy.current.takeIf { it.isNotEmpty() && active?.panel?.hides(it) != true }
                                    ?.let { stringResource(R.string.clod_proxy_now, proxy.currentTitle.ifEmpty { it }.bidiIsolated()) },
                            ),
                            delay = proxy.delay,
                            checking = (group.name to proxy.name) in state.checking,
                            onCheckDelay = {
                                if (!state.testing) onAction(MainAction.TestDelay(group.name, proxy.name))
                            }.takeIf { testable && proxy.hasDelay(state.offline) },
                            marksOnly = active?.panel?.disablePing == true,
                            pingBounds = active?.panel.pingBounds(),
                            selected = proxy.name == group.now,
                            pinned = proxy.name == group.pinned,
                            favorite = proxy.name in state.favorites,
                            // Повторное нажатие на закреплённый узел возвращает автовыбор
                            onClick = {
                                onAction(MainAction.SelectProxy(if (proxy.name == group.pinned) "" else proxy.name))
                            },
                            onToggleFavorite = { onAction(MainAction.ToggleFavorite(proxy.name)) },
                            freeze = proxy.name in state.freeze,
                            onFreezeClick = { onAction(MainAction.ShowFreeze) },
                            mobileOnly = proxy.name in mobileOnly,
                            group = proxy.isGroup,
                        )
                    }
                }
            }
        }
    }
}

// Без туннеля меряются только серверы: у встроенных и у группы, которая не стоит на
// сервере, задержки нет
internal fun Proxy.hasDelay(offline: Boolean): Boolean {
    val server = if (isGroup) current else name

    return !offline || (server.isNotEmpty() && server !in BUILTIN_OUTBOUNDS)
}

// Выбранный сервер группы над списком, пока его строку не видно; нажатие
// прокручивает список к ней
@Composable
private fun ServerCard(
    state: ServersState,
    group: ProxyGroupState,
    active: SubscriptionItem?,
    mode: TunnelState.Mode,
    label: String,
    list: LazyListState,
    chosen: List<Int>,
    rowFocus: FocusRequester,
    onFocusRow: (Int) -> Unit,
    // null — ни один список ещё не разложен
    shown: Boolean?,
    onShown: (Boolean) -> Unit,
    onAction: (MainAction) -> Unit,
) {
    val panel = active?.panel
    val hides: (String) -> Boolean = remember(panel) { { name -> panel?.hides(name) == true } }
    // Карточка ведёт к строке списка: без выбора в группе (балансировка), без строки
    // выбранного (заглушка панели) и в прямом режиме её нет
    val route = remember(mode, state.groups, group, state.readOnly, hides, chosen) {
        homeRoute(mode, state.groups, group.name, state.readOnly, hides)
            .takeIf { chosen.isNotEmpty() && it != HomeRoute.Direct && it != HomeRoute.None }
    }
    val latest by rememberUpdatedState(shown)

    // Самая видная из строк выбранного и насколько она видна; null — список не разложен
    fun seen(): Pair<Int?, RowSight>? {
        val info = list.layoutInfo

        if (info.totalItemsCount == 0) return null

        return chosen
            .map { index ->
                val row = info.visibleItemsInfo.firstOrNull { it.index == index }

                index to rowSight(row?.offset, row?.size ?: 0, info.viewportStartOffset, info.viewportEndOffset)
            }
            .minByOrNull { it.second }
            ?: (null to RowSight.None)
    }

    LaunchedEffect(list, chosen) {
        snapshotFlow { seen()?.second }
            .filterNotNull()
            .collect { sight -> onShown(serverCardShown(latest == true, sight)) }
    }

    // Самое первое решение — карточка выезжает, а не появляется сразу во всю высоту
    val undecided = remember { shown == null }

    if (shown == null) return

    val visible = shown && route != null
    val scope = rememberCoroutineScope()
    val icon = rememberGroupIcon(state.icons[group.name])
    val iconPainter = remember(icon) { icon?.let(::BitmapPainter) }
    // Карточка выезжает своей анимацией, а не через AnimatedVisibility: в том же кадре
    // список прокручивается на столько же, и строки под пальцем стоят на месте
    val reveal = remember { Animatable(if (visible && !undecided) 1f else 0f) }
    val present by remember { derivedStateOf { reveal.value > 0f } }
    // Высота карточки целиком и уложенная сейчас, с прошлой раскладки
    val full = remember { mutableIntStateOf(0) }
    val placed = remember { mutableIntStateOf(0) }
    // Список едет к строке по нажатию на карточку — компенсация увела бы его мимо;
    // landed — прокрутка, доехавшая до строки (не прерванная пальцем)
    var jump by remember { mutableStateOf<Job?>(null) }
    var landed by remember { mutableStateOf<Job?>(null) }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        // Карточка начала уезжать, пока список ехал к строке: доехавший список стоит как
        // есть до конца анимации, а прерванный пальцем снова держит строки под пальцем
        val started = jump?.takeIf { it.isActive }

        // Карточка с фокусом пульта или клавиатуры уходит — фокус переходит на видную
        // строку выбранного, а нет её на экране — на первую строку, видную целиком
        if (!visible && focused) {
            val info = list.layoutInfo
            val row = seen()?.takeIf { it.second != RowSight.None }?.first
                ?: info.visibleItemsInfo.firstOrNull { it.offset >= info.viewportStartOffset }?.index

            if (row != null) {
                onFocusRow(row)

                launch {
                    // Кадр — на то, чтобы строка получила отметку фокуса
                    withFrameNanos { }
                    rowFocus.requestFocusAfterFrame()
                        .onFailure { Log.w("Focus selected server: $it") }
                }
            }
        }

        reveal.animateTo(if (visible) 1f else 0f) {
            val delta = (full.intValue * value).roundToInt() - placed.intValue
            val follow = started == null || (!started.isActive && landed != started)

            // У самого верха списка карточка просто сдвигает строки: прокрутка спрятала бы первые
            if (follow && list.canScrollBackward) list.dispatchRawDelta(delta.toFloat())
        }
    }

    // Пока карточка уезжает, в ней последний путь, даже если его уже нет
    val last = remember { mutableStateOf(route) }
    SideEffect { if (route != null) last.value = route }

    val shownRoute = route ?: last.value ?: return
    if (!visible && !present) return

    RouteRow(
        route = shownRoute,
        label = label,
        leading = iconPainter ?: painterResource(R.drawable.ic_nav_servers),
        marksOnly = panel?.disablePing == true,
        pingBounds = panel.pingBounds(),
        freeze = state.freeze,
        onAction = onAction,
        onOpen = open@{
            val index = chosen.firstOrNull() ?: return@open
            if (!visible) return@open

            jump = scope.launch {
                list.animateScrollToItem(index)
                landed = coroutineContext[Job]
            }
        },
        onOpenLabel = stringResource(R.string.clod_current_server_show),
        modifier = Modifier
            .clipToBounds()
            .layout { measurable, constraints ->
                val card = measurable.measure(constraints.copy(minHeight = 0))
                val height = (card.height * reveal.value).roundToInt()

                full.intValue = card.height
                placed.intValue = height

                layout(card.width, height) { card.place(0, height - card.height) }
            }
            .graphicsLayer { alpha = reveal.value }
            .padding(start = 16.dp, end = 16.dp, top = 8.dp)
            .onFocusChanged { focused = it.hasFocus },
    )
}

@Composable
internal fun Waiting() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

// hint — почему пусто: нет подписки, в подписке нет групп или пуста группа
@Composable
private fun EmptyServers(@StringRes hint: Int) {
    EmptyState(title = stringResource(R.string.clod_no_servers), hint = stringResource(hint))
}

@Composable
internal fun EmptyState(title: String, hint: String, action: (@Composable () -> Unit)? = null) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (action != null) {
                Spacer(Modifier.height(24.dp))
                action()
            }
        }
    }
}

@Composable
private fun GroupSelector(state: ServersState, onAction: (MainAction) -> Unit) {
    val groups = state.groups

    if (groups.size < 2) return

    when {
        state.compactGroups -> FittingGroups(state = state, onAction = onAction)
        groups.size <= CHIP_GROUPS_LIMIT -> ChipGroups(state = state, onAction = onAction)
        else -> DropdownGroups(state = state, onAction = onAction)
    }
}

@Composable
private fun ChipGroups(state: ServersState, onAction: (MainAction) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .chipStripScroll(rememberScrollState())
            .padding(horizontal = CHIP_STRIP_PADDING, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
    ) {
        state.groups.forEachIndexed { index, group ->
            GroupChip(
                name = group.name,
                icon = state.icons[group.name],
                selected = index == state.selected,
                onClick = { onAction(MainAction.SelectGroup(index)) },
            )
        }
    }
}

@Composable
private fun GroupChip(name: String, icon: String?, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = name.bidiIsolated(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = icon?.let {
            { GroupIcon(url = it, size = 18.dp) }
        },
    )
}

// Все группы с названиями влезают в ширину — как обычные переключатели,
// иначе каждая сжимается до кружка или короткой плашки
@Composable
private fun FittingGroups(state: ServersState, onAction: (MainAction) -> Unit) {
    val names = state.groups.map { it.name }
    // Тот же экземпляр, пока имена те же: замер задержек меняет группы, а пробу не трогает
    val stableNames = remember(names) { names }

    SubcomposeLayout(modifier = Modifier.fillMaxWidth()) { constraints ->
        val needed = subcompose(FittingSlot.Probe) {
            FullNamesProbe(names = stableNames, icons = state.icons)
        }.sumOf { it.measure(Constraints()).width } + 2 * CHIP_STRIP_PADDING.roundToPx()

        val fits = needed <= constraints.maxWidth
        val placeables = subcompose(if (fits) FittingSlot.Full else FittingSlot.Compact) {
            if (fits) {
                ChipGroups(state = state, onAction = onAction)
            } else {
                CompactGroups(state = state, names = stableNames, onAction = onAction)
            }
        }.map { it.measure(constraints.copy(minHeight = 0)) }

        layout(constraints.maxWidth, placeables.maxOfOrNull { it.height } ?: 0) {
            placeables.forEach { it.place(0, 0) }
        }
    }
}

private enum class FittingSlot { Probe, Full, Compact }

@Composable
private fun FullNamesProbe(names: List<String>, icons: Map<String, String>) {
    Row(
        modifier = Modifier.clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
    ) {
        names.forEach { name -> GroupChip(name = name, icon = icons[name], selected = false, onClick = {}) }
    }
}

@Composable
private fun CompactGroups(state: ServersState, names: List<String>, onAction: (MainAction) -> Unit) {
    val scroll = rememberScrollState()
    // Место групп в строке от её начала (с учётом письма справа налево); другой
    // список групп — другие места, старые не годятся
    val spans = remember(names) { mutableStateMapOf<Int, IntRange>() }
    val edge = with(LocalDensity.current) { CHIP_STRIP_PADDING.roundToPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val television = LocalContext.current.let { remember(it) { it.isTelevision() } }
    var shown by remember(names) { mutableStateOf(false) }

    // Выбранная группа на виду: на вкладку приходят и с Главной. Только при
    // смене выбора — догрузка значков и фокус пульта строку не дёргают
    LaunchedEffect(names, state.selected) {
        // Место берётся после раскладки: выбранная группа только что раскрылась
        withFrameNanos { }

        if (state.selected !in names.indices) return@LaunchedEffect

        val span = snapshotFlow { spans[state.selected] }.filterNotNull().first()
        val target = when {
            span.first < scroll.value -> span.first
            span.last + 2 * edge > scroll.value + scroll.viewportSize -> span.last + 2 * edge - scroll.viewportSize
            else -> null
        }

        if (target != null) {
            if (shown) scroll.animateScrollTo(target) else scroll.scrollTo(target)
        }

        shown = true
    }

    // Значки грузятся здесь, а не в самих кружках: что у группы в кружке на деле —
    // значок или эмодзи, если значка нет или он не загрузился, — решает, видно ли название
    val labels = remember(names) { names.map(::groupLabel) }
    val bitmaps = names.map { name -> key(name) { rememberGroupIcon(state.icons[name]) } }
    val avatars = names.indices.map { i ->
        if (bitmaps[i] != null) "icon:${state.icons[names[i]]}" else labels[i].emoji?.let { "emoji:$it" }
    }
    // Одинаковый кружок у нескольких групп их не различает — у таких видно название
    val repeats = remember(avatars) { avatars.filterNotNull().groupingBy { it }.eachCount() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .chipStripScroll(scroll)
            .padding(horizontal = CHIP_STRIP_PADDING, vertical = 8.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        names.forEachIndexed { index, name ->
            CompactGroupChip(
                name = name,
                label = labels[index],
                bitmap = bitmaps[index],
                selected = index == state.selected,
                unique = (repeats[avatars[index]] ?: 0) < 2,
                tooltip = !television,
                onClick = { onAction(MainAction.SelectGroup(index)) },
                modifier = Modifier.onPlaced { placed ->
                    val x = placed.positionInParent().x.roundToInt()
                    val width = placed.size.width
                    val start = if (rtl) (placed.parentLayoutCoordinates?.size?.width ?: 0) - x - width else x
                    val span = start..start + width

                    if (spans[index] != span) spans[index] = span
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactGroupChip(
    name: String,
    label: GroupLabel,
    bitmap: ImageBitmap?,
    selected: Boolean,
    unique: Boolean,
    tooltip: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()

    // На ТВ название группы в фокусе видно и так, подсказка закрывала бы список
    val text = compactChipText(name, label, avatar = bitmap != null || label.emoji != null, unique, expanded = selected || focused)

    // Подсказка оборачивает группу своим узлом — место в строке меряет обёртка
    Box(modifier = modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text(name.bidiIsolated()) } },
            state = rememberTooltipState(),
            enableUserInput = tooltip,
        ) {
            // Нажатие по кружку и так ловится в 48 dp, а запас ширины раздвигал бы кружки
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                Surface(
                    selected = selected,
                    onClick = onClick,
                    modifier = Modifier.semantics {
                        role = Role.Tab
                        contentDescription = name
                    },
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    contentColor = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    interactionSource = interaction,
                ) {
                    CompactGroupContent(label = label, bitmap = bitmap, text = text, wide = selected || focused)
                }
            }
        }
    }
}

@Composable
private fun CompactGroupContent(label: GroupLabel, bitmap: ImageBitmap?, text: String?, wide: Boolean) {
    val avatar = bitmap != null || label.emoji != null
    // Эмодзи — картинка в кружке: крупный шрифт системы его не раздувает
    val emojiSize = with(LocalDensity.current) { 20.dp.toSp() }

    Row(
        modifier = Modifier
            .heightIn(min = CHIP_HEIGHT)
            .then(if (text == null) Modifier.size(CHIP_HEIGHT) else Modifier)
            .padding(start = if (avatar) 6.dp else 14.dp, end = if (text == null) 6.dp else 14.dp)
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape),
            )
        } else if (label.emoji != null) {
            Text(text = label.emoji, fontSize = emojiSize, lineHeight = emojiSize)
        }
        if (text != null) {
            Text(
                text = text.bidiIsolated(),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = if (wide) 180.dp else 110.dp),
            )
        }
    }
}

@Composable
private fun DropdownGroups(state: ServersState, onAction: (MainAction) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    val selected = state.groups.getOrNull(state.selected)

    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        val selectedIcon = rememberGroupIcon(selected?.name?.let { state.icons[it] })
        val selectedPainter = remember(selectedIcon) { selectedIcon?.let(::BitmapPainter) }

        SelectorRow(
            label = stringResource(
                R.string.clod_group_index,
                state.selected + 1,
                state.groups.size,
            ),
            value = selected?.name.orEmpty().bidiIsolated(),
            onClick = { expanded = true },
            leading = selectedPainter ?: painterResource(R.drawable.ic_nav_servers),
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            state.groups.forEachIndexed { index, group ->
                DropdownMenuItem(
                    modifier = Modifier.semantics { this.selected = index == state.selected },
                    text = {
                        Text(
                            text = group.name.bidiIsolated(),
                            fontWeight = if (index == state.selected) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Normal
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = state.icons[group.name]?.let { icon ->
                        { GroupIcon(url = icon, size = 20.dp) }
                    },
                    onClick = {
                        expanded = false

                        onAction(MainAction.SelectGroup(index))
                    },
                )
            }
        }
    }
}

private const val CHIP_GROUPS_LIMIT = 3

private val CHIP_GAP = 8.dp

private val CHIP_HEIGHT = 40.dp

private val CHIP_STRIP_PADDING = 16.dp

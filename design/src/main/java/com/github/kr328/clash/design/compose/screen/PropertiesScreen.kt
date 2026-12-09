package com.github.kr328.clash.design.compose.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.component.ActionRow
import com.github.kr328.clash.design.compose.component.ActivityScaffold
import com.github.kr328.clash.design.compose.component.ConfirmDialog
import com.github.kr328.clash.design.compose.component.InfoCard
import com.github.kr328.clash.design.compose.component.NoticeHost
import com.github.kr328.clash.design.compose.component.NoticeState
import com.github.kr328.clash.design.compose.component.ProgressBar
import com.github.kr328.clash.design.compose.component.ToolbarSpinner
import com.github.kr328.clash.design.util.ValidatorAutoUpdateInterval
import com.github.kr328.clash.design.util.ValidatorHttpUrl
import com.github.kr328.clash.service.model.Profile
import com.github.kr328.clash.service.util.UpdateSchedule
import java.util.concurrent.TimeUnit

@Immutable
data class FetchProgress(
    val text: String,
    val progress: Float = -1f,
    // Шаг защищённого канала над ходом загрузки; пусто — канал не проверяется.
    val stage: String = "",
)

@Immutable
data class PropertiesState(
    val name: String = "",
    val nameShown: String = "",
    val url: String = "",
    val intervalMinutes: String = "",
    val intervalManual: Boolean = false,
    val type: Profile.Type = Profile.Type.Url,
    val secure: Boolean = false,
    // Канал включается и выключается только у добавленной подписки по ссылке:
    // новая сама сначала пробует канал при сохранении.
    val secureEditable: Boolean = false,
    // Отпечаток ключа прослойки: по нему сверяют, что отвечала та самая прослойка.
    val chanKey: String = "",
    val confirmingSecureOff: Boolean = false,
    val processing: FetchProgress? = null,
    val confirmingExit: Boolean = false,
) {
    val urlEditable: Boolean
        get() = type == Profile.Type.Url

    val intervalEditable: Boolean
        get() = type != Profile.Type.File
}

fun isValidSource(type: Profile.Type, source: String): Boolean = when (type) {
    Profile.Type.Url -> ValidatorHttpUrl(source)
    Profile.Type.External -> source.isNotBlank()
    Profile.Type.File -> true
}

val Profile.nameField: String
    get() = if (nameManual) name else ""

fun Profile.withNameField(field: String): Profile {
    val own = field.trim()

    return copy(name = own.ifEmpty { name }, nameManual = own.isNotEmpty())
}

val MIN_INTERVAL_MINUTES: Long = TimeUnit.MILLISECONDS.toMinutes(UpdateSchedule.MIN_INTERVAL)

sealed interface PropertiesAction {
    data object Back : PropertiesAction
    data object Commit : PropertiesAction
    data object BrowseFiles : PropertiesAction
    data class NameChanged(val value: String) : PropertiesAction
    data class UrlChanged(val value: String) : PropertiesAction
    data class IntervalChanged(val value: String) : PropertiesAction
    data object IntervalFromPanel : PropertiesAction
    data object ConfirmExit : PropertiesAction
    data object CancelExit : PropertiesAction
    data class SecureChanged(val on: Boolean) : PropertiesAction
    data object ConfirmSecureOff : PropertiesAction
    data object CancelSecureOff : PropertiesAction
}

private val LOW_WINDOW_HEIGHT = 600.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PropertiesScreen(
    state: PropertiesState,
    onAction: (PropertiesAction) -> Unit,
    modifier: Modifier = Modifier,
    notices: NoticeState? = null,
) {
    val processing = state.processing != null

    ActivityScaffold(
        title = stringResource(R.string.properties),
        onBack = { onAction(PropertiesAction.Back) },
        modifier = modifier,
        actions = {
            if (processing) {
                ToolbarSpinner(modifier = Modifier.padding(horizontal = 14.dp))
            } else {
                FilledTonalIconButton(
                    onClick = { onAction(PropertiesAction.Commit) },
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_baseline_save),
                        contentDescription = stringResource(R.string.save),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
        bottomBar = {
            // В низком альбомном окне клавиатура и так оставляет полям мало места — там сохраняет значок в шапке
            val window = LocalWindowInfo.current.containerSize
            val low = window.width > window.height &&
                with(LocalDensity.current) { window.height.toDp() } < LOW_WINDOW_HEIGHT

            Box(
                modifier = Modifier.windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.displayCutout)
                        .union(WindowInsets.ime)
                        .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                ),
            ) {
                AnimatedVisibility(visible = !(low && WindowInsets.isImeVisible)) {
                    Button(
                        onClick = { onAction(PropertiesAction.Commit) },
                        enabled = !processing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                            .heightIn(min = 52.dp),
                    ) {
                        Text(stringResource(R.string.save))
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                    Tip(type = state.type)

                    Spacer(Modifier.height(16.dp))

                    OutlinedTextField(
                        value = state.name,
                        onValueChange = { onAction(PropertiesAction.NameChanged(it)) },
                        label = { Text(stringResource(R.string.name)) },
                        placeholder = { Text(state.nameShown) },
                        singleLine = true,
                        enabled = !processing,
                        supportingText = if (state.name.isBlank()) {
                            { Text(stringResource(R.string.clod_name_empty_shows, state.nameShown)) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(12.dp))

                    val urlBroken = state.url.isNotBlank() && !isValidSource(state.type, state.url)

                    OutlinedTextField(
                        value = state.url,
                        onValueChange = { onAction(PropertiesAction.UrlChanged(it)) },
                        label = {
                            Text(stringResource(if (state.type == Profile.Type.Url) R.string.clod_sub_url_label else R.string.url))
                        },
                        placeholder = if (state.urlEditable) {
                            { Text(stringResource(R.string.accept_http_content)) }
                        } else {
                            null
                        },
                        singleLine = true,
                        enabled = state.urlEditable && !processing,
                        isError = urlBroken,
                        supportingText = if (urlBroken) {
                            { Text(stringResource(R.string.accept_http_content)) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Spacer(Modifier.height(12.dp))

                    val intervalBroken = !ValidatorAutoUpdateInterval(state.intervalMinutes)

                    OutlinedTextField(
                        value = state.intervalMinutes,
                        onValueChange = { onAction(PropertiesAction.IntervalChanged(it)) },
                        label = { Text(stringResource(R.string.auto_update)) },
                        placeholder = { Text(stringResource(R.string.disabled)) },
                        singleLine = true,
                        enabled = state.intervalEditable && !processing,
                        isError = intervalBroken,
                        supportingText = {
                            Text(
                                when {
                                    intervalBroken -> stringResource(R.string.at_least_15_minutes)
                                    state.intervalEditable && !state.intervalManual ->
                                        stringResource(R.string.clod_interval_by_panel)
                                    else -> stringResource(R.string.auto_update_minutes)
                                },
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    if (state.intervalEditable && state.intervalManual) {
                        TextButton(
                            onClick = { onAction(PropertiesAction.IntervalFromPanel) },
                            enabled = !processing,
                        ) {
                            Text(stringResource(R.string.clod_interval_from_panel))
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }

                if (state.secureEditable) {
                    SecureChannelRow(
                        on = state.secure,
                        chanKey = state.chanKey,
                        enabled = !processing,
                        onChange = { onAction(PropertiesAction.SecureChanged(it)) },
                    )
                }

                ActionRow(
                    title = stringResource(R.string.browse_files),
                    subtitle = stringResource(R.string.browse_configuration_providers),
                    icon = painterResource(R.drawable.ic_outline_folder),
                    onClick = { onAction(PropertiesAction.BrowseFiles) },
                )

                Spacer(Modifier.height(24.dp))
            }

            if (notices != null) {
                NoticeHost(
                    state = notices,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    state.processing?.let { ProgressDialog(it) }

    if (state.confirmingSecureOff) {
        ConfirmDialog(
            title = stringResource(R.string.clod_secure_off_title),
            text = stringResource(R.string.clod_secure_off_body),
            confirm = stringResource(R.string.clod_secure_off_confirm),
            onConfirm = { onAction(PropertiesAction.ConfirmSecureOff) },
            onDismiss = { onAction(PropertiesAction.CancelSecureOff) },
        )
    }

    if (state.confirmingExit) {
        ConfirmDialog(
            title = stringResource(R.string.exit_without_save),
            text = stringResource(R.string.exit_without_save_warning),
            confirm = stringResource(R.string.clod_exit_discard),
            onConfirm = { onAction(PropertiesAction.ConfirmExit) },
            onDismiss = { onAction(PropertiesAction.CancelExit) },
        )
    }
}

@Composable
private fun SecureChannelRow(on: Boolean, chanKey: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = on, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.clod_secure_channel),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(if (on) R.string.clod_secure_channel_on else R.string.clod_secure_channel_off),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Канал путают с HTTPS: нужна поддержка провайдера
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.clod_secure_channel_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (on && chanKey.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.clod_secure_channel_key, chanKey),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = on, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun Tip(type: Profile.Type) {
    InfoCard(
        title = stringResource(
            R.string.clod_properties_type,
            stringResource(
                when (type) {
                    Profile.Type.Url -> R.string.clod_profile_type_url
                    Profile.Type.External -> R.string.clod_profile_type_external
                    Profile.Type.File -> R.string.clod_profile_type_file
                },
            ),
        ),
        text = stringResource(
            when (type) {
                Profile.Type.Url -> R.string.clod_properties_tip
                Profile.Type.External -> R.string.clod_properties_tip_source
                Profile.Type.File -> R.string.clod_properties_tip_file
            },
        ),
    )
}

@Composable
private fun ProgressDialog(progress: FetchProgress) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.clod_saving)) },
        text = {
            Column {
                if (progress.stage.isNotBlank()) {
                    Text(
                        text = progress.stage,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = progress.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                ProgressBar(progress.progress.takeIf { it >= 0f }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = {},
    )
}

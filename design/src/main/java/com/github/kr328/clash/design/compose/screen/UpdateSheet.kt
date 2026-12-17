package com.github.kr328.clash.design.compose.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.core.util.toBytesString
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.component.ReleaseNotes
import com.github.kr328.clash.design.compose.component.ProgressBar

@Immutable
data class UpdateState(
    val version: String,
    val sizeBytes: Long = 0,
    val notes: String = "",
    val downloading: Boolean = false,
    val progress: Float = 0f,
)

@Composable
fun UpdateDialog(
    state: UpdateState,
    onAction: (MainAction) -> Unit,
) {
    var help by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!state.downloading) onAction(MainAction.UpdateLater) },
        title = {
            Text(
                text = stringResource(R.string.clod_update_available, state.version.take(32)),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (state.sizeBytes > 0) {
                        Text(
                            text = state.sizeBytes.toBytesString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    if (state.downloading) {
                        Text(
                            text = stringResource(R.string.clod_update_downloading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        ProgressBar(state.progress.takeIf { it >= 0f }, Modifier.fillMaxWidth())
                    } else if (state.notes.isNotBlank()) {
                        ReleaseNotes(state.notes)
                    }
                }

                // Под списком, а не в нём: длинный список её не прячет
                if (!state.downloading) {
                    Spacer(Modifier.height(12.dp))
                    InstallHelpCard(onClick = { help = true })
                }
            }
        },
        confirmButton = {
            if (!state.downloading) {
                TextButton(onClick = { onAction(MainAction.UpdateNow) }) {
                    Text(stringResource(R.string.clod_update_install))
                }
            }
        },
        dismissButton = {
            if (state.downloading) {
                TextButton(onClick = { onAction(MainAction.UpdateCancel) }) {
                    Text(stringResource(R.string.cancel))
                }
            } else {
                Row {
                    TextButton(onClick = { onAction(MainAction.UpdateSkip) }) {
                        Text(stringResource(R.string.clod_update_skip))
                    }
                    TextButton(onClick = { onAction(MainAction.UpdateLater) }) {
                        Text(stringResource(R.string.clod_update_later))
                    }
                }
            }
        },
    )

    if (help) InstallHelpSheet(onDismiss = { help = false })
}

package com.github.kr328.clash.design.compose.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.kr328.clash.design.R
import com.github.kr328.clash.design.compose.component.DetailDialog

enum class AddProfileStep {
    Input,
    Fetching,
}

@Immutable
data class AddProfileState(
    val url: String = "",
    val step: AddProfileStep = AddProfileStep.Input,
    val progressText: String = "",
    val progress: Float = 0f,
    val error: String? = null,
    // Служебная подробность ошибки — за кнопкой «Детали», как у плашек
    val errorDetail: String? = null,
    // Что сейчас с защищённым каналом: проверка, повтор, обычный путь.
    val stageText: String = "",
)

sealed interface AddProfileAction {
    data class UrlChanged(val url: String) : AddProfileAction
    data object Submit : AddProfileAction
    data object Paste : AddProfileAction
    data object OtherWays : AddProfileAction
}

@Composable
fun AddProfileScreen(
    state: AddProfileState,
    onAction: (AddProfileAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(20.dp),
    ) {
        Text(
            text = stringResource(R.string.clod_sub_add),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(20.dp))

        when (state.step) {
            AddProfileStep.Input -> InputStep(state, onAction)
            AddProfileStep.Fetching -> FetchingStep(state)
        }
    }
}

@Composable
private fun InputStep(state: AddProfileState, onAction: (AddProfileAction) -> Unit) {
    OutlinedTextField(
        value = state.url,
        onValueChange = { onAction(AddProfileAction.UrlChanged(it)) },
        label = { Text(stringResource(R.string.clod_sub_url_label)) },
        trailingIcon = {
            IconButton(onClick = { onAction(AddProfileAction.Paste) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_baseline_content_paste),
                    contentDescription = stringResource(R.string.clod_sub_paste),
                )
            }
        },
        singleLine = true,
        isError = state.error != null,
        // Кнопка вставки не краснеет вместе с полем: ошибка не в ней
        colors = OutlinedTextFieldDefaults.colors(
            errorTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        supportingText = state.error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = {
                if (state.url.isBlank()) defaultKeyboardAction(ImeAction.Done) else onAction(AddProfileAction.Submit)
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    state.errorDetail?.let { detail ->
        var open by rememberSaveable { mutableStateOf(false) }

        TextButton(onClick = { open = true }) {
            Text(stringResource(R.string.detail))
        }

        if (open) {
            DetailDialog(title = R.string.error, text = detail, onDismiss = { open = false })
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.clod_sub_url_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(24.dp))
    Button(
        onClick = { onAction(AddProfileAction.Submit) },
        enabled = state.url.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.clod_sub_add))
    }
    Spacer(Modifier.height(8.dp))
    TextButton(
        onClick = { onAction(AddProfileAction.OtherWays) },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(R.string.clod_sub_other_ways))
    }
}

@Composable
private fun FetchingStep(state: AddProfileState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(modifier = Modifier.size(40.dp), strokeWidth = 3.dp)
            Spacer(Modifier.height(20.dp))
            if (state.stageText.isNotBlank()) {
                Text(
                    text = state.stageText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(
                text = state.progressText.ifBlank { stringResource(R.string.clod_sub_fetching) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (state.progress > 0f) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}


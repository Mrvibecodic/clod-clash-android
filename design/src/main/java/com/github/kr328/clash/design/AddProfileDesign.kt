package com.github.kr328.clash.design

import android.content.Context
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.kr328.clash.core.model.FetchStatus
import com.github.kr328.clash.design.compose.screen.AddProfileAction
import com.github.kr328.clash.design.compose.screen.AddProfileScreen
import com.github.kr328.clash.design.compose.screen.AddProfileState
import com.github.kr328.clash.design.compose.screen.AddProfileStep
import com.github.kr328.clash.design.model.ChannelStage
import com.github.kr328.clash.design.model.text
import com.github.kr328.clash.design.ui.ToastDuration
import com.github.kr328.clash.design.util.clipboardText
import com.github.kr328.clash.design.util.firstLineOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AddProfileDesign(
    context: Context,
    initialUrl: String = "",
    initialError: String? = null,
    initialErrorDetail: String? = null,
) : Design<AddProfileDesign.Request>(context) {
    sealed interface Request {
        data class Submit(val url: String) : Request
        data object OtherWays : Request
    }

    private var state by mutableStateOf(
        AddProfileState(url = initialUrl, error = initialError, errorDetail = initialErrorDetail),
    )

    val url: String
        get() = state.url

    val error: String?
        get() = state.error

    val errorDetail: String?
        get() = state.errorDetail

    override val root: View = composeRoot {
        AddProfileScreen(state = state, onAction = ::onAction)
    }

    private fun onAction(action: AddProfileAction) {
        when (action) {
            is AddProfileAction.UrlChanged -> state = state.copy(url = action.url, error = null, errorDetail = null)
            AddProfileAction.Submit -> requests.trySend(Request.Submit(state.url))
            AddProfileAction.OtherWays -> requests.trySend(Request.OtherWays)
            AddProfileAction.Paste -> {
                val link = firstLineOf(context.clipboardText())

                if (link == null) {
                    launch { showToast(R.string.clod_clipboard_empty, ToastDuration.Short) }
                } else {
                    state = state.copy(url = link, error = null, errorDetail = null)
                }
            }
        }
    }

    // Шаг защищённого канала: строка над ходом загрузки, чтобы было видно,
    // что сейчас происходит — проверка канала, повтор или обычный путь.
    suspend fun setStage(stage: ChannelStage?) {
        val text = stage?.text(context).orEmpty()

        withContext(Dispatchers.Main) {
            state = state.copy(step = AddProfileStep.Fetching, stageText = text)
        }
    }

    suspend fun setFetching() {
        withContext(Dispatchers.Main) {
            state = state.copy(step = AddProfileStep.Fetching, progressText = "", progress = 0f)
        }
    }

    suspend fun setProgress(status: FetchStatus) {
        val text = status.text(context) ?: return

        val progress = if (status.max > 0) status.progress.toFloat() / status.max else 0f

        withContext(Dispatchers.Main) {
            state = state.copy(step = AddProfileStep.Fetching, progressText = text, progress = progress)
        }
    }

    suspend fun setError(message: String, detail: String? = null) {
        withContext(Dispatchers.Main) {
            state = state.copy(step = AddProfileStep.Input, error = message, errorDetail = detail, stageText = "")
        }
    }
}

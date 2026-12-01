package org.zotero.android.screens.librarychat

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.zotero.android.architecture.BaseViewModel2
import org.zotero.android.architecture.Defaults
import org.zotero.android.architecture.ScreenArguments
import org.zotero.android.architecture.ViewEffect
import org.zotero.android.architecture.ViewState
import javax.inject.Inject

@HiltViewModel
internal class LibraryChatViewModel @Inject constructor(
    private val defaults: Defaults,
    private val client: LibraryChatClient,
) : BaseViewModel2<LibraryChatViewState, LibraryChatViewEffect>(LibraryChatViewState()) {

    private var chatContext: LibraryChatContext? = ScreenArguments.libraryChatContext
    private val history = ArrayList<LibraryChatTurn>()

    fun init() = initOnce {
        updateState { copy(configured = defaults.isLibraryChatConfigured()) }
    }

    fun bindContext(context: LibraryChatContext?) {
        chatContext = context
        updateState { copy(configured = defaults.isLibraryChatConfigured()) }
    }

    fun onDraftChange(value: String) {
        updateState { copy(draft = value) }
    }

    fun send() {
        val draft = viewState.draft.trim()
        if (draft.isEmpty() || viewState.sending) {
            return
        }
        if (!defaults.isLibraryChatConfigured()) {
            updateState { copy(configured = false, error = null) }
            return
        }
        history.add(LibraryChatTurn(role = "user", content = draft))
        updateState {
            copy(
                draft = "",
                sending = true,
                error = null,
                messages = history.map { it.toUi() },
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    client.reply(
                        baseUrl = defaults.getLibraryChatBaseUrl(),
                        apiKey = defaults.getLibraryChatApiKey(),
                        model = defaults.getLibraryChatModel(),
                        history = history.toList(),
                        context = chatContext,
                    )
                }
            }
            result.onSuccess { answer ->
                history.add(LibraryChatTurn(role = "assistant", content = answer))
                updateState {
                    copy(sending = false, messages = history.map { it.toUi() })
                }
            }.onFailure { error ->
                history.removeAt(history.lastIndex)
                updateState {
                    copy(
                        sending = false,
                        draft = draft,
                        error = error.message ?: "请求失败",
                        messages = history.map { it.toUi() },
                    )
                }
            }
        }
    }

    private fun LibraryChatTurn.toUi(): LibraryChatUiMessage {
        return LibraryChatUiMessage(fromUser = role == "user", text = content)
    }
}

internal data class LibraryChatUiMessage(
    val fromUser: Boolean,
    val text: String,
)

internal data class LibraryChatViewState(
    val configured: Boolean = false,
    val draft: String = "",
    val sending: Boolean = false,
    val error: String? = null,
    val messages: List<LibraryChatUiMessage> = emptyList(),
) : ViewState

internal sealed class LibraryChatViewEffect : ViewEffect

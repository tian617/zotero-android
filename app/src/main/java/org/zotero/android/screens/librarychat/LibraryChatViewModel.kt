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
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
internal class LibraryChatViewModel @Inject constructor(
    private val defaults: Defaults,
    private val client: LibraryChatClient,
    private val sessionsStore: LibraryChatSessionStore,
) : BaseViewModel2<LibraryChatViewState, LibraryChatViewEffect>(LibraryChatViewState()) {

    private var chatContext: LibraryChatContext? = ScreenArguments.libraryChatContext
    private val history = ArrayList<LibraryChatTurn>()
    private var sessions = emptyList<LibraryChatSession>()
    private var activeSessionId = UUID.randomUUID().toString()

    private var activeDocumentScope: String? = null

    fun init() = initOnce {
        updateState { copy(configured = defaults.isLibraryChatConfigured()) }
    }

    fun bindContext(context: LibraryChatContext?) {
        val scope = context.scopeKey()
        val previous = activeDocumentScope
        chatContext = context
        updateState { copy(configured = defaults.isLibraryChatConfigured()) }
        if (scope == previous) {
            return
        }
        if (previous != null) {
            persist(previous, activeSessionId, history.toList())
        }
        activeDocumentScope = scope
        restore(scope)
    }

    fun onDraftChange(value: String) {
        updateState { copy(draft = value) }
    }

    fun newChat() {
        if (viewState.sending) {
            return
        }
        persist()
        history.clear()
        activeSessionId = UUID.randomUUID().toString()
        updateState {
            copy(
                draft = "",
                error = null,
                showHistory = false,
                messages = emptyList(),
            )
        }
    }

    fun toggleHistory() {
        if (!viewState.showHistory) {
            persist()
        }
        updateState { copy(showHistory = !showHistory) }
    }

    fun openSession(id: String) {
        if (viewState.sending || id == activeSessionId) {
            updateState { copy(showHistory = false) }
            return
        }
        persist()
        val session = sessions.firstOrNull { it.id == id } ?: return
        activeSessionId = session.id
        history.clear()
        history.addAll(session.turns)
        updateState {
            copy(
                draft = "",
                error = null,
                showHistory = false,
                messages = history.map { it.toUi() },
            )
        }
    }

    fun send(page: LibraryChatPageContent? = null) {
        val draft = viewState.draft.trim()
        if (draft.isEmpty() || viewState.sending) {
            return
        }
        if (!defaults.isLibraryChatConfigured()) {
            updateState { copy(configured = false, error = null) }
            return
        }
        val attached = pageAttachment(page)
        history.add(
            LibraryChatTurn(
                role = "user",
                content = if (attached == null) draft else "$draft\n${attached.label}",
                modelContent = if (attached == null) draft else "$draft\n\n${attached.modelText}",
                imageDataUrl = page?.imageDataUrl,
            )
        )
        updateState {
            copy(
                draft = "",
                sending = true,
                error = null,
                messages = history.map { it.toUi() },
                showHistory = false,
            )
        }
        val sessionId = activeSessionId
        val documentScope = activeDocumentScope ?: chatContext.scopeKey()
        val requestHistory = history.toList()
        persist(documentScope, sessionId, requestHistory)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    client.reply(
                        baseUrl = defaults.getLibraryChatBaseUrl(),
                        apiKey = defaults.getLibraryChatApiKey(),
                        model = defaults.getLibraryChatModel(),
                        history = requestHistory,
                        context = chatContext,
                    )
                }
            }
            result.onSuccess { answer ->
                val answered = requestHistory + LibraryChatTurn(role = "assistant", content = answer)
                if (activeSessionId == sessionId) {
                    history.clear()
                    history.addAll(answered)
                    updateState {
                        copy(sending = false, messages = history.map { it.toUi() })
                    }
                } else {
                    updateState { copy(sending = false) }
                }
                persist(documentScope, sessionId, answered)
            }.onFailure { error ->
                val kept = requestHistory.dropLast(1)
                if (activeSessionId == sessionId) {
                    history.clear()
                    history.addAll(kept)
                    updateState {
                        copy(
                            sending = false,
                            draft = draft,
                            error = error.message ?: "请求失败",
                            messages = history.map { it.toUi() },
                        )
                    }
                } else {
                    updateState { copy(sending = false) }
                }
                persist(documentScope, sessionId, kept)
            }
        }
    }

    private fun restore(documentScope: String) {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { sessionsStore.load(documentScope) }
            if (documentScope != activeDocumentScope) {
                return@launch
            }
            sessions = loaded
            history.clear()
            val current = loaded.firstOrNull()
            if (current != null) {
                activeSessionId = current.id
                history.addAll(current.turns)
            } else {
                activeSessionId = UUID.randomUUID().toString()
            }
            updateState {
                copy(
                    draft = "",
                    error = null,
                    showHistory = false,
                    sessions = loaded.map { it.summary() },
                    messages = history.map { it.toUi() },
                )
            }
        }
    }

    private fun persist() {
        val scope = activeDocumentScope ?: return
        persist(scope, activeSessionId, history.toList())
    }

    private fun persist(documentScope: String, id: String, turns: List<LibraryChatTurn>) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                sessionsStore.upsert(documentScope, id, turns)
            }
            if (documentScope != activeDocumentScope) {
                return@launch
            }
            sessions = withContext(Dispatchers.IO) { sessionsStore.load(documentScope) }
            updateState { copy(sessions = saved) }
        }
    }

    private fun pageAttachment(page: LibraryChatPageContent?): PageAttachment? {
        if (page == null || page.pageNumber <= 0) {
            return null
        }
        val text = page.text?.trim().orEmpty()
        if (text.isNotEmpty()) {
            return PageAttachment(
                label = "（已附上第 ${page.pageNumber} 页文字）",
                modelText = "请根据当前第 ${page.pageNumber} 页的文字回答。\n\n$text",
            )
        }
        if (!page.imageDataUrl.isNullOrBlank()) {
            return PageAttachment(
                label = "（已附上第 ${page.pageNumber} 页截图）",
                modelText = "当前第 ${page.pageNumber} 页没有可用文字，附图是这一页的截图。请根据图片回答。",
            )
        }
        return PageAttachment(
            label = "（当前第 ${page.pageNumber} 页）",
            modelText = "问题针对当前第 ${page.pageNumber} 页。",
        )
    }

    private data class PageAttachment(
        val label: String,
        val modelText: String,
    )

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
    val showHistory: Boolean = false,
    val sessions: List<LibraryChatSessionSummary> = emptyList(),
    val messages: List<LibraryChatUiMessage> = emptyList(),
) : ViewState

private fun LibraryChatContext?.scopeKey(): String {
    return this?.documentScope() ?: "none|library"
}

private fun LibraryChatSession.summary(): LibraryChatSessionSummary {
    return LibraryChatSessionSummary(id = id, title = title, updatedAt = updatedAt)
}

internal sealed class LibraryChatViewEffect : ViewEffect

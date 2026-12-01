package org.zotero.android.screens.settings.librarychat

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.zotero.android.architecture.BaseViewModel2
import org.zotero.android.architecture.Defaults
import org.zotero.android.architecture.ViewEffect
import org.zotero.android.architecture.ViewState
import org.zotero.android.screens.librarychat.LibraryChatClient
import javax.inject.Inject

@HiltViewModel
internal class SettingsLibraryChatViewModel @Inject constructor(
    private val defaults: Defaults,
    private val client: LibraryChatClient,
) : BaseViewModel2<SettingsLibraryChatViewState, SettingsLibraryChatViewEffect>(
    SettingsLibraryChatViewState(
        baseUrl = defaults.getLibraryChatBaseUrl(),
        apiKey = defaults.getLibraryChatApiKey(),
        model = defaults.getLibraryChatModel(),
    )
) {
    fun setBaseUrl(value: String) {
        defaults.setLibraryChatBaseUrl(value)
        updateState { copy(baseUrl = value, testResult = null) }
    }

    fun setApiKey(value: String) {
        defaults.setLibraryChatApiKey(value)
        updateState { copy(apiKey = value, testResult = null) }
    }

    fun setModel(value: String) {
        defaults.setLibraryChatModel(value)
        updateState { copy(model = value, testResult = null) }
    }

    fun testConnection() {
        if (viewState.testing) {
            return
        }
        val baseUrl = viewState.baseUrl
        val apiKey = viewState.apiKey
        val model = viewState.model
        updateState { copy(testing = true, testResult = null, testOk = false) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { client.testConnection(baseUrl, apiKey, model) }
            }
            result.onSuccess { message ->
                updateState { copy(testing = false, testResult = message, testOk = true) }
            }.onFailure { error ->
                updateState {
                    copy(
                        testing = false,
                        testResult = error.message ?: "请求失败",
                        testOk = false,
                    )
                }
            }
        }
    }
}

internal data class SettingsLibraryChatViewState(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val testing: Boolean = false,
    val testOk: Boolean = false,
    val testResult: String? = null,
) : ViewState

internal sealed class SettingsLibraryChatViewEffect : ViewEffect

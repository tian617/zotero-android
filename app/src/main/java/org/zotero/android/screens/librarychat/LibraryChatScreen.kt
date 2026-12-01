package org.zotero.android.screens.librarychat

import android.util.TypedValue
import android.widget.TextView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import io.noties.markwon.Markwon
import io.noties.markwon.ext.latex.JLatexMathPlugin
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin
import org.zotero.android.uicomponents.CustomScaffoldM3
import org.zotero.android.uicomponents.Drawables
import org.zotero.android.uicomponents.Strings
import org.zotero.android.uicomponents.themem3.AppThemeM3
import java.util.concurrent.Executors

@Composable
internal fun LibraryChatScreen(
    onBack: () -> Unit,
    chatContext: LibraryChatContext? = null,
    showHeader: Boolean = true,
    loadCurrentPage: (suspend () -> LibraryChatPageContent?)? = null,
    viewModel: LibraryChatViewModel = hiltViewModel(),
) {
    AppThemeM3 {
        val viewState by viewModel.viewStates.observeAsState(LibraryChatViewState())
        LaunchedEffect(viewModel, chatContext) {
            viewModel.init()
            viewModel.bindContext(chatContext)
        }
        val listState = rememberLazyListState()
        val sendScope = rememberCoroutineScope()
        var preparingPage by remember { mutableStateOf(false) }
        val density = LocalDensity.current
        val imeVisible = WindowInsets.ime.getBottom(density) > 0
        val markwon = rememberChatMarkwon()
        LaunchedEffect(viewState.messages.size, viewState.sending, imeVisible) {
            if (viewState.messages.isNotEmpty()) {
                listState.animateScrollToItem(0)
            }
        }
        if (showHeader) {
            CustomScaffoldM3(
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                        ),
                        title = {
                            Text(
                                text = stringResource(Strings.settings_library_chat),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleLarge,
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(
                                    painter = painterResource(Drawables.ic_close_24dp),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                    )
                },
            ) {
                ChatConversation(
                    viewState,
                    viewModel,
                    markwon,
                    listState,
                    asksAboutCurrentPage = loadCurrentPage != null,
                    preparingPage = preparingPage,
                    onSend = {
                        sendScope.launch {
                            if (preparingPage || viewState.sending) return@launch
                            preparingPage = true
                            val page = try {
                                loadCurrentPage?.invoke()
                            } catch (error: Exception) {
                                null
                            }
                            preparingPage = false
                            viewModel.send(page)
                        }
                    },
                )
            }
        } else {
            ChatConversation(
                viewState,
                viewModel,
                markwon,
                listState,
                asksAboutCurrentPage = loadCurrentPage != null,
                preparingPage = preparingPage,
                onSend = {
                    sendScope.launch {
                        if (preparingPage || viewState.sending) return@launch
                        preparingPage = true
                        val page = try {
                            loadCurrentPage?.invoke()
                        } catch (error: Exception) {
                            null
                        }
                        preparingPage = false
                        viewModel.send(page)
                    }
                },
            )
        }
    }
}

@Composable
private fun ChatConversation(
    viewState: LibraryChatViewState,
    viewModel: LibraryChatViewModel,
    markwon: Markwon,
    listState: androidx.compose.foundation.lazy.LazyListState,
    asksAboutCurrentPage: Boolean,
    preparingPage: Boolean,
    onSend: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = viewModel::newChat,
                enabled = !viewState.sending && !preparingPage,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(stringResource(Strings.library_chat_new))
            }
            TextButton(
                onClick = viewModel::toggleHistory,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(
                    stringResource(
                        if (viewState.showHistory) {
                            Strings.library_chat_history_back
                        } else {
                            Strings.library_chat_history
                        }
                    )
                )
            }
        }
                if (!viewState.configured) {
                    Text(
                        modifier = Modifier.padding(16.dp),
                        text = stringResource(Strings.library_chat_missing_settings),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                viewState.error?.let { error ->
                    Text(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (viewState.showHistory) {
                    if (viewState.sessions.isEmpty()) {
                        Text(
                            modifier = Modifier.padding(16.dp),
                            text = stringResource(Strings.library_chat_history_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        items(
                            count = viewState.sessions.size,
                            key = { index -> viewState.sessions[index].id },
                        ) { index ->
                            val session = viewState.sessions[index]
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.openSession(session.id) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = session.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = sessionTime(session.updatedAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    state = listState,
                    reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        count = viewState.messages.size,
                        key = { index ->
                            val original = viewState.messages.lastIndex - index
                            "$original:${viewState.messages[original].fromUser}:${viewState.messages[original].text.hashCode()}"
                        },
                    ) { index ->
                        val original = viewState.messages.lastIndex - index
                        MessageBubble(viewState.messages[original], markwon)
                    }
                }
                if (!viewState.showHistory) Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.ime
                                .union(WindowInsets.navigationBars)
                                .only(WindowInsetsSides.Bottom)
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    OutlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = viewState.draft,
                        onValueChange = viewModel::onDraftChange,
                        enabled = viewState.configured && !viewState.sending && !preparingPage,
                        placeholder = {
                            Text(
                                stringResource(
                                    if (asksAboutCurrentPage) {
                                        Strings.library_chat_page_placeholder
                                    } else {
                                        Strings.library_chat_placeholder
                                    }
                                )
                            )
                        },
                        maxLines = 4,
                    )
                    if (viewState.sending || preparingPage) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    } else {
                        Button(
                            modifier = Modifier.padding(start = 8.dp),
                            enabled = viewState.configured && viewState.draft.isNotBlank(),
                            onClick = onSend,
                        ) {
                            Text(stringResource(Strings.library_chat_send))
                        }
                    }
                }
            }
}

private fun sessionTime(updatedAt: Long): String {
    return java.text.SimpleDateFormat("M月d日 HH:mm", java.util.Locale.CHINA)
        .format(java.util.Date(updatedAt))
}

@Composable
private fun rememberChatMarkwon(): Markwon {
    val context = LocalContext.current
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val textSize = with(LocalDensity.current) {
        MaterialTheme.typography.bodyLarge.fontSize.toPx()
    }
    return remember(textColor, textSize) {
        val executor = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "chat-latex").apply { isDaemon = true }
        }
        Markwon.builder(context)
            .usePlugin(MarkwonInlineParserPlugin.create())
            .usePlugin(JLatexMathPlugin.create(textSize) { builder ->
                builder.inlinesEnabled(true)
                builder.executorService(executor)
                builder.theme().textColor(textColor)
            })
            .build()
    }
}

@Composable
private fun MessageBubble(
    message: LibraryChatUiMessage,
    markwon: Markwon,
) {
    val color = if (message.fromUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalAlignment = if (message.fromUser) Alignment.End else Alignment.Start,
    ) {
        Surface(
            color = color,
            shape = MaterialTheme.shapes.medium,
            modifier = if (message.fromUser) Modifier else Modifier.fillMaxWidth(),
        ) {
            if (message.fromUser) {
                Text(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                ChatMathText(
                    text = message.text,
                    markwon = markwon,
                )
            }
        }
    }
}

@Composable
private fun ChatMathText(
    text: String,
    markwon: Markwon,
) {
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val textSize = with(LocalDensity.current) {
        MaterialTheme.typography.bodyLarge.fontSize.toPx()
    }
    val rendered = remember(text) { normalizeChatLatex(text) }
    AndroidView(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        factory = { context ->
            TextView(context).apply {
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
        },
        update = { textView ->
            textView.setTextColor(textColor)
            textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
            val stamp = "$textColor:$rendered"
            if (textView.tag != stamp) {
                textView.tag = stamp
                markwon.setMarkdown(textView, rendered)
            }
        },
    )
}

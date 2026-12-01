package org.zotero.android.screens.librarychat

import android.util.TypedValue
import android.widget.TextView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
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
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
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
    viewModel: LibraryChatViewModel = hiltViewModel(),
) {
    AppThemeM3 {
        val viewState by viewModel.viewStates.observeAsState(LibraryChatViewState())
        LaunchedEffect(viewModel, chatContext) {
            viewModel.init()
            viewModel.bindContext(chatContext)
        }
        val listState = rememberLazyListState()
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
                ChatConversation(viewState, viewModel, markwon, listState, edgeToEdge = false)
            }
        } else {
            ChatConversation(viewState, viewModel, markwon, listState, edgeToEdge = true)
        }
    }
}

@Composable
private fun ChatConversation(
    viewState: LibraryChatViewState,
    viewModel: LibraryChatViewModel,
    markwon: Markwon,
    listState: androidx.compose.foundation.lazy.LazyListState,
    edgeToEdge: Boolean,
) {
    val edgeInsets = if (edgeToEdge) {
        WindowInsets.statusBars.union(WindowInsets.displayCutout)
    } else {
        WindowInsets(0, 0, 0, 0)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .windowInsetsPadding(
                edgeInsets
                    .union(WindowInsets.ime)
                    .union(WindowInsets.navigationBars)
            ),
    ) {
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
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    state = listState,
                    reverseLayout = true,
                    contentPadding = PaddingValues(vertical = 8.dp),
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    OutlinedTextField(
                        modifier = Modifier.weight(1f),
                        value = viewState.draft,
                        onValueChange = viewModel::onDraftChange,
                        enabled = viewState.configured && !viewState.sending,
                        placeholder = { Text(stringResource(Strings.library_chat_placeholder)) },
                        maxLines = 4,
                    )
                    if (viewState.sending) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    } else {
                        Button(
                            modifier = Modifier.padding(start = 8.dp),
                            enabled = viewState.configured && viewState.draft.isNotBlank(),
                            onClick = viewModel::send,
                        ) {
                            Text(stringResource(Strings.library_chat_send))
                        }
                    }
                }
            }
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
            .padding(horizontal = 12.dp),
        horizontalAlignment = if (message.fromUser) Alignment.End else Alignment.Start,
    ) {
        Surface(
            color = color,
            shape = MaterialTheme.shapes.medium,
            modifier = if (message.fromUser) Modifier else Modifier.fillMaxWidth(),
        ) {
            if (message.fromUser) {
                Text(
                    modifier = Modifier.padding(12.dp),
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
            .padding(12.dp),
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

package org.zotero.android.screens.reader.scrubber

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.zotero.android.R
import org.zotero.android.uicomponents.foundation.safeClickable
import kotlin.math.roundToInt

private const val ScrubberWidthFraction = 0.62f

@Composable
internal fun ReaderPageIndicatorLabel(
    visible: Boolean,
    viewModel: ReaderScrubberViewModel = viewModel(),
) {
    val viewState by viewModel.viewStates.observeAsState(ReaderScrubberViewState())
    val selectedPage = viewState.selectedPage
    val pageCount = viewState.thumbnailCache.size

    AnimatedVisibility(
        visible = visible && selectedPage != null && pageCount > 0,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        if (selectedPage != null && pageCount > 0) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${selectedPage + 1} of $pageCount",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private val PageHistoryArrowSize = 32.dp
private val PageHistoryArrowIconSize = 18.dp

@Composable
internal fun ReaderPageHistoryArrowButton(
    isForward: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(PageHistoryArrowSize)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .safeClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = R.drawable.arrow_back_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(PageHistoryArrowIconSize)
                .graphicsLayer(rotationZ = if (isForward) 180f else 0f),
        )
    }
}

@Composable
internal fun ReaderPageScrubber(
    viewModel: ReaderScrubberViewModel = viewModel(),
) {
    val viewState by viewModel.viewStates.observeAsState(ReaderScrubberViewState())
    val pageCount = viewState.thumbnailCache.size
    val selectedPage = viewState.selectedPage

    BoxWithConstraints {
        val barWidth = maxWidth * ScrubberWidthFraction
        val fastLongPressViewConfiguration = rememberFastLongPressViewConfiguration()
        CompositionLocalProvider(LocalViewConfiguration provides fastLongPressViewConfiguration) {
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                    .padding(bottom = 12.dp)
                    .height(28.dp)
                    .pointerInput(pageCount) {
                        if (pageCount > 0) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { offset ->
                                    viewModel.onScrubStart()
                                    viewModel.onScrubTo(pageFromX(offset.x, size.width, pageCount))
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    viewModel.onScrubTo(pageFromX(change.position.x, size.width, pageCount))
                                },
                                onDragEnd = { viewModel.onScrubEnd() },
                                onDragCancel = { viewModel.onScrubEnd() },
                            )
                        }
                    }
                    .pointerInput(pageCount) {
                        if (pageCount > 0) {
                            detectTapGestures(
                                onTap = { offset ->
                                    viewModel.onTapAt(pageFromX(offset.x, size.width, pageCount))
                                },
                            )
                        }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                if (pageCount > 0 && selectedPage != null) {
                    val fraction = if (pageCount <= 1) {
                        1f
                    } else {
                        selectedPage.toFloat() / (pageCount - 1).toFloat()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceIn(0.04f, 1f))
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberFastLongPressViewConfiguration(): ViewConfiguration {
    val original = LocalViewConfiguration.current
    return remember(original) {
        object : ViewConfiguration by original {
            override val longPressTimeoutMillis: Long
                get() = original.longPressTimeoutMillis / 4
        }
    }
}

private fun pageFromX(x: Float, widthPx: Int, pageCount: Int): Int {
    if (pageCount <= 0 || widthPx <= 0) {
        return 0
    }
    val fraction = (x / widthPx).coerceIn(0f, 1f)
    return (fraction * (pageCount - 1)).roundToInt().coerceIn(0, pageCount - 1)
}


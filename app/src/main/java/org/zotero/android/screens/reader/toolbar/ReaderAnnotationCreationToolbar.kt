package org.zotero.android.screens.reader.toolbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults.rememberTooltipPositionProvider
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.zotero.android.screens.reader.ReaderToolbarPosition
import org.zotero.android.screens.reader.ReaderViewModel
import org.zotero.android.screens.reader.ReaderViewState
import org.zotero.android.screens.reader.data.ReaderAnnotationTool
import org.zotero.android.screens.reader.data.ReaderFileType
import org.zotero.android.screens.reader.toolbar.data.ReaderTool
import org.zotero.android.uicomponents.Drawables
import org.zotero.android.uicomponents.Strings
import org.zotero.android.uicomponents.theme.CustomTheme
import org.zotero.android.uicomponents.foundation.safeStringResource
import kotlin.math.roundToInt

private val TOOLBAR_VERTICAL_TOP_PADDING = 4.dp
private val TOOLBAR_VERTICAL_BOTTOM_PADDING = 8.dp
private val TOOLBAR_TOOL_HEIGHT = 40.dp
private val TOOLBAR_TOOL_OPTIONS_HEIGHT = 48.dp
private val TOOLBAR_VERTICAL_SEPARATOR_HEIGHT = 48.dp
private const val TOOLBAR_VERTICAL_ACTION_COUNT = 3
private val TOOLBAR_ITEM_SIZE = 48.dp
private val TOOLBAR_MARGIN = 16.dp
private val TOOLBAR_PINNED_CONTENT_HEIGHT = 64.dp
private val TOOLBAR_TOP_ZONE_EXTRA = 150.dp
private val PLACEHOLDER_DASH_WIDTH = 3.dp
private val PLACEHOLDER_DASH_ON = 6.dp
private val PLACEHOLDER_DASH_OFF = 3.dp
private val PLACEHOLDER_CORNER_RADIUS = 8.dp
private val PLACEHOLDER_SHAPE = RoundedCornerShape(PLACEHOLDER_CORNER_RADIUS)
private val TOOLBAR_OVERLAY_SIDEBAR_INSET = 330.dp
private val TOOLBAR_HORIZONTAL_SPACER = 8.dp

private val htmlEpubReaderToolsList = listOf(
    ReaderTool(
        type = ReaderAnnotationTool.highlight,
        title = Strings.pdf_annotation_toolbar_highlight,
        image = Drawables.annotate_highlight,
        isHidden = false
    ),
    ReaderTool(
        type = ReaderAnnotationTool.underline,
        title = Strings.pdf_annotation_toolbar_underline,
        image = Drawables.annotate_underline,
        isHidden = false
    ),
    ReaderTool(
        type = ReaderAnnotationTool.note,
        title = Strings.pdf_annotation_toolbar_note,
        image = Drawables.annotate_note,
        isHidden = false
    ),
)

private val pdfReaderToolsList = listOf(
    ReaderTool(
        type = ReaderAnnotationTool.highlight,
        title = Strings.pdf_annotation_toolbar_highlight,
        image = Drawables.annotate_highlight,
        isHidden = false
    ),
    ReaderTool(
        type = ReaderAnnotationTool.underline,
        title = Strings.pdf_annotation_toolbar_underline,
        image = Drawables.annotate_underline,
        isHidden = false
    ),
    ReaderTool(
        type = ReaderAnnotationTool.note,
        title = Strings.pdf_annotation_toolbar_note,
        image = Drawables.annotate_note,
        isHidden = false
    ),
    ReaderTool(
        type = ReaderAnnotationTool.text,
        title = Strings.pdf_annotation_toolbar_text,
        image = Drawables.annotate_text,
        isHidden = false
    ),
    ReaderTool(
        type = ReaderAnnotationTool.image,
        title = Strings.pdf_annotation_toolbar_image,
        image = Drawables.annotate_area,
        isHidden = false
    ),
    ReaderTool(
        type = ReaderAnnotationTool.ink,
        title = Strings.pdf_annotation_toolbar_ink,
        image = Drawables.annotate_ink,
        isHidden = false
    ),
    ReaderTool(
        type = ReaderAnnotationTool.eraser,
        title = Strings.pdf_annotation_toolbar_eraser,
        image = Drawables.annotate_eraser,
        isHidden = false
    )
)

/** The system strip at the top of the screen (status bar, camera cutout), also while it is hidden. */
@Composable
private fun topSystemInset(): WindowInsets {
    return WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout)
}

/** The height of the toolbar when it is pinned in place of the top bar, including the status bar strip. */
@Composable
internal fun pinnedToolbarHeight(): Dp {
    val density = LocalDensity.current
    return with(density) { topSystemInset().getTop(density).toDp() } + TOOLBAR_PINNED_CONTENT_HEIGHT
}

private class RootPositions {
    var toolbar: Offset = Offset.Zero
    var handle: Offset = Offset.Zero
}

private fun toolbarHeight(toolCount: Int, hasToolOptions: Boolean): Dp {
    return TOOLBAR_VERTICAL_TOP_PADDING +
            TOOLBAR_TOOL_HEIGHT * toolCount +
            (if (hasToolOptions) TOOLBAR_TOOL_OPTIONS_HEIGHT else 0.dp) +
            TOOLBAR_VERTICAL_SEPARATOR_HEIGHT +
            TOOLBAR_TOOL_HEIGHT * TOOLBAR_VERTICAL_ACTION_COUNT +
            TOOLBAR_TOOL_HEIGHT +
            TOOLBAR_VERTICAL_BOTTOM_PADDING
}

private fun positionForFinger(
    finger: Offset,
    pinnedBottomY: Float,
    topBottomY: Float,
    startX: Float,
    width: Float,
    topZoneExtra: Float,
    sideZoneWidth: Float,
    isPinnedAvailable: Boolean,
): ReaderToolbarPosition {
    if (finger.y < topBottomY) {
        return if (isPinnedAvailable && finger.y < pinnedBottomY) {
            ReaderToolbarPosition.Pinned
        } else {
            ReaderToolbarPosition.Top
        }
    }
    val x = finger.x - startX
    if (finger.y < topBottomY + topZoneExtra) {
        if (x > sideZoneWidth && x < width - sideZoneWidth) return ReaderToolbarPosition.Top
        return if (x <= sideZoneWidth) ReaderToolbarPosition.Start else ReaderToolbarPosition.End
    }
    return if (x > width / 2f) ReaderToolbarPosition.End else ReaderToolbarPosition.Start
}

/**
 * Press and hold anywhere on the element to pick it up and drag it. The touch is observed in the
 * Initial pass, so a quick swipe is left to children (e.g. a scrolling tool row), while once the hold
 * is recognised the following movement is consumed before children can react to it.
 */
private fun Modifier.holdToDrag(
    onDragStart: (Offset) -> Unit,
    onDrag: (PointerInputChange, Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var cancelled = false
        val heldLongEnough = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null
                    || change.changedToUpIgnoreConsumed()
                    || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                ) {
                    cancelled = true
                    break
                }
            }
        } == null
        if (cancelled || !heldLongEnough) return@awaitEachGesture

        onDragStart(down.position)
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null) {
                onDragCancel()
                return@awaitEachGesture
            }
            if (change.changedToUpIgnoreConsumed()) {
                change.consume()
                onDragEnd()
                return@awaitEachGesture
            }
            onDrag(change, change.positionChange())
        }
    }
}

@Composable
internal fun ReaderAnnotationCreationToolbar(
    viewState: ReaderViewState,
    viewModel: ReaderViewModel,
) {
    val toolsList =
        if (viewState.fileType == ReaderFileType.PDF && !viewState.readingModeEnabled) {
            pdfReaderToolsList
        } else {
            htmlEpubReaderToolsList
        }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolbarTooltip(
            text = safeStringResource(Strings.reader_hide_tools),
            isDragging = false,
        ) {
            ReaderAnnotationCreationButton(
                isEnabled = true,
                iconInt = Drawables.ic_close_24dp,
                onButtonClick = viewModel::toggleToolbarButton,
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReaderToolbarItems(
                viewState = viewState,
                viewModel = viewModel,
                toolsList = toolsList,
                isHorizontal = true,
                isDragging = false,
            )
        }
    }
}

/**
 * Shows [text] as a tooltip on long press, except while the toolbar is being dragged: holding a
 * button also picks the toolbar up, and a tooltip popping up mid-drag would be noise.
 */
@Composable
private fun ToolbarTooltip(
    text: String,
    isDragging: Boolean,
    content: @Composable () -> Unit,
) {
    val tooltipState = rememberTooltipState()
    LaunchedEffect(isDragging) {
        if (isDragging) {
            tooltipState.dismiss()
        }
    }
    TooltipBox(
        positionProvider = rememberTooltipPositionProvider(
            TooltipAnchorPosition.Above,
            4.dp
        ),
        tooltip = {
            PlainTooltip() {
                Text(text = text)
            }
        },
        state = tooltipState,
        enableUserInput = !isDragging,
        content = content,
    )
}

@Composable
private fun ReaderToolbarItems(
    viewState: ReaderViewState,
    viewModel: ReaderViewModel,
    toolsList: List<ReaderTool>,
    isHorizontal: Boolean,
    isDragging: Boolean,
) {
    toolsList.forEach { tool ->
        if (!tool.isHidden) {
            ToolbarTooltip(
                text = safeStringResource(tool.title),
                isDragging = isDragging,
            ) {
                ReaderAnnotationCreationToggleButton(
                    activeAnnotationTool = viewState.activeTool,
                    pdfReaderTool = tool,
                    toggleButton = viewModel::toggle
                )
            }
        }
    }
    val activeAnnotationTool = viewState.activeTool
    if (activeAnnotationTool != null) {
        if (activeAnnotationTool == ReaderAnnotationTool.eraser) {
            ReaderEmptyFilterCircle(onClick = viewModel::showToolOptions)
        } else {
            val color = viewState.toolColors[activeAnnotationTool]
            if (color != null) {
                ReaderFilterCircle(hex = color, onClick = viewModel::showToolOptions)
            }
        }
    }

    if (isHorizontal) {
        Spacer(modifier = Modifier.width(TOOLBAR_HORIZONTAL_SPACER))
    } else {
        Spacer(modifier = Modifier.height(TOOLBAR_VERTICAL_SEPARATOR_HEIGHT))
    }

    ToolbarTooltip(
        text = safeStringResource(Strings.accessibility_pdf_undo),
        isDragging = isDragging,
    ) {
        ReaderAnnotationCreationButton(
            isEnabled = viewState.canUndo,
            iconInt = Drawables.undo_24px,
            onButtonClick = viewModel::onUndoClick
        )
    }

    ToolbarTooltip(
        text = safeStringResource(Strings.accessibility_pdf_redo),
        isDragging = isDragging,
    ) {
        ReaderAnnotationCreationButton(
            isEnabled = viewState.canRedo,
            iconInt = Drawables.redo_24px,
            onButtonClick = viewModel::onRedoClick
        )
    }

}
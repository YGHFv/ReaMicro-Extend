package top.yukonga.scripta.editor.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import top.yukonga.scripta.editor.EditorColors
import top.yukonga.scripta.editor.EditorEngine
import top.yukonga.scripta.editor.text.TextPosition
import kotlin.math.roundToInt

private val MENU_GAP = 10.dp
private val MENU_MARGIN = 8.dp
private val TOOLBAR_SHAPE = RoundedCornerShape(8.dp)
private val TOOLBAR_BUTTON_SHAPE = RoundedCornerShape(6.dp)
private val CONTEXT_MENU_SHAPE = RoundedCornerShape(6.dp)
private val CONTEXT_MENU_ACTIONS = listOf(
    EditorContextAction.Undo, EditorContextAction.Redo,
    EditorContextAction.Cut, EditorContextAction.Copy,
    EditorContextAction.Paste, EditorContextAction.SelectAll,
)

private fun Modifier.menuShadow(shape: Shape): Modifier = dropShadow(
    shape = shape,
    shadow = Shadow(
        radius = 8.dp,
        spread = 0.dp,
        color = Color.Black.copy(alpha = 0.28f),
        offset = DpOffset(0.dp, 2.dp),
    ),
)

private fun EditorEngine.isAllSelected(): Boolean =
    selStart == TextPosition(0, 0) && selEnd == buffer.endPosition()

@Composable
internal fun SelectionActionToolbar(
    engine: EditorEngine,
    colors: EditorColors,
    show: () -> Boolean,
    readOnly: Boolean,
    posRect: (TextPosition) -> FloatArray?,
    onPerform: (EditorContextAction) -> Unit,
) {
    if (!show()) return
    val sel = engine.selection
    val hasSel = !sel.isEmpty
    val actions = visibleTouchActions(
        contextActionAvailability(
            readOnly = readOnly,
            hasSelection = hasSel,
            allSelected = engine.isAllSelected(),
            docNonEmpty = engine.buffer.totalLength() > 0,
        ),
        hasSelection = hasSel,
    )
    if (actions.isEmpty()) return

    val density = LocalDensity.current
    val gapPx = with(density) { MENU_GAP.roundToPx() }
    val marginPx = with(density) { MENU_MARGIN.roundToPx() }
    val start = sel.start
    val end = sel.end
    val provider = remember(start, end, hasSel, gapPx, marginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val startR = posRect(start) ?: return IntOffset(anchorBounds.left, anchorBounds.top)
                val endR = if (hasSel) posRect(end) else startR
                val anchorTopY = startR[1]
                val anchorBottomY = endR?.get(2) ?: startR[2]
                val centerX = when {
                    !hasSel -> startR[0]
                    start.line == end.line && endR != null -> (startR[0] + endR[0]) / 2f
                    else -> startR[0]
                }
                return toolbarTopLeft(
                    anchorCenterX = anchorBounds.left + centerX,
                    anchorTopY = anchorBounds.top + anchorTopY,
                    anchorBottomY = anchorBounds.top + anchorBottomY,
                    contentW = popupContentSize.width,
                    contentH = popupContentSize.height,
                    windowW = windowSize.width,
                    windowH = windowSize.height,
                    gap = gapPx,
                    margin = marginPx,
                )
            }
        }
    }

    Popup(popupPositionProvider = provider, properties = PopupProperties(focusable = false)) {
        val buttonStyle = remember(colors.symbolBarForeground) {
            TextStyle(color = colors.symbolBarForeground, fontSize = 15.sp)
        }
        Row(
            Modifier
                .menuShadow(TOOLBAR_SHAPE)
                .clip(TOOLBAR_SHAPE)
                .background(colors.symbolBarBackground)
                .padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEach { action ->
                ToolbarButton(label = action.zhLabel, pressedColor = colors.symbolBarPressed, textStyle = buttonStyle) {
                    onPerform(action)
                }
            }
        }
    }
}

@Composable
private fun ToolbarButton(label: String, pressedColor: Color, textStyle: TextStyle, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        Modifier
            .clip(TOOLBAR_BUTTON_SHAPE)
            .drawBehind { if (pressed) drawRect(pressedColor) }
            .pointerInput(label) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() },
                )
            }
            .defaultMinSize(minWidth = 44.dp, minHeight = 40.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = label, style = textStyle)
    }
}

@Composable
internal fun EditorContextMenu(
    engine: EditorEngine,
    colors: EditorColors,
    readOnly: Boolean,
    show: () -> Boolean,
    anchor: () -> Offset?,
    onDismiss: () -> Unit,
    onPerform: (EditorContextAction) -> Unit,
) {
    if (!show()) return
    val at = anchor() ?: return
    val availability = contextActionAvailability(
        readOnly = readOnly,
        hasSelection = !engine.selection.isEmpty,
        allSelected = engine.isAllSelected(),
        docNonEmpty = engine.buffer.totalLength() > 0,
        canUndo = engine.canUndo,
        canRedo = engine.canRedo,
    )

    val density = LocalDensity.current
    val marginPx = with(density) { MENU_MARGIN.roundToPx() }
    val provider = remember(at, marginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val x = (anchorBounds.left + at.x.roundToInt())
                    .coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
                val y = (anchorBounds.top + at.y.roundToInt())
                    .coerceIn(marginPx, (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx))
                return IntOffset(x, y)
            }
        }
    }

    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            Modifier
                .menuShadow(CONTEXT_MENU_SHAPE)
                .clip(CONTEXT_MENU_SHAPE)
                .background(colors.symbolBarBackground)
                .padding(vertical = 4.dp)
                .width(IntrinsicSize.Max),
        ) {
            CONTEXT_MENU_ACTIONS.forEach { action ->
                ContextMenuRow(
                    label = action.zhLabel,
                    enabled = availability.isAvailable(action),
                    colors = colors,
                ) { onPerform(action) }
            }
        }
    }
}

@Composable
private fun ContextMenuRow(label: String, enabled: Boolean, colors: EditorColors, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        Modifier
            .fillMaxWidth()
            .hoverable(interaction, enabled = enabled)
            .then(
                if (enabled) {
                    Modifier.pointerInput(label) { detectTapGestures(onTap = { onClick() }) }
                } else {
                    Modifier
                }
            )
            .drawBehind { if (hovered && enabled) drawRect(colors.symbolBarPressed) }
            .defaultMinSize(minWidth = 132.dp, minHeight = 32.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val rowStyle = remember(colors.symbolBarForeground, enabled) {
            TextStyle(
                color = colors.symbolBarForeground.copy(alpha = if (enabled) 1f else 0.38f),
                fontSize = 14.sp,
                textAlign = TextAlign.Start,
            )
        }
        BasicText(text = label, style = rowStyle)
    }
}

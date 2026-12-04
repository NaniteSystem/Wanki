package app.wanki.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowColumn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.wanki.R
import app.wanki.data.Settings
import app.wanki.input.EraserSettings
import app.wanki.input.FavoritePens
import app.wanki.input.LassoSettings
import app.wanki.input.ToolKind
import app.wanki.input.ToolSelection
import app.wanki.ui.common.AppBar
import app.wanki.ui.common.COLOR_NAMES
import app.wanki.ui.common.CustomColorDialog
import app.wanki.ui.common.EraserOptionsContent
import app.wanki.ui.common.LassoOptionsContent
import app.wanki.ui.common.ToolColorDot
import app.wanki.ui.common.ToolOptionsContent
import app.wanki.ui.common.UndoRedo
import app.wanki.ui.common.hasOptions
import app.wanki.ui.common.icon
import app.wanki.ui.common.label
import app.wanki.ui.theme.AppTheme
import kotlin.math.roundToInt

/** The floating toolbar of a page screen: where it is and how it is called. Its place is remembered for every page. */
class BarState(private val settings: Settings, density: Density) {
    internal val metrics = with(density) { BarMetrics(8.dp.toPx(), 48.dp.toPx(), 24.dp.toPx(), 96.dp.toPx()) }
    private val gap = with(density) { 24.dp.toPx() }

    /** The size of the canvas the bar floats over. */
    internal var area = IntSize.Zero
    internal var size = IntSize.Zero
    internal var placed = IntOffset.Zero
    /** How high the bar was when it lay last. */
    private var lyingHeight = with(density) { 48.dp.toPx() }

    /** While it is dragged; null: where the settings say. */
    private var dragged by mutableStateOf<BarSpot?>(null)
    val spot: BarSpot get() = dragged ?: settings.barSpot

    internal fun measured(w: Int, h: Int) {
        size = IntSize(w, h)
        if (!spot.vertical) lyingHeight = h.toFloat()
    }

    /** The bar's left top corner. */
    internal fun corner(): IntOffset {
        val (x, y) = BarDock.corner(spot, size.width.toFloat(), size.height.toFloat(), area.width.toFloat(), area.height.toFloat(), metrics)
        return IntOffset(x.roundToInt(), y.roundToInt())
    }

    /** The bar goes to the point it was called at (canvas px). */
    fun call(x: Float, y: Float) {
        if (area == IntSize.Zero) return
        settings.barSpot = BarDock.called(x, y, lyingHeight, area.width.toFloat(), area.height.toFloat(), gap, metrics)
    }

    /** A drag at [pointer] (canvas px), holding the bar [grab] away from its centre. */
    internal fun drag(pointer: Offset, grab: Offset) {
        dragged = BarDock.dragged(pointer.x, pointer.x + grab.x, pointer.y + grab.y, area.width.toFloat(), area.height.toFloat(), spot.side, metrics)
    }

    internal fun drop() {
        val d = dragged ?: return
        settings.barSpot = BarDock.dropped(d, size.height.toFloat(), area.height.toFloat(), metrics)
        dragged = null
    }
}

/**
 * The toolbar over the canvas: tools, quick colours, undo and redo as the user arranged them ([BarConfig]). Dragged by its
 * free places; it stands up at the side edges and wraps where it does not fit. A tap on the selected tool opens its options
 * beside the bar.
 */
@Composable
fun FloatingToolbar(
    bar: BarState,
    settings: Settings,
    tool: ToolSelection,
    onTool: (ToolSelection) -> Unit,
    eraser: EraserSettings,
    onEraser: (EraserSettings) -> Unit,
    history: UndoRedo,
    /** The page takes text blocks and tape. */
    objects: Boolean,
    /** A narrow canvas. */
    compact: Boolean,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
    /** The pipette is asked for; null: there is none. */
    onPipette: (() -> Unit)? = null,
    /** «Очистить страницу» (of what the eraser takes). */
    onClear: (() -> Unit)? = null,
    lasso: LassoSettings = LassoSettings(),
    onLasso: (LassoSettings) -> Unit = {},
    /** «Лупа письма» is open ([zoomOn]) and the button of it; null: there is none. */
    zoomOn: Boolean = false,
    onZoom: (() -> Unit)? = null,
) {
    val cell = if (compact) COMPACT_CELL else CELL
    val shape = MaterialTheme.shapes.extraLarge
    val vertical = bar.spot.vertical
    val side = bar.spot.side
    val margin = bar.metrics.margin.roundToInt()
    Box(
        modifier.fillMaxSize().layout { measurable, constraints ->
            val room = constraints.copy(
                minWidth = 0, minHeight = 0,
                maxWidth = (constraints.maxWidth - 2 * margin).coerceAtLeast(0), maxHeight = (constraints.maxHeight - 2 * margin).coerceAtLeast(0),
            )
            val p = measurable.measure(room)
            layout(constraints.maxWidth, constraints.maxHeight) {
                bar.area = IntSize(constraints.maxWidth, constraints.maxHeight)
                bar.measured(p.width, p.height)
                bar.placed = bar.corner()
                p.place(bar.placed)
            }
        },
    ) {
        AppBar(
            // paper and bar can be of one colour
            Modifier.border(AppTheme.tokens.lines.hairline, MaterialTheme.colorScheme.outlineVariant, shape).testTag("floating-toolbar").pointerInput(bar) {
                awaitEachGesture {
                    // a button takes its own touches: the free places are left
                    val down = awaitFirstDown()
                    val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
                    var grab = Offset(bar.size.width / 2f - down.position.x, bar.size.height / 2f - down.position.y)
                    var standing = bar.spot.vertical
                    // the bar moves under the pointer: positions are told from where it was placed last
                    fun move(p: Offset) {
                        val pointer = Offset(bar.placed.x + p.x, bar.placed.y + p.y)
                        bar.drag(pointer, grab)
                        if (bar.spot.vertical != standing) {
                            // it turns around the place it is held by
                            standing = bar.spot.vertical
                            grab = Offset(grab.y, grab.x)
                            bar.drag(pointer, grab)
                        }
                    }
                    move(start.position)
                    drag(start.id) { it.consume(); move(it.position) }
                    bar.drop()
                }
            },
            shape = shape,
        ) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides cell) {
                Wrapped(vertical) {
                    Grip(vertical, cell)
                    BarItems(settings, bar, cell, tool, onTool, eraser, onEraser, history, objects, side, onPipette, onClear, lasso, onLasso, zoomOn, onZoom)
                    HideButton(cell, onHide)
                }
            }
        }
    }
}

/** The bar's items in as many lines as they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Wrapped(vertical: Boolean, content: @Composable () -> Unit) {
    if (vertical) FlowColumn(Modifier.padding(vertical = 4.dp, horizontal = 2.dp)) { content() }
    else FlowRow(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) { content() }
}

@Composable
private fun Grip(vertical: Boolean, cell: Dp) {
    Box(Modifier.size(if (vertical) cell else 28.dp, if (vertical) 28.dp else cell).testTag("toolbar-grip"), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_drag_indicator), contentDescription = "Переместить панель",
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun HideButton(cell: Dp, onHide: () -> Unit) {
    IconButton(onClick = onHide, modifier = Modifier.size(cell).testTag("toolbar-hide")) {
        Icon(painterResource(R.drawable.ic_close), contentDescription = "Скрыть панель", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BarItems(
    settings: Settings, bar: BarState, cell: Dp, tool: ToolSelection, onTool: (ToolSelection) -> Unit, eraser: EraserSettings, onEraser: (EraserSettings) -> Unit,
    history: UndoRedo, objects: Boolean, side: BarSide, onPipette: (() -> Unit)?, onClear: (() -> Unit)?,
    lasso: LassoSettings, onLasso: (LassoSettings) -> Unit, zoomOn: Boolean, onZoom: (() -> Unit)?,
) {
    for (item in settings.barConfig.items(objects)) key(item) {
        when {
            item.tool != null -> BarTool(item.tool, cell, tool, onTool, eraser, onEraser, bar, side, settings, objects, onPipette, onClear, lasso, onLasso)
            item == BarItem.FAVORITES -> Favorites(settings, cell, tool, onTool, bar, side)
            item == BarItem.COLORS -> (tool.traits.slots ?: settings.quickColors).forEachIndexed { i, c ->
                QuickColor(i, c, cell, tool.kind.hasColor && tool.color == c) { onTool(tool.withColor(c)) }
            }
            item == BarItem.UNDO -> BarButton(R.drawable.ic_undo, "Отменить", "undo", cell, history.canUndo, onClick = history::undo)
            item == BarItem.REDO -> BarButton(R.drawable.ic_redo, "Повторить", "redo", cell, history.canRedo, onClick = history::redo)
            item == BarItem.ZOOM && onZoom != null -> BarButton(R.drawable.ic_zoom_in, "Лупа письма", "zoom-button", cell, true, zoomOn, onZoom)
        }
    }
}

@Composable
private fun BarButton(icon: Int, label: String, tag: String, cell: Dp, enabled: Boolean, on: Boolean = false, onClick: () -> Unit) {
    IconButton(
        onClick = onClick, enabled = enabled, modifier = Modifier.size(cell).semantics { if (on) selected = true }.testTag(tag),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else LocalContentColor.current,
        ),
    ) {
        Icon(painterResource(icon), contentDescription = label)
    }
}

@Composable
private fun QuickColor(i: Int, color: Int, cell: Dp, selected: Boolean, onClick: () -> Unit) {
    val name = ToolSelection.PALETTE.indexOf(color).let { COLOR_NAMES.getOrNull(it) } ?: "свой"
    Box(
        Modifier.size(cell).clip(CircleShape).semantics { contentDescription = "Быстрый цвет: $name"; this.selected = selected }
            .clickable(onClick = onClick).testTag("quick-color-$i"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(24.dp).background(Color(color), CircleShape).border(
                if (selected) AppTheme.tokens.lines.focus + 1.dp else 1.dp,
                if (selected) AppTheme.tokens.accent else MaterialTheme.colorScheme.outlineVariant, CircleShape,
            ),
        )
    }
}

@Composable
private fun BarTool(
    kind: ToolKind, cell: Dp, tool: ToolSelection, onTool: (ToolSelection) -> Unit, eraser: EraserSettings, onEraser: (EraserSettings) -> Unit, bar: BarState, side: BarSide,
    settings: Settings, objects: Boolean, onPipette: (() -> Unit)?, onClear: (() -> Unit)?, lasso: LassoSettings, onLasso: (LassoSettings) -> Unit,
) {
    val selected = tool.kind == kind
    var open by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { if (!selected) onTool(tool.pick(kind)) else if (kind.hasOptions || kind == ToolKind.LASSO) open = true },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else LocalContentColor.current,
            ),
            modifier = Modifier.size(cell).semantics { this.selected = selected }.testTag("tool-${kind.name}"),
        ) {
            Icon(painterResource(kind.icon(tool)), contentDescription = kind.label())
            if (selected && kind.hasColor) ToolColorDot(tool.color, Modifier.align(Alignment.BottomCenter))
        }
        if (open) BarPopup(side, bar.metrics.margin, onDismiss = { open = false }) {
            if (kind == ToolKind.ERASER) EraserOptionsContent(eraser, onEraser, objects, onClear?.let { clear -> { open = false; clear() } })
            else if (kind == ToolKind.LASSO) LassoOptionsContent(lasso, onLasso, objects)
            else ToolOptionsContent(
                tool, onTool, onCustom = { open = false; custom = true }, onPipette = onPipette?.let { take -> { open = false; take() } },
                onFavorite = if (FavoritePens.added(settings.favoritePens, tool) == settings.favoritePens) null else ({ settings.favoritePens = FavoritePens.added(settings.favoritePens, tool) }),
            )
        }
    }
    if (custom) CustomColorDialog(
        initial = tool.color,
        onPick = { custom = false; onTool(tool.withArgb(it)) },
        onDismiss = { custom = false },
    )
}

@Composable
private fun Favorites(settings: Settings, cell: Dp, tool: ToolSelection, onTool: (ToolSelection) -> Unit, bar: BarState, side: BarSide) {
    var open by remember { mutableStateOf(false) }
    Box {
        BarButton(R.drawable.ic_star, "Избранные перья", "favorites-button", cell, true) { open = true }
        if (open) BarPopup(side, bar.metrics.margin, onDismiss = { open = false }) { FavoritesPanel(settings, tool, onTool, onDone = { open = false }) }
    }
}

/** The mini panel of a tool's properties, beside its button. */
@Composable
private fun BarPopup(side: BarSide, gap: Float, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val margin = with(LocalDensity.current) { 8.dp.toPx() }
    val position = remember(side, gap, margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val (x, y) = BarDock.popup(
                    side, anchorBounds.left.toFloat(), anchorBounds.top.toFloat(), anchorBounds.right.toFloat(), anchorBounds.bottom.toFloat(),
                    popupContentSize.width.toFloat(), popupContentSize.height.toFloat(), windowSize.width.toFloat(), windowSize.height.toFloat(), gap, margin,
                )
                return IntOffset(x.roundToInt(), y.roundToInt())
            }
        }
    }
    Popup(position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val t = AppTheme.tokens
        Surface(
            shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = t.lines.menuShadow, border = t.border,
        ) {
            Box(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) { content() }
        }
    }
}

private val CELL = 44.dp
/** On a phone two lines hold everything. */
private val COMPACT_CELL = 40.dp

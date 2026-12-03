package app.wanki.ui.notebooks

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.Settings
import app.wanki.input.EdgeSwipe
import app.wanki.ui.theme.AppTheme

/** The tabs of the notebook's side panel. */
enum class PanelTab(val title: String) {
    PAGES("Страницы"), OUTLINE("Оглавление"), BOOKMARKS("Закладки");

    companion object {
        fun of(stored: String): PanelTab = entries.firstOrNull { it.name == stored } ?: PAGES
    }
}

/**
 * The side panel of the page editor: over the page, or — pinned, on a screen wide enough ([canDock]) — beside it, where it
 * stays open on every page screen.
 */
class SidePanelState(private val settings: Settings, opened: Boolean = false) {
    /** Opened over the page. */
    private var opened by mutableStateOf(opened)
    val pinned: Boolean get() = settings.panelPinned
    var tab: PanelTab
        get() = PanelTab.of(settings.panelTab)
        set(v) { settings.panelTab = v.name }

    fun docked(canDock: Boolean): Boolean = canDock && pinned && settings.panelOpen
    fun overlaid(canDock: Boolean): Boolean = opened && !(canDock && pinned)
    fun isOpen(canDock: Boolean): Boolean = docked(canDock) || overlaid(canDock)

    fun open(canDock: Boolean) = show(true, canDock)
    fun close(canDock: Boolean) = show(false, canDock)
    fun toggle(canDock: Boolean) = show(!isOpen(canDock), canDock)

    private fun show(shown: Boolean, canDock: Boolean) {
        if (canDock && pinned) settings.panelOpen = shown else opened = shown
    }

    /** A page was picked: what lies over the pages goes away. */
    fun picked() { opened = false }

    /** The open panel goes beside the page, or over it. */
    fun pin(pin: Boolean) {
        settings.panelPinned = pin
        settings.panelOpen = pin
        opened = !pin
    }

    companion object {
        fun saver(settings: Settings) = Saver<SidePanelState, Boolean>(save = { it.opened }, restore = { SidePanelState(settings, it) })
    }
}

@Composable
fun rememberSidePanel(settings: Settings): SidePanelState =
    rememberSaveable(saver = SidePanelState.saver(settings)) { SidePanelState(settings) }

/** A panel for a page screen: its state and what is in it. */
class SidePanel(val state: SidePanelState, val content: @Composable (PanelTab) -> Unit)

internal val PANEL_WIDTH = 300.dp
/** Below this the panel is only shown over the page. */
internal val PANEL_DOCK_MIN = 720.dp

/** A finger swipe from the left edge opens the panel. The pen writes right up to the edge. */
internal fun Modifier.panelEdgeSwipe(enabled: Boolean, edge: Float, slop: Float, onOpen: () -> Unit): Modifier =
    if (!enabled) this else pointerInput(edge, slop) {
        val swipe = EdgeSwipe(edge, slop)
        awaitPointerEventScope {
            while (true) {
                // before the canvas: once it is a swipe the canvas gets a cancel, which takes back what the finger began
                val e = awaitPointerEvent(PointerEventPass.Initial)
                val c = e.changes.singleOrNull()
                if (c == null) { swipe.cancel(); continue }
                if (c.changedToDown()) swipe.down(c.position.x, c.position.y, c.type == PointerType.Touch)
                else if (!c.pressed) swipe.cancel()
                else if (swipe.move(c.position.x, c.position.y)) {
                    onOpen()
                    do {
                        val next = awaitPointerEvent(PointerEventPass.Initial)
                        next.changes.forEach { it.consume() }
                    } while (next.changes.any { it.pressed })
                }
            }
        }
    }.systemGestureExclusion { coordinates ->
        // the system gives an app 200 dp of an edge; the middle of it, where the thumb is
        val half = minOf(coordinates.size.height / 2f, edge * 5)
        val mid = coordinates.size.height / 2f
        Rect(0f, mid - half, edge, mid + half)
    }

@Composable
internal fun Modifier.panelEdgeSwipe(enabled: Boolean, onOpen: () -> Unit): Modifier {
    val open by rememberUpdatedState(onOpen)
    return panelEdgeSwipe(enabled, with(LocalDensity.current) { 20.dp.toPx() }, LocalViewConfiguration.current.touchSlop) { open() }
}

/** The panel over the page, with the page dimmed beside it. */
@Composable
internal fun BoxScope.PanelOverlay(panel: SidePanel, canDock: Boolean) {
    val state = panel.state
    val shown = state.overlaid(canDock)
    BackHandler(shown) { state.close(canDock) }
    AnimatedVisibility(shown, Modifier.matchParentSize(), enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = "Закрыть панель") { state.close(canDock) }
                .testTag("panel-scrim"),
        )
    }
    AnimatedVisibility(shown, enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it }) {
        var dragged by remember { mutableFloatStateOf(0f) }
        val far = with(LocalDensity.current) { 56.dp.toPx() }
        PanelSurface(
            panel, canDock,
            Modifier.padding(end = 56.dp).widthIn(max = PANEL_WIDTH + 20.dp).fillMaxWidth().fillMaxHeight()
                .draggable(
                    rememberDraggableState { dragged += it }, Orientation.Horizontal,
                    onDragStarted = { dragged = 0f }, onDragStopped = { if (dragged < -far) state.close(canDock) },
                ),
        )
    }
}

/** The panel beside the page. */
@Composable
internal fun PanelDocked(panel: SidePanel) = PanelSurface(panel, canDock = true, Modifier.width(PANEL_WIDTH).fillMaxHeight())

@Composable
private fun PanelSurface(panel: SidePanel, canDock: Boolean, modifier: Modifier) {
    val state = panel.state
    Surface(modifier.testTag("side-panel"), color = MaterialTheme.colorScheme.surfaceContainerLow, border = AppTheme.tokens.border) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(state.tab.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (canDock) IconToggleButton(state.pinned, { state.pin(it) }, modifier = Modifier.testTag("panel-pin")) {
                    Icon(painterResource(R.drawable.ic_keep), contentDescription = if (state.pinned) "Открепить панель" else "Закрепить панель")
                }
                IconButton(onClick = { state.close(canDock) }, modifier = Modifier.testTag("panel-close")) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Закрыть панель")
                }
            }
            PrimaryTabRow(PanelTab.entries.indexOf(state.tab), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                PanelTab.entries.forEach { t ->
                    Tab(
                        state.tab == t, { state.tab = t }, Modifier.testTag("panel-tab-${t.name}"),
                        icon = { Icon(painterResource(t.icon), contentDescription = t.title) },
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { panel.content(state.tab) }
        }
    }
}

private val PanelTab.icon: Int
    get() = when (this) {
        PanelTab.PAGES -> R.drawable.ic_grid_view
        PanelTab.OUTLINE -> R.drawable.ic_toc
        PanelTab.BOOKMARKS -> R.drawable.ic_bookmark
    }

/** An empty tab. */
@Composable
internal fun PanelHint(title: String, hint: String, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        action()
    }
}

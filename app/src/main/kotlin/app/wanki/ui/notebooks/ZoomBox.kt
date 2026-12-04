package app.wanki.ui.notebooks

import androidx.compose.foundation.background

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.Settings
import app.wanki.graph
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import app.wanki.ink.ZoomFrame
import app.wanki.input.InkSurface
import app.wanki.input.PageBackgrounds
import app.wanki.input.Tap
import app.wanki.input.Viewport
import app.wanki.ui.common.PageRows
import app.wanki.ui.common.UndoRedo
import app.wanki.ui.common.drawPage
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.theme.underInversion
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How long after the last stroke at the end of the frame it moves on. */
private const val ADVANCE_MS = 700L

/**
 * «Лупа письма» on the page [page]: a [frame] of it, shown large at the bottom of the screen. What is written there goes onto
 * the page as if it were written in the frame; the frame moves on by itself ([ZoomFrame]). Main thread.
 */
internal class ZoomBoxState(val page: PageEditorState, private val settings: Settings) {
    var frame by mutableStateOf<InkRect?>(null)
        private set
    private var aspect = 0f
    private val rows: PageRows get() = PageRows.of(page.template, page.bounds.width)
    private val area: ZoomFrame.Area get() = rows.area(page.bounds.height)

    /** The part of the frame where writing moves it on. */
    val zone: InkRect? get() = frame?.let { ZoomFrame.zone(it, area) }

    /** The box shows frames of this shape ([w] × [h] px); the first time the frame goes onto the first line in view. */
    fun onSize(w: Float, h: Float) {
        if (w <= 0f || h <= 0f) return
        aspect = h / w
        val f = frame
        if (f != null) {
            frame = ZoomFrame.clamp(InkRect(f.left, f.top, f.right, f.top + f.width * aspect), area)
            return
        }
        val width = settings.zoomFrame
        val seen = page.viewport.visiblePaper()
        // where one writes next: under what is written on the part of the page in view
        val last = page.layer.strokes.mapNotNull { page.layer.bounds(it) }.filter { it.centerY in seen.top..seen.bottom }.maxOfOrNull { it.bottom }
        val y = if (last != null) minOf(last + rows.pitch * 0.8f, seen.bottom) else maxOf(seen.top + rows.pitch, rows.first)
        frame = ZoomFrame.at(null, y, width, width * aspect, area, rows.first)
    }

    /** The end of what was written since the frame moved last, once it reaches the frame's end. */
    private var written: InkRect? = null

    /** A stroke was written in the box; true: the frame is to move on once the pen rests. */
    fun onStroke(s: InkStroke): Boolean {
        val f = frame ?: return false
        val b = s.bounds() ?: return false
        if (ZoomFrame.reaches(f, b, area)) written = written?.union(b) ?: b
        return written != null
    }

    fun advance() {
        val f = frame ?: return
        val w = written ?: return
        written = null
        ZoomFrame.advance(f, w, area)?.let { frame = it }
    }

    private fun change(to: (InkRect) -> InkRect?) {
        written = null
        frame?.let(to)?.let { frame = it }
    }

    fun back() = change { ZoomFrame.back(it, area) }
    fun newLine() = change { ZoomFrame.newLine(it, area) }
    val lastLine: Boolean get() = frame?.let { ZoomFrame.newLine(it, area) } == null
    fun move(dx: Float, dy: Float) = change { ZoomFrame.moved(it, dx, dy, area) }

    /** The frame [k] times as wide. */
    fun resize(k: Float) = change {
        settings.zoomFrame = it.width * k
        ZoomFrame.resized(it, settings.zoomFrame, area)
    }

    /** The box's view of the page. */
    val viewport: Viewport = object : Viewport(minScale = 0.1f, maxScale = 40f) {
        private var width by mutableStateOf(0f)
        override val scale: Float get() = frame?.let { width / it.width }?.takeIf { it > 0f } ?: 1f
        override val offsetX: Float get() = -(frame?.left ?: 0f) * scale
        override val offsetY: Float get() = -(frame?.top ?: 0f) * scale
        override val hasLayout: Boolean get() = frame != null
        override fun onScreenSize(w: Float, h: Float) {
            super.onScreenSize(w, h)
            width = w
            onSize(w, h)
        }

        override fun transform(dx: Float, dy: Float, zoom: Float, fx: Float, fy: Float) {
            if (zoom != 1f) resize(1 / zoom)
            move(-dx / scale, -dy / scale)
        }

        override fun edgeVisible(dir: Int) = false
        override fun restore(scale: Float, offsetX: Float, offsetY: Float) = Unit
        override fun centerOn(r: InkRect) = Unit
        override fun fitWidth() = Unit
    }
}

/** The box at the bottom of the screen: its buttons and the enlarged frame, [height] tall. */
@Composable
internal fun ZoomBox(zoom: ZoomBoxState, history: UndoRedo, height: Dp, onUsed: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val state = zoom.page
    val scope = rememberCoroutineScope()
    val inverted = app.wanki.ui.theme.paperInverted()
    val paint = AppTheme.tokens.page.let { if (inverted) it.underInversion() else it }
    val desk = AppTheme.tokens.page.desk
    val zoneColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    val settings = LocalContext.current.graph.settings
    var waiting by remember(zoom) { mutableStateOf<Job?>(null) }
    var seen by remember(zoom) { mutableStateOf(state.layer.strokes.lastOrNull()) }
    Column(modifier.fillMaxWidth().testTag("zoom-box")) {
        HorizontalDivider()
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = zoom::back, modifier = Modifier.heightIn(min = 48.dp).testTag("zoom-back")) {
                    Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = null)
                    Text("Назад")
                }
                TextButton(onClick = zoom::newLine, enabled = !zoom.lastLine, modifier = Modifier.heightIn(min = 48.dp).testTag("zoom-new-line")) {
                    Icon(painterResource(R.drawable.ic_keyboard_return), contentDescription = null, modifier = Modifier.padding(end = 4.dp).size(20.dp))
                    Text("Новая строка")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { zoom.resize(1.2f) }, modifier = Modifier.testTag("zoom-less")) {
                    Icon(painterResource(R.drawable.ic_zoom_out), contentDescription = "Мельче")
                }
                IconButton(onClick = { zoom.resize(1 / 1.2f) }, modifier = Modifier.testTag("zoom-more")) {
                    Icon(painterResource(R.drawable.ic_zoom_in), contentDescription = "Крупнее")
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("zoom-close")) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Закрыть лупу")
                }
            }
        }
        InkSurface(
            inverted = inverted,
            inkColor = app.wanki.ui.theme.PaperInversion::invert,
            layer = state.layer,
            tool = state.tool,
            viewport = zoom.viewport,
            enabled = state.loaded && !state.retired,
            readOnly = !state.writable,
            gestures = true,
            eraser = state.eraser,
            previous = state.previousTool,
            // a line as wide as on the page, seen large
            prefs = settings.pageInput.copy(sizeOnScreen = false),
            lasso = state.lasso,
            openMasks = state.openMasks,
            onMask = state::onMask,
            onTap = { t -> if (t == Tap.TWO_FINGER) history.undo() else if (t == Tap.THREE_FINGER) history.redo() },
            onStrokeStarted = {
                waiting?.cancel()
                onUsed()
            },
            onStrokeFinished = {
                val last = state.layer.strokes.lastOrNull()
                if (last !== seen && last != null && state.tool.kind.draws && zoom.onStroke(last)) {
                    waiting?.cancel()
                    waiting = scope.launch {
                        delay(ADVANCE_MS)
                        zoom.advance()
                    }
                }
                seen = last
            },
            modifier = Modifier.fillMaxWidth().height(height).then(if (inverted) Modifier.background(desk) else Modifier).testTag("zoom-canvas"),
            background = {
                drawPage(state.template, state.page.landscape, state.pageSize, state.contentBottom, zoom.viewport.visibleWorld(), paint, state.page.marginRight, state.page.marginBottom)
                state.background?.let { b ->
                    drawIntoCanvas { PageBackgrounds.draw(it.nativeCanvas, b, PageBackgrounds.box(state.page.landscape, state.pageSize)) }
                }
                zoom.zone?.let { drawRect(zoneColor, Offset(it.left, it.top), Size(it.width, it.height)) }
            },
        )
    }
}

/** The frame on the page, with a handle to drag it by; the page follows when the frame leaves the screen. */
@Composable
internal fun ZoomFrameOverlay(zoom: ZoomBoxState) {
    val f = zoom.frame ?: return
    val vp = zoom.page.viewport
    val color = MaterialTheme.colorScheme.primary
    LaunchedEffect(zoom, f) {
        val seen = vp.visibleWorld()
        val out = f.top < seen.top || f.bottom > seen.bottom || f.left > seen.right || f.right < seen.left
        if (vp.hasLayout && out) vp.centerOn(f)
    }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Canvas(Modifier.fillMaxSize().testTag("zoom-frame")) {
            drawRect(
                color, Offset(f.left * vp.scale + vp.offsetX, f.top * vp.scale + vp.offsetY), Size(f.width * vp.scale, f.height * vp.scale),
                style = Stroke(2.dp.toPx()),
            )
        }
        Box(
            Modifier.offset {
                // over the top left corner
                val half = 24.dp.toPx()
                IntOffset((f.left * vp.scale + vp.offsetX - half).roundToInt(), (f.top * vp.scale + vp.offsetY - half).roundToInt())
            }.size(48.dp).pointerInput(zoom) {
                detectDragGestures { change, d ->
                    change.consume()
                    zoom.move(d.x / vp.scale, d.y / vp.scale)
                }
            }.testTag("zoom-handle"),
            contentAlignment = Alignment.Center,
        ) {
            Surface(color = color, contentColor = MaterialTheme.colorScheme.onPrimary, shape = CircleShape, modifier = Modifier.size(28.dp)) {
                Icon(painterResource(R.drawable.ic_drag_indicator), contentDescription = "Переместить рамку лупы", modifier = Modifier.padding(4.dp))
            }
        }
    }
}

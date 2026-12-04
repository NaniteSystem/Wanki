package app.wanki.ui.notebooks

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.ink.authoring.InProgressStrokesView
import app.wanki.R
import app.wanki.data.BookmarkEntity
import app.wanki.data.PageEntity
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.ink.InkRect
import app.wanki.input.CanvasCalls
import app.wanki.input.EraserCursor
import app.wanki.input.InkInputHandler
import app.wanki.input.InkTextures
import app.wanki.input.OpenTrace
import app.wanki.input.PageBackgrounds
import app.wanki.input.PageObjectPainter
import app.wanki.input.drawHandles
import app.wanki.input.drawObjects
import app.wanki.input.drawSelection
import app.wanki.input.drawShapePreview
import app.wanki.ui.common.drawSheet
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.theme.PagePaint
import app.wanki.ui.theme.PaperInversion
import app.wanki.ui.theme.invertedPaper
import app.wanki.ui.theme.underInversion
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * The canvas of the feed: every page on screen is drawn and written on through its own editor, under one low-latency
 * stroke view and one touch handler ([FeedState.pick] decides which page a gesture belongs to).
 */
@Composable
fun FeedCanvas(feed: FeedState, modifier: Modifier = Modifier, bookmarks: Map<String, BookmarkEntity> = emptyMap(), calls: CanvasCalls? = null) {
    val scope = rememberCoroutineScope()
    val graph = LocalContext.current.graph
    val media = graph.media
    val prefs = graph.settings.pageInput
    val painter = remember(media) { PageObjectPainter(media, scope) }
    // «Инвертированная» paper: the sheets and the ink go through the inversion, the desk behind them stays the style's
    val inverted = app.wanki.ui.theme.paperInverted()
    val desk = AppTheme.tokens.page.desk
    val paint = AppTheme.tokens.page.let { if (inverted) it.underInversion() else it }
    val cursorColor = MaterialTheme.colorScheme.onSurfaceVariant
    val scaleIcon = painterResource(R.drawable.ic_open_in_full)
    val rotateIcon = painterResource(R.drawable.ic_rotate_right)
    val touchPx = with(LocalDensity.current) { 48.dp.toPx() }
    var cursor by remember { mutableStateOf<EraserCursor?>(null) }

    LaunchedEffect(feed) { feed.followWindow() }
    LaunchedEffect(feed) {
        snapshotFlow { feed.viewport.shown to feed.scrub.dragging }.collectLatest {
            feed.scrub.shown = true
            delay(1500)
            if (!feed.scrub.dragging) feed.scrub.shown = false
        }
    }
    for (p in feed.loaded.values.toList()) key(p) {
        PageEffects(p.state, keepView = false)
        LaunchedEffect(p) { snapshotFlow { p.state.layer.selection + p.state.layer.lifted }.collect { p.tiles.exclude(it) } }
    }
    DisposableEffect(feed) { onDispose { feed.dispose() } }

    Box(modifier.clipToBounds().background(desk).onSizeChanged { feed.viewport.onScreenSize(it.width.toFloat(), it.height.toFloat()) }) {
        Box(Modifier.fillMaxSize().invertedPaper(inverted)) {
        Canvas(Modifier.fillMaxSize()) {
            OpenTrace.mark("feed: first draw")
            drawRect(paint.desk)
            drawPages(feed, painter, paint, touchPx)
            for (p in feed.loaded.values) {
                val s = p.state
                if (!s.readOnly && !s.locked && s.layer.hasSelection) drawHandles(s.layer, s.viewport.scale, s.viewport.offsetX, s.viewport.offsetY, touchPx, scaleIcon, rotateIcon)
            }
            cursor?.let { drawCircle(cursorColor, it.radius, Offset(it.x, it.y), style = Stroke(1.dp.toPx())) }
        }
        // made once the opening page is read, like on a page alone: its ink shows without waiting for it
        var inputMade by remember { mutableStateOf(false) }
        if (feed.loaded.values.any { it.state.loaded }) inputMade = true
        if (inputMade) AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                InProgressStrokesView(context).also { view ->
                    view.textureBitmapStore = InkTextures
                    val handler = InkInputHandler(view)
                    view.tag = handler
                    view.addFinishedStrokesListener(handler)
                    view.setOnTouchListener(handler)
                    view.setOnHoverListener(handler)
                    view.setOnGenericMotionListener { _, e -> handler.onGenericMotion(e) }
                }
            },
            onRelease = { view -> (view.tag as InkInputHandler).release() },
            update = { view ->
                (view.tag as InkInputHandler).also {
                    if (it.viewport == null) it.viewport = feed.nav
                    it.pick = feed::pick
                    it.onTarget = feed::onTarget
                    it.onTouched = feed::onTouched
                    it.onNavigationEnd = feed::onNavigationEnd
                    it.onFling = feed::fling
                    it.onTap = feed::onTap
                    it.scrub = feed.scrub
                    it.tool = feed.canvasTool
                    it.previous = feed.tools.previous
                    it.prefs = prefs
                    it.eraser = feed.tools.eraser
                    it.enabled = true
                    it.gestures = true
                    it.reading = feed.locked
                    calls?.let(it::setCalls)
                    it.onEraserCursor = { c -> cursor = c }
                    it.onShapePreview = { p -> feed.held = p }
                    it.lasso = feed.tools.lasso
                    it.inkColor = if (inverted) PaperInversion::invert else null
                }
            },
        )
        }
        for (p in feed.loaded.values.toList()) key(p) {
            PageBookmark(p.state, bookmarks[p.state.page.id])
            HighlightBoxes(p.state)
            SourceAreaOutline(p.state)
        }
        if (feed.active.state.backgroundFailed) BackgroundFailed(Modifier.align(Alignment.TopStart))
        PullHint(feed, Modifier.align(Alignment.TopCenter))
        Scrubber(feed, Modifier.align(Alignment.TopEnd))
    }
}

/** The sheets on screen, the one with the selection last (it may reach over its neighbours); tiles about to scroll in are prepared. */
private fun DrawScope.drawPages(feed: FeedState, painter: PageObjectPainter, paint: PagePaint, touchPx: Float) {
    val vp = feed.viewport
    val visible = vp.visible
    if (visible.isEmpty() || vp.layout.size != feed.pages.size) return
    for (i in visible) drawPaper(feed, i, paint)
    val order = visible.sortedBy { i -> if (feed.loaded[feed.pages[i].id]?.state?.layer?.hasSelection == true) 1 else 0 }
    for (i in order) feed.loaded[feed.pages[i].id]?.let { drawInk(feed, it, painter, touchPx) }
    for (p in feed.loaded.values) {
        val i = vp.layout.indexOf(p.state.page.id)
        if (i < 0 || i in visible) continue
        // half a screen ahead
        val v = p.state.viewport
        val sheet = vp.layout.sheets[i]
        val ahead = InkRect(
            v.toWorldX(0f).coerceIn(0f, sheet.width), v.toWorldY(-vp.screenH / 2).coerceIn(0f, sheet.height),
            v.toWorldX(vp.screenW).coerceIn(0f, sheet.width), v.toWorldY(vp.screenH * 1.5f).coerceIn(0f, sheet.height),
        )
        if (ahead.height > 0f) p.tiles.prepare(ahead, v) else p.tiles.idle()
    }
}

/** The sheet of page [i] with its template and background; a page not in memory yet is empty paper. */
private fun DrawScope.drawPaper(feed: FeedState, i: Int, paint: PagePaint) {
    val vp = feed.viewport
    val page = feed.pages[i]
    val sheet = vp.layout.sheets[i]
    val state = feed.loaded[page.id]?.state
    val view = vp.shown
    val y = view.pageY(vp.layout, i)
    val seen = InkRect(0f, -y / view.scale, sheet.width, (vp.screenH - y) / view.scale)
    withTransform({
        translate(view.pageX(vp.layout, i), y)
        scale(view.scale, view.scale, pivot = Offset.Zero)
    }) {
        drawSheet(state?.template ?: templateOf(page), sheet.width, sheet.height, seen, paint)
        state?.background?.let { b ->
            drawIntoCanvas { PageBackgrounds.draw(it.nativeCanvas, b, PageBackgrounds.box(state.page.landscape, state.pageSize)) }
        }
    }
}

private fun templateOf(p: PageEntity) = runCatching { PageTemplate.valueOf(p.template) }.getOrDefault(PageTemplate.BLANK)

/** Objects, ink, tape and the selection of a page. Cut off in the middle of the gaps, except while something on it is selected. */
private fun DrawScope.drawInk(feed: FeedState, p: FeedPage, painter: PageObjectPainter, touchPx: Float) {
    val s = p.state
    val layer = s.layer
    val vp = s.viewport
    val scale = vp.scale
    val corner = s.corner()
    withTransform({
        translate(corner.x, corner.y)
        scale(scale, scale, pivot = Offset.Zero)
    }) {
        val band = vp.visibleWorld()
        val content: DrawScope.() -> Unit = {
            if (layer.objects.isNotEmpty()) drawObjects(layer, painter, scale, masks = false, s.openMasks)
            p.tiles.draw(this, vp)
            if (layer.objects.isNotEmpty()) drawObjects(layer, painter, scale, masks = true, s.openMasks)
        }
        if (layer.hasSelection || layer.lifted.isNotEmpty()) content() else clipRect(band.left, band.top, band.right, band.bottom) { content() }
        drawSelection(layer, scale, touchPx)
        feed.held?.takeIf { feed.lastUsed == s.page.id }?.let { drawShapePreview(it) }
    }
}

/** «Потяните вверх — новая страница» under the last sheet. */
@Composable
private fun PullHint(feed: FeedState, modifier: Modifier) {
    val vp = feed.viewport
    if (!vp.hasLayout || vp.layout.size - 1 !in vp.visible || !vp.canPull()) return
    Text(
        if (feed.pulledEnough) "Отпустите — новая страница" else "Потяните вверх — новая страница",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.offset { IntOffset(0, feed.endY.roundToInt()) }.padding(top = 24.dp).testTag("feed-pull-hint"),
    )
}

/** The quick-scroll thumb and, while it is dragged, the page it is at. The touches go through [FeedState.scrub]. */
@Composable
private fun Scrubber(feed: FeedState, modifier: Modifier) {
    val scrub = feed.scrub
    val alpha by animateFloatAsState(if (scrub.shown && feed.pages.size > 1) 1f else 0f, label = "scrubber")
    if (alpha == 0f || !feed.viewport.hasLayout) return
    val density = LocalDensity.current
    Box(
        modifier.alpha(alpha).offset { IntOffset(0, scrub.top.roundToInt()) }.padding(end = 4.dp)
            .size(width = if (scrub.dragging) 12.dp else 8.dp, height = with(density) { scrub.thumb.toDp() })
            .background(if (scrub.dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
            .testTag("feed-scrubber"),
    )
    if (scrub.dragging) Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.offset { IntOffset(0, scrub.top.roundToInt()) }.padding(end = 48.dp),
    ) {
        Text(
            "стр. ${feed.viewport.current + 1} из ${feed.pages.size}",
            color = MaterialTheme.colorScheme.inverseOnSurface,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag("feed-scrub-label"),
        )
    }
}

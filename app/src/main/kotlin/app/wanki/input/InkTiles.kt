package app.wanki.input

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import app.wanki.ink.InkRect
import app.wanki.ink.InkStroke
import app.wanki.ink.PaintOrder
import app.wanki.input.TileMath.TileKey
import java.util.Collections
import java.util.IdentityHashMap
import java.util.WeakHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Finished ink of a pan/zoom canvas as cached 512 × 512 px bitmaps ([TileMath]), so a frame draws a
 * few dozen bitmaps instead of every stroke.
 *
 * - Tiles render on a few background threads through [InkRaster]; the stroke list of a tile is
 *   taken on the main thread ([InkLayer.strokesIn] is main-thread only) and handed over.
 * - A missing or dirty tile is drawn stroke by stroke (clipped to the tile) until its bitmap is ready.
 *   A stroke added on top only needs itself drawn over the tile's older bitmap until then.
 * - During a pinch the current level's tiles are drawn scaled; the new level renders after it ends and
 *   the old level's tiles stand in until then.
 * - [exclude]d strokes (a live selection) stay out of the bitmaps and are drawn directly on top.
 *
 * Everything here runs on the main thread except the bitmap rendering itself; [scope] must be a
 * main-thread scope (the composition's).
 */
class InkTiles(
    val layer: InkLayer, private val scope: CoroutineScope,
    /** The memory the bitmaps come out of; the pages of a feed share one. */
    private val pool: TilePool = TilePool(),
) {
    private class Tile(val key: TileKey) {
        /** Bumped by every change in the tile's area. */
        var gen = 0
        /** [gen] after the last change that was not a stroke added on top. Read by the render thread. */
        @Volatile var fullGen = 0
        /** The rendered picture (null for a tile without ink) and the generation it shows; -1 = none yet. */
        var bitmap: Bitmap? = null
        var imageGen = -1
        /** Strokes added on top after [imageGen], with the generation that added each. */
        val onTop = ArrayList<Pair<Int, InkStroke>>()
        var rendering = false
        /** [gen] whose render failed: not tried again until the tile changes. */
        var failedGen = -1

        /** The picture shows the tile as it is now. */
        val ready: Boolean get() = imageGen == gen
        /** The picture plus [onTop] shows the tile as it is now. */
        val usable: Boolean get() = imageGen >= fullGen
    }

    private val tiles = HashMap<TileKey, Tile>()
    private val directRenderer by lazy { CanvasStrokeRenderer.create(InkTextures) }
    /** One renderer per render thread. */
    private val tileRenderer = ThreadLocal.withInitial { CanvasStrokeRenderer.create(InkTextures) }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    private var level: Int? = null
    /** The level before the last switch: its tiles stand in for the new level's missing ones. */
    private var previousLevel: Int? = null
    private var excluded: Set<InkStroke> = emptySet()

    /** Bumped when a tile bitmap is ready, so the canvas draws again. */
    private var readyRev by mutableIntStateOf(0)

    /** Every tile under the view is drawn from a fresh bitmap of the current level (tests, speed measurements). */
    var allVisibleReady = false
        private set

    /** Strokes the last frame drew directly: in missing or dirty tiles, added on top, and the [exclude]d ones. */
    var pendingDirect: Set<InkStroke> = emptySet()
        private set

    /** The viewport of the last frame (tests). */
    var viewport: Viewport? = null
        private set

    private val listener = object : InkLayer.ChangeListener {
        override fun changed(area: InkRect) = invalidate(area)
        override fun appended(stroke: InkStroke, area: InkRect) {
            allVisibleReady = false // until a frame shows the change
            for (t in tiles.values) if (TileMath.rect(t.key).intersects(area)) {
                t.gen++
                t.onTop += t.gen to stroke
            }
        }
    }

    init {
        layer.addChangeListener(listener)
        live[this] = Unit
    }

    /** Draws the ink in world coordinates: [scope] is already transformed by [viewport]. */
    fun draw(scope: DrawScope, viewport: Viewport) {
        OpenTrace.mark(if (layer.strokes.isEmpty()) "first tiles draw (empty layer)" else "first tiles draw with ink")
        this.viewport = viewport
        // state read by the frame: a ready tile, an edit, a pinch ending
        @Suppress("UNUSED_VARIABLE") val rev = readyRev + layer.strokesRev
        val view = viewport.visibleWorld()
        if (view.width <= 0f || view.height <= 0f) return
        val target = TileMath.level(viewport.scale)
        var cur = level ?: target
        if (cur != target && (!viewport.pinching || TileMath.covering(view, cur).size > MAX_SCALED_TILES)) {
            previousLevel = cur
            cur = target
        }
        level = cur

        val canvas = scope.drawContext.canvas.nativeCanvas
        val matrix = viewport.worldToScreen()
        val direct = Collections.newSetFromMap(IdentityHashMap<InkStroke, Boolean>())
        val inner = TileMath.covering(view, cur)
        var allReady = true
        var directLeft = MAX_DIRECT_STROKES
        for (key in inner) {
            val tile = tiles[key]
            if (tile?.ready != true) allReady = false
            if (tile != null && tile.usable) {
                pool.touch(this, key)
                drawTile(canvas, tile, matrix, direct)
                continue
            }
            if (drawFromPrevious(canvas, key, matrix, direct)) continue
            val rect = TileMath.rect(key)
            val all = strokesFor(rect)
            // a tile without a picture of ink yet (a full page just opened) may wait for its bitmap rather than
            // stall the frame: until then it only lacks strokes, and shows those of a full one already converted for
            // drawing (converting them here would hold back the renders). A dirty picture would be wrong: always draw those.
            val noInkYet = tile?.bitmap == null
            val failed = tile != null && tile.failedGen == tile.gen
            val strokes = if (noInkYet && !failed && all.size > FEW_STROKES) all.filter(layer::isConverted) else all
            if (noInkYet && !failed && strokes.size > directLeft) continue
            directLeft -= strokes.size
            canvas.save()
            canvas.clipRect(rect.left, rect.top, rect.right, rect.bottom)
            for (s in strokes) drawDirect(canvas, s, matrix, direct)
            canvas.restore()
        }
        allVisibleReady = allReady
        if (allReady && layer.strokes.isNotEmpty()) OpenTrace.mark("all visible tiles ready (frame)")
        drawExcluded(canvas, matrix, direct)
        pendingDirect = direct
        scheduleSoon(view, inner)
    }

    /** The live selection, on top of the tiles, where a running lasso drag ([InkLayer.liveTransform]) puts it. */
    private fun drawExcluded(canvas: Canvas, matrix: Matrix, drawn: MutableSet<InkStroke>) {
        if (excluded.isEmpty()) return
        val live = layer.liveTransform?.takeIf { !it.isIdentity }
        if (live == null) {
            for (s in PaintOrder.of(layer.inLayerOrder(excluded))) drawDirect(canvas, s, matrix, drawn)
            return
        }
        val m = live.toMatrix()
        canvas.save()
        canvas.concat(m)
        val full = Matrix(matrix).apply { preConcat(m) }
        for (s in PaintOrder.of(layer.inLayerOrder(excluded))) drawDirect(canvas, s, full, drawn)
        canvas.restore()
    }

    private fun drawDirect(canvas: Canvas, s: InkStroke, matrix: Matrix, drawn: MutableSet<InkStroke>) {
        drawn += s
        layer.renderable(s)?.let { directRenderer.draw(canvas, it, matrix) }
    }

    /** A usable tile: its picture, then the strokes added on top since, clipped to the tile. */
    private fun drawTile(canvas: Canvas, tile: Tile, matrix: Matrix, drawn: MutableSet<InkStroke>) {
        val r = TileMath.rect(tile.key)
        tile.bitmap?.let {
            dst.set(r.left, r.top, r.right, r.bottom)
            canvas.drawBitmap(it, null, dst, bitmapPaint)
        }
        if (tile.onTop.isEmpty()) return
        canvas.save()
        canvas.clipRect(r.left, r.top, r.right, r.bottom)
        for ((_, s) in tile.onTop) if (s !in excluded) drawDirect(canvas, s, matrix, drawn)
        canvas.restore()
    }

    /** Usable tiles of the previous level that cover all of [key]'s area, drawn clipped to it; false if any is missing. */
    private fun drawFromPrevious(canvas: Canvas, key: TileKey, matrix: Matrix, drawn: MutableSet<InkStroke>): Boolean {
        val prev = previousLevel ?: return false
        if (prev == key.level) return false
        val rect = TileMath.rect(key)
        val keys = TileMath.covering(rect, prev)
        if (keys.size > MAX_SCALED_TILES) return false
        if (!keys.all { tiles[it]?.usable == true }) return false
        canvas.save()
        canvas.clipRect(rect.left, rect.top, rect.right, rect.bottom)
        for (k in keys) drawTile(canvas, tiles.getValue(k), matrix, drawn)
        canvas.restore()
        return true
    }

    /** Strokes that may paint inside [rect], in the order they are painted, without the excluded ones. Main thread. */
    private fun strokesFor(rect: InkRect): List<InkStroke> {
        // the grid answers a superset: keep the strokes that paint into the tile
        return PaintOrder.of(layer.strokesIn(rect).filter { s -> s !in excluded && layer.paintedArea(s)?.intersects(rect) == true })
    }

    private var schedulePosted = false
    private var disposed = false
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    /** The view of the latest frame, for the posted [schedule]. */
    private var lastView: InkRect? = null
    private var lastInner: List<TileKey> = emptyList()

    /** [schedule] right after this frame: gathering the tiles' strokes need not delay the frame. */
    private fun scheduleSoon(view: InkRect, inner: List<TileKey>) {
        lastView = view
        lastInner = inner
        if (schedulePosted) return
        schedulePosted = true
        // a plain message: the composition's dispatcher may run a launch inside this very frame
        mainHandler.post {
            schedulePosted = false
            if (disposed) return@post
            // frames drawn since this was posted only updated the view: use the latest one
            val v = lastView ?: return@post
            val l = level ?: return@post
            schedule(v, l, lastInner)
        }
    }

    /**
     * Starts renders for the view's tiles, nearest the centre of the view first, then (when the budget holds them
     * all) for the margin around it.
     */
    private fun schedule(view: InkRect, level: Int, inner: List<TileKey>) {
        if (layer.strokes.isNotEmpty()) OpenTrace.mark("first schedule with ink")
        val all = TileMath.visible(view, level)
        val cx = (view.left + view.right) / 2
        val cy = (view.top + view.bottom) / 2
        val fromCentre = compareBy<TileKey> {
            val r = TileMath.rect(it)
            val dx = (r.left + r.right) / 2 - cx
            val dy = (r.top + r.bottom) / 2 - cy
            dx * dx + dy * dy
        }
        val innerSet = inner.toHashSet()
        val wanted = inner.sortedWith(fromCentre) +
            if (pool.holds(this, all.size)) all.filter { it !in innerSet }.sortedWith(fromCentre) else emptyList()
        for (key in wanted) {
            val tile = tiles.getOrPut(key) { Tile(key) }
            if (!tile.ready && !tile.rendering && tile.failedGen != tile.gen) render(tile)
        }
        // tiles without a bitmap are not in the budget: forget the ones far from the view (boards are endless)
        if (tiles.size > wanted.size * 4 + 64) {
            val keep = wanted.toHashSet()
            tiles.values.removeAll { it.bitmap == null && !it.rendering && it.key !in keep }
        }
    }

    private fun render(tile: Tile) {
        val gen = tile.gen
        val rect = TileMath.rect(tile.key)
        val strokes = strokesFor(rect)
        if (strokes.isEmpty()) {
            install(tile, gen, null)
            readyRev++ // draw again: the frame that scheduled this still counted the tile as missing
            return
        }
        tile.rendering = true
        val ppw = TileMath.pixelsPerWorld(tile.key.level)
        scope.launch {
            try {
                val bitmap = withContext(renderThread) {
                    if (tile.fullGen > gen) return@withContext null // changed again while queued
                    val t0 = android.os.SystemClock.uptimeMillis()
                    Bitmap.createBitmap(TileMath.TILE_PX, TileMath.TILE_PX, Bitmap.Config.ARGB_8888).also {
                        if (OpenTrace.enabled) OpenTrace.mark("tile ${tile.key} render start, ${strokes.size} strokes")
                        InkRaster.draw(Canvas(it), strokes, ppw, rect.left, rect.top, renderer = tileRenderer.get()!!, ink = layer::renderable)
                        it.prepareToDraw()
                        if (OpenTrace.enabled) OpenTrace.mark("tile ${tile.key} rendered in ${android.os.SystemClock.uptimeMillis() - t0} ms")
                    }
                }
                // a later change other than a stroke on top makes this picture wrong; strokes on top are drawn over it
                if (bitmap != null && tiles[tile.key] === tile && tile.fullGen <= gen) install(tile, gen, bitmap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // out of memory, or a stroke the renderer cannot take: the tile keeps drawing stroke by stroke, and
                // is tried again only after its ink changes
                Log.e("Wanki", "ink tile ${tile.key} not rendered", e)
                tile.failedGen = gen
            } finally {
                tile.rendering = false
                readyRev++ // draw again: shows the picture, or schedules the next render
            }
        }
    }

    private fun install(tile: Tile, gen: Int, bitmap: Bitmap?) {
        tile.bitmap = bitmap
        tile.imageGen = gen
        tile.onTop.removeAll { it.first <= gen }
        if (bitmap == null) {
            pool.remove(this, tile.key)
            return
        }
        pool.put(this, tile.key)
        if (OpenTrace.enabled) OpenTrace.mark("tile ${tile.key} installed")
    }

    /** The pool needs the memory of [key]'s bitmap. */
    internal fun evict(key: TileKey) { tiles.remove(key) }

    /** Renders the tiles of [view] (world units) that are about to be scrolled into sight; draws nothing. */
    fun prepare(view: InkRect, viewport: Viewport) {
        if (view.width <= 0f || view.height <= 0f || viewport.pinching) return
        val target = TileMath.level(viewport.scale)
        if (level != target) {
            previousLevel = level
            level = target
        }
        scheduleSoon(view, TileMath.covering(view, target))
    }

    /** Off screen: keeps its bitmaps as long as the pool has room for them, and asks for no new ones. */
    fun idle() = pool.release(this)

    /** Marks the tiles over [rect] (world units) dirty: they draw directly until rendered again. */
    fun invalidate(rect: InkRect) {
        allVisibleReady = false // until a frame shows the change
        for (t in tiles.values) if (TileMath.rect(t.key).intersects(rect)) {
            t.gen++
            t.fullGen = t.gen
        }
    }

    /** Keeps [strokes] out of the tiles and draws them directly on top (a live selection). */
    fun exclude(strokes: Collection<InkStroke>) {
        val next = Collections.newSetFromMap(IdentityHashMap<InkStroke, Boolean>()).apply { addAll(strokes) }
        if (next == excluded) return
        val changed = excluded.filter { it !in next } + next.filter { it !in excluded }
        excluded = if (next.isEmpty()) emptySet() else next
        for (s in changed) layer.paintedArea(s)?.let(::invalidate)
    }

    /** True when every tile of the current level under [stroke] is drawn from a fresh bitmap. */
    fun isReady(stroke: InkStroke): Boolean {
        val l = level ?: return false
        val area = layer.paintedArea(stroke) ?: return false
        return TileMath.covering(area, l).all { tiles[it]?.ready == true }
    }

    /** The state of the current level's visible tiles, for test failure messages. */
    fun describe(): String {
        val v = viewport?.visibleWorld() ?: return "no frame yet"
        val l = level ?: return "no level"
        return "level $l prev $previousLevel tiles ${tiles.size} budget ${pool.bytes shr 20} MB; " +
            TileMath.covering(v, l).joinToString { k ->
                val t = tiles[k] ?: return@joinToString "$k missing"
                "$k gen ${t.gen}/${t.fullGen} image ${t.imageGen} failed ${t.failedGen} rendering ${t.rendering} bitmap ${t.bitmap != null}"
            }
    }

    /** Drops every bitmap; the visible tiles render again on the next frame. */
    fun clear() {
        tiles.clear()
        pool.clear(this)
        previousLevel = null
        allVisibleReady = false
        readyRev++
    }

    /** The canvas left the screen: drops the bitmaps and stops listening to the layer. */
    fun dispose() {
        disposed = true
        clear()
        layer.removeChangeListener(listener)
        live.remove(this)
    }

    companion object {
        /** Beyond this many tiles under the view a pinch switches level at once instead of scaling. */
        private const val MAX_SCALED_TILES = 48
        /** How many strokes of tiles without a picture of ink yet one frame may draw directly. */
        private const val MAX_DIRECT_STROKES = 300
        /** A tile without a picture with up to this many strokes draws them all directly, converting them if need be. */
        private const val FEW_STROKES = 32

        /**
         * Tiles render in parallel on half the cores (at most [MAX_RENDER_THREADS]), so the UI and render threads keep theirs;
         * a tile converts its own strokes for the renderer there too (about as costly as drawing them).
         */
        val renderThreads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, MAX_RENDER_THREADS)

        @OptIn(ExperimentalCoroutinesApi::class)
        private val renderThread = Dispatchers.Default.limitedParallelism(renderThreads)
        private const val MAX_RENDER_THREADS = 3

        /** Live instances (main thread), weakly held. */
        private val live = WeakHashMap<InkTiles, Unit>()

        /** All live tile caches, for tests. */
        fun live(): List<InkTiles> = live.keys.toList()

        /** Frees every tile bitmap in the app (low memory). */
        fun trimAll() = live.keys.toList().forEach { it.clear() }
    }
}

/** The bitmap memory of one canvas, shared by all the pages it shows. Main thread. */
class TilePool(maxBytes: Long = budgetBytes()) {
    private data class Key(val owner: InkTiles, val tile: TileKey)

    private val budget = ByteBudget<Key>(maxBytes)
    /** How many tiles each owner last asked for (its view with the margin). */
    private val wanted = HashMap<InkTiles, Int>()

    val bytes: Long get() = budget.bytes

    /** [owner] wants [count] tiles: whether the pool holds them with what the other owners want. */
    fun holds(owner: InkTiles, count: Int): Boolean {
        wanted[owner] = count
        return wanted.values.sum() * TILE_BYTES <= budget.maxBytes
    }

    fun release(owner: InkTiles) { wanted.remove(owner) }

    fun touch(owner: InkTiles, tile: TileKey) = budget.touch(Key(owner, tile))

    /** [owner] made the bitmap of [tile]; the least recently used ones make room. */
    fun put(owner: InkTiles, tile: TileKey) {
        owned.getOrPut(owner) { HashSet() } += tile
        for (k in budget.put(Key(owner, tile), TILE_BYTES)) {
            owned[k.owner]?.remove(k.tile)
            k.owner.evict(k.tile)
        }
    }

    fun remove(owner: InkTiles, tile: TileKey) {
        owned[owner]?.remove(tile)
        budget.remove(Key(owner, tile))
    }

    /** [owner] dropped all its bitmaps. */
    fun clear(owner: InkTiles) {
        owned.remove(owner)?.forEach { budget.remove(Key(owner, it)) }
        wanted.remove(owner)
    }

    private val owned = HashMap<InkTiles, HashSet<TileKey>>()

    private companion object {
        const val TILE_BYTES = TileMath.TILE_PX.toLong() * TileMath.TILE_PX * 4

        /** 64 MB, or a quarter of the heap limit (the memory class) when that is smaller. */
        fun budgetBytes(): Long = minOf(64L shl 20, Runtime.getRuntime().maxMemory() / 4)
    }
}

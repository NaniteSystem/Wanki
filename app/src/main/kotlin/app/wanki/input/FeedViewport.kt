package app.wanki.input

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.wanki.ink.InkRect
import app.wanki.ui.common.PageGeometry
import kotlin.math.abs
import kotlin.math.ln

/**
 * Pan and zoom of the feed: one view over all the pages ([FeedLayout]), each of which is drawn and written on through its
 * own [FeedPageViewport]. [gapPx] is the gap between sheets on screen at the zoom that fits a portrait sheet's width.
 * Main thread.
 */
class FeedViewport(private val gapPx: Float, val minScale: Float = 0.3f, val maxScale: Float = 8f) {
    var layout by mutableStateOf(FeedLayout(emptyList(), 0f))
        private set
    private var view by mutableStateOf(FeedView(1f, 0.0, 0.0))
    var screenW by mutableFloatStateOf(0f)
        private set
    var screenH by mutableFloatStateOf(0f)
        private set

    /** A pinch is in progress. */
    var pinching by mutableStateOf(false)
    /** How much the running pinch zoomed (natural logarithm). */
    private var pinchZoom = 0f

    /** Finger px pulled past the end of the feed. */
    var over by mutableFloatStateOf(0f)
        private set
    /** The fingers let go of a pull: [over] is on its way back to 0. */
    private var returning = false
    /** Whether pulling past the end leads to anything. */
    var canPull: () -> Boolean = { false }

    /** The page last jumped to: the current one until the user scrolls, also when the view cannot show it alone. */
    private var focus by mutableStateOf<String?>(null)

    /** Where to open, once the screen size and the sheets are known. */
    private class Start(val id: String, val scale: Float?, val x: Float, val y: Float)
    private var start: Start? = null

    /**
     * The stored view it opened with, until the page is read ([settle]) or the view is moved: an endless page is a short
     * sheet at first, which clamps a view deep down it, so it is brought back whenever the sheets change.
     */
    private var kept: Start? = null
    private var settled = false

    /** The view was changed since it opened (not by [kept], nor by a new height of the screen alone): worth remembering. */
    var moved = false
        private set

    /** The page being worked on, asked when the size changes: it stays the one, and on screen. Null: the [current] one. */
    var working: () -> String? = { null }
    /** The page a new size kept on screen, until the view is moved or another page is written on ([release]). */
    var held by mutableStateOf<String?>(null)
        private set

    val hasLayout: Boolean get() = screenW > 0f && layout.size > 0 && start == null
    val scale: Float get() = view.scale

    /** The view as drawn: pulled past the end, the feed follows the finger half way. */
    val shown: FeedView get() = if (over > 0f) view.copy(y = view.y - over * PULL_SHARE) else view

    val feedTop: Double get() = shown.feedY(0f)
    val feedBottom: Double get() = shown.feedY(screenH)

    /** The pages on screen. */
    val visible: IntRange by derivedStateOf { if (screenH <= 0f) IntRange.EMPTY else layout.visible(feedTop, feedBottom) }

    /** The page being read: the one jumped to, else the one that takes the most of the screen. -1 in an empty feed. */
    val current: Int by derivedStateOf {
        val f = focus?.let(layout::indexOf) ?: -1
        if (f >= 0 && f in visible) f else layout.current(feedTop, feedBottom)
    }

    val fraction: Float get() = FeedLimits.fraction(view, layout, screenH)

    /** Opens at page [id] with a stored view of it, or (null) at its top, as wide as the screen. */
    fun startAt(id: String, scale: Float? = null, x: Float = 0f, y: Float = 0f) {
        start = Start(id, scale, x, y)
        begin()
    }

    private fun begin() {
        val s = start ?: return
        if (screenW <= 0f || layout.size == 0) return
        start = null
        val id = if (layout.indexOf(s.id) >= 0) s.id else layout.sheets[0].id
        if (s.scale != null && id == s.id) {
            kept = s
            showKept()
            if (settled) kept = null
        } else fit(id)
        focus = id
    }

    private fun showKept() {
        val s = kept ?: return
        val i = layout.indexOf(s.id)
        if (i < 0) { kept = null; return }
        place(i, s.scale ?: return, s.x, s.y)
        // a stored view from before the pages around it changed
        if (i !in visible) set(view.copy(y = (layout.gap - layout.top(i)) * view.scale))
        focus = s.id
    }

    /** The page it opened at has been read and its sheet is the real one: the view is no longer the stored one's. */
    fun settle() {
        settled = true
        kept = null
    }

    /** The reader goes somewhere: what opening or a new size wanted to keep is over. */
    private fun moved() {
        kept = null
        held = null
        moved = true
    }

    /** Another page is written on. */
    fun release() { held = null }

    private fun gap() = if (screenW > 0f) gapPx * PageGeometry.WIDTH / screenW else gapPx

    /** The feed's pages, in order. The current page stays where it is on screen. */
    fun setSheets(sheets: List<FeedSheet>) {
        val gap = gap()
        if (layout.sheets == sheets && layout.gap == gap) return
        relayout(FeedLayout(sheets, gap))
        showKept()
        begin()
    }

    private fun relayout(next: FeedLayout) {
        val old = layout
        val anchor = if (screenH <= 0f) -1 else current
        layout = next
        if (screenW <= 0f || next.size == 0 || start != null) return
        // the page being read, else the nearest one above it that is still here
        var i = anchor
        while (i >= 0 && next.indexOf(old.sheets[i].id) < 0) i--
        val v = if (i < 0) view else view.copy(y = view.y + (old.top(i) - next.top(next.indexOf(old.sheets[i].id))) * view.scale)
        view = FeedLimits.clamp(v, next, screenW, screenH)
    }

    /**
     * The canvas size; a new width keeps what is in view (a page that fitted it still does). The pages being read and
     * worked on stay so (a keyboard that covers the lower half must not turn the page under a line being corrected).
     */
    fun onScreenSize(w: Float, h: Float) {
        if (w == screenW && h == screenH || w <= 0f || h <= 0f) return
        val oldW = screenW
        val work = if (hasLayout) (working() ?: layout.sheets[current].id).takeIf { layout.indexOf(it) in visible } else null
        val id = if (oldW > 0f && layout.size > 0 && start == null) layout.sheets[current].id else null
        val scale = view.scale
        val pageTop = id?.let { view.pageY(layout, layout.indexOf(it)) } ?: 0f
        val middle = if (oldW > 0f) (view.x - oldW / 2) / scale else 0.0
        val shownOfRead = id?.let(::unitsShown) ?: 0f
        val shownOfWork = work?.let(::unitsShown) ?: 0f
        screenW = w
        screenH = h
        if (w != oldW) relayout(FeedLayout(layout.sheets, gap()))
        if (id != null) {
            val s = (scale * w / oldW).coerceIn(minScale, maxScale)
            set(FeedView(s, w / 2 + middle * s, pageTop / scale * s - layout.top(layout.indexOf(id)) * s))
            keepShown(id, shownOfRead)
            focus = id
            if (work != null) {
                if (work != id) keepShown(work, shownOfWork)
                held = work
            }
            if (w != oldW && kept == null) moved = true
            showKept()
        }
        begin()
    }

    /** How much of page [id]'s height is on screen, in feed units. */
    private fun unitsShown(id: String): Float {
        val i = layout.indexOf(id)
        return (minOf(layout.bottom(i), view.feedY(screenH)) - maxOf(layout.top(i), view.feedY(0f))).toFloat().coerceAtLeast(0f)
    }

    /** Scrolls no further than needed for page [id] to show [units] of its height again (a part of the screen at most). */
    private fun keepShown(id: String, units: Float) {
        val i = layout.indexOf(id)
        val top = view.y + layout.top(i) * view.scale
        val bottom = view.y + layout.bottom(i) * view.scale
        val need = minOf(units * view.scale, screenH * HELD)
        val dy = if (top > screenH - need) screenH - need - top else if (bottom < need) need - bottom else 0.0
        if (dy != 0.0) set(view.copy(y = view.y + dy))
    }

    private fun set(v: FeedView) { view = FeedLimits.clamp(v, layout, screenW, screenH) }

    /** A finger's pan by ([dx], [dy]) and zoom by [zoom] around ([fx], [fy]); past the end of the feed it pulls ([over]). */
    fun transform(dx: Float, dy: Float, zoom: Float, fx: Float, fy: Float) {
        if (!hasLayout) return
        focus = null
        val before = view
        val pulled = over
        val z = (view.scale * zoom).coerceIn(minScale, maxScale)
        val zoomed = if (z == view.scale) view else FeedLimits.clamp(view.zoomed(z, fx, fy), layout, screenW, screenH)
        if (pinching) pinchZoom += ln(zoom)
        var scroll = dy
        // a pinch that zooms is not a pull
        if (!canPull() || abs(pinchZoom) > ZOOMS) over = 0f
        else {
            val room = (zoomed.y - FeedLimits.minY(layout, z, screenH)).toFloat()
            val p = FeedLimits.pull(over, room, dy)
            scroll = p.scroll
            over = p.over
        }
        set(zoomed.copy(x = zoomed.x + dx, y = zoomed.y + scroll))
        // a finger that only rests, or pushes against the end, moves nothing
        if (view != before || over != pulled) moved()
    }

    /** The fingers let go of a pull: from now on [pullBack] takes it back. False when nothing was pulled. */
    fun letGo(): Boolean {
        returning = over > 0f
        return returning
    }

    /** One step of the way back after [letGo]; nothing once something else took over. */
    fun pullBack(to: Float) {
        if (!returning) return
        over = to.coerceAtLeast(0f)
        returning = over > 0f
    }

    /** A finger or pen on the canvas: a pull on its way back is over at once (a pen's touch never ends it later). */
    fun touched() { if (returning) endPull() }

    private fun endPull() {
        over = 0f
        returning = false
    }

    fun pinchStarted() { pinching = true; pinchZoom = 0f }
    fun pinchEnded() { pinching = false; pinchZoom = 0f }

    /** Scrolls without pulling (a fling). Returns false when there was nowhere to go. */
    fun scrollBy(dx: Float, dy: Float): Boolean {
        if (!hasLayout) return false
        val before = view
        focus = null
        set(view.copy(x = view.x + dx, y = view.y + dy))
        if (view != before) moved()
        return view != before
    }

    /** Scrolls to [fraction] of the feed (the quick-scroll thumb). */
    fun scrollToFraction(fraction: Float) {
        if (!hasLayout) return
        focus = null
        endPull()
        moved()
        set(view.copy(y = FeedLimits.yAt(fraction, layout, view.scale, screenH)))
    }

    /** Page [id] with its top at the top of the screen, at the current zoom. */
    fun scrollTo(id: String) {
        val i = layout.indexOf(id)
        if (!hasLayout || i >= 0) moved()
        if (!hasLayout) { start = Start(id, null, 0f, 0f); begin(); return }
        if (i < 0) return
        endPull()
        set(view.copy(y = (layout.gap - layout.top(i)) * view.scale))
        focus = id
    }

    /** Page [id]'s area [r] in the middle of the screen, at the current zoom. */
    fun centerOn(id: String, r: InkRect) {
        val i = layout.indexOf(id)
        if (!hasLayout || i < 0) return
        moved()
        val s = view.scale
        set(FeedView(s, screenW / 2 - (layout.left(i) + r.centerX) * s, screenH / 2 - (layout.top(i) + r.centerY) * s))
        focus = id
    }

    /** Page [id] as wide as the screen, with its top at the top of the screen. [width]: the sheet's, if it is about to change. */
    fun fitWidth(id: String, width: Float? = null) {
        if (layout.indexOf(id) < 0 || screenW <= 0f) return
        moved()
        fit(id, width)
    }

    private fun fit(id: String, width: Float? = null) {
        val i = layout.indexOf(id)
        val s = (screenW / (width ?: layout.sheets[i].width)).coerceIn(minScale, maxScale)
        set(FeedView(s, screenW / 2.0, (layout.gap - layout.top(i)) * s))
        focus = id
    }

    /** A view of page [id]: its zoom and the place of its corner on screen. */
    fun restore(id: String, scale: Float, x: Float, y: Float) {
        val i = layout.indexOf(id)
        if (i < 0 || screenW <= 0f) return
        moved()
        place(i, scale, x, y)
        focus = id
    }

    private fun place(i: Int, scale: Float, x: Float, y: Float) {
        val s = scale.coerceIn(minScale, maxScale)
        set(FeedView(s, x - layout.left(i) * s, y - layout.top(i) * s))
    }

    companion object {
        /** The feed follows a pull past its end by this much of the finger's way. */
        const val PULL_SHARE = 0.5f
        /** A pinch that changed the zoom by more than this (logarithm) only zooms. */
        private const val ZOOMS = 0.1f
        /** The share of a new screen's height a page kept on it needs at most: less than what is free under the end of the feed. */
        private const val HELD = 0.25f
    }
}

/** One page of the feed as a canvas of its own: the feed's zoom, and the place the page has in it now. */
class FeedPageViewport(private val feed: FeedViewport, private val pageId: String, bounds: InkRect? = null) :
    Viewport(feed.minScale, feed.maxScale, bounds) {

    private val index: Int get() = feed.layout.indexOf(pageId)

    override val scale: Float get() = feed.scale
    override val offsetX: Float get() = index.let { i -> if (i < 0) OFF else feed.shown.pageX(feed.layout, i) }
    override val offsetY: Float get() = index.let { i -> if (i < 0) OFF else feed.shown.pageY(feed.layout, i) }
    override val hasLayout: Boolean get() = feed.hasLayout && index >= 0
    override var pinching: Boolean
        get() = feed.pinching
        set(v) { if (v) feed.pinchStarted() else feed.pinchEnded() }

    /** The part of the page's band (its sheet and half the gap above and below) on screen, in the page's units; empty (no height) off screen. */
    override fun visibleWorld(): InkRect {
        val i = index
        if (i < 0) return InkRect(0f, 0f, 0f, 0f)
        val half = feed.layout.gap / 2
        val top = maxOf(toWorldY(0f), -half)
        return InkRect(toWorldX(0f), top, toWorldX(feed.screenW), maxOf(top, minOf(toWorldY(feed.screenH), feed.layout.sheets[i].height + half)))
    }

    /** The part of the sheet on screen; the whole sheet when none of it is. */
    override fun visiblePaper(): InkRect {
        val i = index
        if (i < 0) return bounds ?: visibleWorld()
        val s = feed.layout.sheets[i]
        val v = visibleWorld()
        val r = InkRect(maxOf(v.left, 0f), maxOf(v.top, 0f), minOf(v.right, s.width), minOf(v.bottom, s.height))
        return if (r.width > 0f && r.height > 0f) r else InkRect(0f, 0f, s.width, s.height)
    }

    /** The pages follow each other downwards: none turns sideways. */
    override fun edgeVisible(dir: Int): Boolean = false

    /** The feed has the screen's size. */
    override fun onScreenSize(w: Float, h: Float) = Unit
    override fun restore(scale: Float, offsetX: Float, offsetY: Float) = feed.restore(pageId, scale, offsetX, offsetY)
    override fun centerOn(r: InkRect) = feed.centerOn(pageId, r)
    override fun fitWidth() = feed.fitWidth(pageId, bounds?.width)
    override fun transform(dx: Float, dy: Float, zoom: Float, fx: Float, fy: Float) = feed.transform(dx, dy, zoom, fx, fy)

    private companion object {
        /** A page the feed no longer has is drawn nowhere near the screen. */
        const val OFF = -1e7f
    }
}

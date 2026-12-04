package app.wanki.input

import android.annotation.SuppressLint
import android.graphics.Matrix
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.strokes.Stroke
import app.wanki.ink.BrushKind
import app.wanki.ink.Gestures
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import app.wanki.ink.InkTool
import app.wanki.ink.PencilShade
import app.wanki.ink.Smoothing
import app.wanki.ink.Shape
import app.wanki.ink.Shapes
import app.wanki.ink.StraightLine
import app.wanki.ink.StrokeSmoothing
import app.wanki.ink.Vec
import kotlin.math.abs
import kotlin.math.hypot

/** What a «Скотч» gesture was: a tap (on a mask), a drag (a rectangle) or a hold then drag (a polygon). */
enum class MaskGesture { TAP, RECT, POLYGON }

/**
 * What a touch on a canvas of several pages works on: the page under it ([key] its id), or only the view ([layer] null).
 * A page that is not [writable] (still loading, unreadable) can only be scrolled and zoomed.
 */
internal class InkTarget(
    val key: String?,
    val layer: InkLayer?,
    val viewport: Viewport,
    val writable: Boolean,
    val onMask: ((List<androidx.compose.ui.geometry.Offset>, MaskGesture) -> Unit)? = null,
    /** A tap with the «Текст» tool (world coordinates). */
    val onText: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
    /** A tap while [InkInputHandler.reading] (world coordinates). */
    val onReadTap: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
    /** A moved selection's centre stays inside this (world units). */
    val moveLimits: app.wanki.ink.InkRect? = null,
    /** «Вставить место» on the page. */
    val space: SpaceHost? = null,
)

/** A page «Вставить место» works on (world units): it knows its edges and what becomes of what no longer fits. */
interface SpaceHost {
    fun begin(y: Float)
    /** The line is [dy] from where it began. */
    fun move(dy: Float)
    fun end()
    fun cancel()
}

/** What a canvas asks of the screen around it: the toolbar at a point (screen px), the focus mode. */
class CanvasCalls(
    /** A double tap of the pen's tip; null: every tap is writing. */
    val penTap: ((x: Float, y: Float) -> Unit)? = null,
    /** Two presses of the pen's side button. */
    val penButton: ((x: Float, y: Float) -> Unit)? = null,
    /** A four-finger tap. */
    val focus: (() -> Unit)? = null,
    /** The eraser in hand took something off the page. */
    val erased: (() -> Unit)? = null,
    /** The pipette is in hand: the next touch takes the colour under it (null: there is none to take). */
    val pipette: ((color: Int?) -> Unit)? = null,
    /** A finger moved the page with a drawing tool in hand, and no pen was seen: it may have been meant to write. */
    val fingerMoved: (() -> Unit)? = null,
)

/** The quick-scroll thumb of a canvas, dragged with a finger. */
internal interface ScrubHandle {
    /** A finger went down: true when it took the thumb. */
    fun down(x: Float, y: Float): Boolean
    fun move(y: Float)
    fun up()
}

/** The shape of a held stroke, in world coordinates (corner to corner), drawn instead of the stroke while the pen is still down. */
internal data class ShapePreview(val line: List<Vec>, val brush: InkBrush)

/**
 * All canvas input in one place, no mode buttons:
 * - stylus tip draws (or erases with the eraser tool), the pen's eraser end erases, its side button held does what
 *   [InputPrefs.button] says (erases, unless set otherwise);
 * - on canvases (a [viewport] or pen [gestures]) a finger draws only if it may ([InputPrefs.fingerWrites]), while no stylus
 *   was seen on this screen ([StylusTracker.fingerDraws]) and the touch is neither a palm ([PalmFilter]) nor cancelled
 *   by the system; otherwise it pans. Review answer cells keep the 5-second stylus window;
 * - touches where the writing hand rests while the pen is down or near ([RestingHand]) do nothing;
 * - two fingers always pan and zoom (when the canvas has a [viewport]);
 * - with a [viewport], a quick two-finger tap undoes, a three-finger tap redoes and a four-finger tap calls [onFocusTap]
 *   ([TapGestures]);
 * - a double tap of the pen's tip calls [onPenCall] ([PenDoubleTap]): what its first half made waits until it is known
 *   not to be one ([Held]), so neither dot is stored; two presses of the pen's button call [onPenButton];
 * - [reading]: the pen and the fingers only move the view, a tap calls [onReadTap];
 * - one eraser drag is one undo step ([InkLayer.beginErase]);
 * - with the lasso, a touch on the selection or its handles ([SelectionHandles]) moves, scales or turns it; the drag
 *   is shown live through [InkLayer.liveTransform] and becomes one undo step when it ends;
 * - holding the pen still for [StraightLine.HOLD_MS] at the end of a stroke makes a clean shape of it, if it looks like one
 *   ([Shapes], canvases with a [viewport]); until the pen lifts it resizes and turns the shape;
 * - a quick zigzag of a pen over ink erases it ([Gestures]);
 * - «Вставить место» ([ToolKind.SPACE]): a line, dragged down or up with everything below it ([SpaceHost]);
 * - a two-finger fling past 30 % of the width, with the page edge in view, calls [onPageSwipe] (pages of notebooks).
 */
internal class InkInputHandler(
    private val view: InProgressStrokesView,
) : View.OnTouchListener, View.OnHoverListener, InProgressStrokesFinishedListener {
    var layer: InkLayer? = null
    var viewport: Viewport? = null
    var tool: ToolSelection = ToolSelection()
        set(t) {
            // a line that waits to be dragged goes with its tool
            if (t.kind != ToolKind.SPACE && field.kind == ToolKind.SPACE && spacePointer < 0) layer?.space = null
            field = t
        }
    /** The tool before [tool] (for the pen's button). */
    var previous: ToolSelection = ToolSelection()
    var prefs: InputPrefs = InputPrefs()
    /**
     * The colour the stroke being written is shown in (its own surface is not drawn through the canvas's filters), when the page
     * is drawn inverted; null: as stored. The stroke keeps its real colour.
     */
    var inkColor: ((Int) -> Int)? = null
    var enabled: Boolean = true

    /** Navigation (pan, pinch) only: no drawing, erasing, selecting or tap undo/redo. */
    var readOnly: Boolean = false
    /** «Только чтение»: like [readOnly], and the pen moves the view too. */
    var reading: Boolean = false
    /** Pen gestures (scratch-out to erase). Off where every stroke is an answer (review cells). */
    var gestures: Boolean = false
    var lasso: LassoSettings = LassoSettings()
    /** «Вставить место»; null where there is none. */
    var space: SpaceHost? = null
    /** Mode and size of the eraser; the radius is [EraserSize.radiusDp] on screen at any zoom. */
    var eraser: EraserSettings = EraserSettings()
    /** The eraser circle under the pen (screen px, radius px), null when not erasing. */
    var onEraserCursor: (EraserCursor?) -> Unit = {}
    var onStrokeStarted: () -> Unit = {}
    var onStrokeFinished: () -> Unit = {}
    /** A pan or pinch ended (the viewport changed). */
    var onViewGestureEnd: () -> Unit = {}
    /** A two-finger fling at the page edge: +1 next page, -1 previous. Null where pages do not turn. */
    var onPageSwipe: ((Int) -> Unit)? = null
    /** The shape being held (world coordinates and brush), null when no hold is active. */
    var onShapePreview: (ShapePreview?) -> Unit = {}
    /** A finished «Скотч» gesture: its outline in world coordinates (the rectangle for [MaskGesture.RECT]). */
    var onMask: ((List<androidx.compose.ui.geometry.Offset>, MaskGesture) -> Unit)? = null
    /** A tap with the «Текст» tool (world coordinates). */
    var onText: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null
    /** A tap while [reading] (world coordinates). */
    var onReadTap: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null
    /** A double tap of the pen's tip (screen px). Null: every tap is writing. */
    var onPenCall: ((x: Float, y: Float) -> Unit)? = null
    /** Two presses of the pen's side button, at the pen (screen px). */
    var onPenButton: ((x: Float, y: Float) -> Unit)? = null
    /** A four-finger tap. */
    var onFocusTap: (() -> Unit)? = null
    /** The eraser in hand ([tool]) took something off the page. */
    var onErased: (() -> Unit)? = null
    /** The next touch takes the colour under it. */
    var onPipette: ((Int?) -> Unit)? = null
    var onFingerMoved: (() -> Unit)? = null

    // --- a canvas of several pages (the feed): what is written on is decided where each gesture starts
    /** The target under a screen point; null on a canvas of one page. */
    var pick: ((x: Float, y: Float) -> InkTarget)? = null
    /** A gesture that writes, erases or selects starts on this target. */
    var onTarget: (InkTarget) -> Unit = {}
    /** Any touch: a running fling stops. */
    var onTouched: () -> Unit = {}
    /** A pan or pinch is over, however it ended. */
    var onNavigationEnd: () -> Unit = {}
    /** A pan or pinch ended with this velocity (px/s; 0 when the fingers stood still or zoomed). Null: no flings. */
    var onFling: ((vx: Float, vy: Float) -> Unit)? = null
    /** A two- or three-finger tap (undo, redo); null: undo and redo on the [layer]. */
    var onTap: ((Tap) -> Unit)? = null
    var scrub: ScrubHandle? = null
    private var target: InkTarget? = null
    private var scrubPointer = -1
    private var velocity: VelocityTracker? = null

    /**
     * Points are captured here, straight from the touch events, so the stroke model does not
     * depend on androidx.ink's render-thread callback (which may come late or, on some devices
     * and emulators, not at all). androidx.ink is only used for low-latency drawing.
     */
    private class Capture(val brush: InkBrush, val tool: InkTool, val smoothing: Smoothing, val limit: Float) {
        val points = ArrayList<InkPoint>()

        fun stroke(): InkStroke = InkStroke(points.toList(), tool, brush)
        fun smoothed(): InkStroke = InkStroke(StrokeSmoothing.smooth(points.toList(), smoothing, limit), tool, brush)
    }

    /** What the gesture running now works with: [tool], or what the pen's button or eraser end makes of it. */
    private var inHand = ToolSelection()
    /** The eraser of this gesture is [tool] itself, not the pen's button or other end. */
    private var eraserInHand = false
    /** Fingers that are the hand holding the pen ([RestingHand]). */
    private val hand = HashSet<Int>()
    /** When the pen was last told of. */
    private var penTime = Long.MIN_VALUE / 2
    private val buttonPress = ButtonPress()
    /** The button of a pen that sends it as a key is held. */
    private var keyHeld = false
    private var pipettePointer = -1

    private var capture: Capture? = null

    // after a hold the in-progress stroke is cancelled; this shape, made with the pen at [shapeFrom], follows it
    private var shape: Shape? = null
    private var shapeFrom = Vec(0f, 0f)
    private var shapeTo = Vec(0f, 0f)
    private val density get() = view.resources.displayMetrics.density
    private val holdCheck = Runnable { checkHold() }
    // a pen held still still sends moves (pressure and tilt noise): only a move out of the slop restarts the timer
    private var anchorX = 0f
    private var anchorY = 0f

    private var drawPointer = -1
    private var drawStroke: InProgressStrokeId? = null
    private var erasePointer = -1
    private var eraseLastX = 0f
    private var eraseLastY = 0f
    private var lassoPointer = -1
    // a «Скотч» gesture runs on the lasso path: when it went down, where, and how it turned out once it moved
    private var masking = false
    /** A circle to erase ([EraserMode.AREA]) runs on the lasso path. */
    private var circling = false
    private var maskDownTime = 0L
    private var maskDownX = 0f
    private var maskDownY = 0f
    private var maskGesture = MaskGesture.TAP
    // a drag of the lasso selection: which handle, where it started, and the selection's bounds then
    private var movePointer = -1
    private var moveHandle = Handle.NONE
    private var moveStart = androidx.compose.ui.geometry.Offset.Zero
    private var moveBounds: app.wanki.ink.InkRect? = null

    // «Вставить место»: where the line was drawn
    private var spacePointer = -1
    private var spaceY = 0f
    private var spaceDragged = false

    // a tap with the «Текст» tool, or while reading
    private var tapPointer = -1
    private var tapDownX = 0f
    private var tapDownY = 0f
    private var tapDownTime = 0L

    /** What the first half of a possible double tap made: [commit] when it turns out to be writing, [drop] when not. */
    private class Held(val layer: InkLayer, val erase: Boolean, val stroke: InProgressStrokeId?, val commit: () -> Unit, val drop: () -> Unit) {
        /** androidx.ink has handed the stroke over; it stays on screen until it is in the layer. */
        var rendered = false
    }

    private var held: Held? = null
    private val heldTimeout = Runnable { commitHeld() }
    private val penTaps by lazy { PenDoubleTap(PenDoubleTap.SLOP_DP * density, PenDoubleTap.REACH_DP * density) }
    /** The pen contact [penTaps] follows. */
    private var penPointer = -1
    private val hoverButton = ButtonDoublePress()
    private val keyButton = ButtonDoublePress()
    private var penX = Float.NaN
    private var penY = Float.NaN

    // finger navigation
    private var panPointer = -1
    private var lastX = 0f
    private var lastY = 0f
    private var pinching = false
    private var lastSpan = 0f
    private var lastFx = 0f
    private var lastFy = 0f

    // page fling: where the two-finger gesture started
    private var startFx = 0f
    private var startFy = 0f
    private var startSpan = 0f
    private var startScale = 1f
    private var startOx = 0f
    private var startOy = 0f
    private var startEdgeNext = false
    private var startEdgePrev = false

    private val taps by lazy { TapGestures(slopPx = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()) }

    /** Canvases (pages, boards, notes) follow the per-screen pen rule; review cells keep the time window. */
    private val canvasRules: Boolean get() = viewport != null || gestures

    override fun onHover(v: View, event: MotionEvent): Boolean {
        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            StylusTracker.onStylusEvent(event.eventTime)
            trackButton(event)
        }
        return false
    }

    /** The side button of a pen over the screen, pressed while nothing is drawn. */
    fun onGenericMotion(event: MotionEvent): Boolean {
        val button = event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS || event.actionMasked == MotionEvent.ACTION_BUTTON_RELEASE
        if (button && event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) trackButton(event)
        return false
    }

    /** Everything the canvas hands on to the screen. */
    fun setCalls(c: CanvasCalls) {
        onPenCall = c.penTap
        onPenButton = c.penButton
        onFocusTap = c.focus
        onErased = c.erased
        onPipette = c.pipette
        onFingerMoved = c.fingerMoved
        if (c.penButton != null) PenKeys.put(this) else PenKeys.remove(this)
    }

    private fun trackButton(e: MotionEvent) {
        penX = e.x
        penY = e.y
        penTime = e.eventTime
        val down = e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0
        val twice = hoverButton.state(down, e.eventTime)
        if (prefs.button == PenButton.UNDO && onPenButton != null) pressButton(down)
        else if (twice) onPenButton?.invoke(penX, penY)
    }

    /** The pen's button undoes: once for every press. */
    private fun pressButton(down: Boolean) {
        if (!buttonPress.state(down) || !enabled || reading) return
        if (drawStroke != null || shape != null || erasePointer >= 0 || movePointer >= 0 || spacePointer >= 0) return
        val onTap = onTap
        if (onTap != null) onTap(Tap.TWO_FINGER) else if (!readOnly) layer?.undo()
    }

    private fun buttonHeld(e: MotionEvent): Boolean = keyHeld || (e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0

    /** The key of the pen's button will not be told of again: its release would go to another window. */
    fun releaseButtonKey() {
        if (!keyHeld) return
        keyHeld = false
        keyButton.reset(false)
        buttonPress.state(false)
    }

    /** The side button of a pen that sends it as a key ([PenKeys]); true when it is taken. */
    fun onButtonKey(down: Boolean, t: Long): Boolean {
        val call = onPenButton ?: return false
        keyHeld = down
        val twice = keyButton.state(down, t)
        if (prefs.button == PenButton.UNDO) pressButton(down)
        else if (twice) {
            val seen = !penX.isNaN()
            call(if (seen) penX else view.width / 2f, if (seen) penY else view.height / 2f)
        }
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, event: MotionEvent): Boolean {
        // Always consume so a pen landing while the palm already rests on the screen still arrives.
        if (onFling != null) trackVelocity(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) hand.clear()
                trackTapDown(event)
                onDown(v, event)
            }
            MotionEvent.ACTION_MOVE -> { trackTapMove(event); trackPenMove(event); onMove(event) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val tap = trackTapUp(event)
                onUp(event)
                // a pen stroke, eraser drag or move still open: undo now would race it, drop the tap
                val busy = drawStroke != null || shape != null || erasePointer >= 0 || movePointer >= 0 || spacePointer >= 0
                val onTap = onTap
                if (tap != null && enabled && !busy) {
                    if (tap == Tap.FOUR_FINGER) onFocusTap?.invoke()
                    else if (reading) Unit
                    else if (onTap != null) onTap(tap)
                    else if (!readOnly) layer?.let { if (tap == Tap.TWO_FINGER) it.undo() else it.redo() }
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                taps.reset()
                hand.clear()
                pipettePointer = -1
                keyHeld = false
                cancelAll(event)
                penPointer = -1
                penTaps.cancel(event.eventTime)
                commitHeld()
            }
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            velocity?.recycle()
            velocity = null
        }
        return true
    }

    private fun trackVelocity(e: MotionEvent) {
        val v = velocity ?: VelocityTracker.obtain().also { velocity = it }
        v.addMovement(e)
    }

    /** The mean velocity of the event's fingers (px/s); zero when slower than the system's fling. */
    private fun flingVelocity(e: MotionEvent): Pair<Float, Float> {
        val v = velocity ?: return 0f to 0f
        val config = ViewConfiguration.get(view.context)
        v.computeCurrentVelocity(1000, config.scaledMaximumFlingVelocity.toFloat())
        val ids = (0 until e.pointerCount).filter { reading || isFinger(e.getToolType(it)) }.map(e::getPointerId).filter { it !in hand }
        if (ids.isEmpty()) return 0f to 0f
        val vx = ids.sumOf { v.getXVelocity(it).toDouble() }.toFloat() / ids.size
        val vy = ids.sumOf { v.getYVelocity(it).toDouble() }.toFloat() / ids.size
        return if (hypot(vx, vy) < config.scaledMinimumFlingVelocity) 0f to 0f else vx to vy
    }

    /** On a canvas of several pages: the page under the point becomes the one this gesture works on, unless one is running. */
    private fun retarget(x: Float, y: Float) {
        val pick = pick ?: return
        if (drawStroke != null || shape != null || erasePointer >= 0 || lassoPointer >= 0 || movePointer >= 0 || spacePointer >= 0) return
        val t = pick(x, y)
        target = t
        layer = t.layer
        viewport = t.viewport
        readOnly = !t.writable || t.layer == null
        onMask = t.onMask
        onText = t.onText
        onReadTap = t.onReadTap
        space = t.space
    }

    /** A pen (or mouse) pointer anywhere in the event: fingers next to it are a resting hand, not a tap. */
    private fun hasNonFinger(e: MotionEvent) = (0 until e.pointerCount).any { !isFinger(e.getToolType(it)) }

    private fun trackTapDown(e: MotionEvent) {
        if (viewport == null) return
        val i = e.actionIndex
        if (isFinger(e.getToolType(i)) && !isPalm(e, i) && !hasNonFinger(e) && !restsAt(e, i)) taps.onDown(e.getPointerId(i), e.getX(i), e.getY(i), e.eventTime)
        else taps.reset() // a pen or a palm in the gesture: not a tap
    }

    private fun trackTapMove(e: MotionEvent) {
        if (viewport == null) return
        if (hasNonFinger(e)) { taps.reset(); return }
        for (i in 0 until e.pointerCount) if (isFinger(e.getToolType(i))) taps.onMove(e.getPointerId(i), e.getX(i), e.getY(i))
    }

    private fun trackTapUp(e: MotionEvent): Tap? {
        if (viewport == null) return null
        if (isCanceled(e) || hasNonFinger(e)) { taps.reset(); return null }
        return taps.onUp(e.getPointerId(e.actionIndex), e.eventTime)
    }

    private fun isPalm(e: MotionEvent, i: Int) = PalmFilter.isPalm(e.getTouchMajor(i), view.resources.displayMetrics.density)

    private fun isFinger(type: Int) = type == MotionEvent.TOOL_TYPE_FINGER || type == MotionEvent.TOOL_TYPE_UNKNOWN
    private fun isCanceled(e: MotionEvent) =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && (e.flags and MotionEvent.FLAG_CANCELED) != 0

    /** The indices of the fingers in the event, without the hand that holds the pen. */
    private fun fingers(e: MotionEvent): List<Int> = (0 until e.pointerCount).filter { isFinger(e.getToolType(it)) && e.getPointerId(it) !in hand }

    private fun fingerCount(e: MotionEvent) = fingers(e).size

    /** The touch is where the hand that holds the pen rests, and the pen is down or near. */
    private fun restsAt(e: MotionEvent, i: Int): Boolean {
        if (viewport == null || penX.isNaN()) return false
        if (!hasNonFinger(e) && e.eventTime - penTime !in 0..RestingHand.WINDOW_MS) return false
        return RestingHand.covers(e.getX(i) - penX, e.getY(i) - penY, prefs.leftHanded, density)
    }

    private fun onDown(v: View, e: MotionEvent) {
        val i = e.actionIndex
        val type = e.getToolType(i)
        val id = e.getPointerId(i)
        if (type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER) StylusTracker.onStylusEvent(e.eventTime)
        Log.d(TAG, "down type=$type enabled=$enabled layer=${layer != null} stylusActive=${StylusTracker.isStylusActive(e.eventTime)}")
        if (!enabled) return
        onTouched()

        if (onPipette != null && viewport != null) {
            if (pipettePointer < 0) pipettePointer = id
            return
        }
        if (reading && viewport != null) {
            startReading(e, i, id)
            return
        }
        val stylusLike = type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER || type == MotionEvent.TOOL_TYPE_MOUSE
        if (stylusLike) {
            trackPenDown(e, i, id, type)
            if (readOnly && pick == null) return
            // the pen wins over a finger stroke or gesture that was probably the palm
            cancelDraw(e)
            cancelFingerErase(e)
            cancelFingerSelect(e)
            endNavigation()
            onTouched() // a pull the palm was making goes back at once, not under the pen
            retarget(e.getX(i), e.getY(i))
            if (readOnly) return
            target?.let(onTarget)
            // what rests beside the pen already is its hand
            for (f in 0 until e.pointerCount) if (isFinger(e.getToolType(f)) && restsAt(e, f)) hand += e.getPointerId(f)
            val held = buttonHeld(e)
            inHand = when {
                type == MotionEvent.TOOL_TYPE_ERASER -> tool.copy(kind = ToolKind.ERASER)
                held -> prefs.button.tool(tool, previous) ?: return
                else -> tool
            }
            eraserInHand = tool.isEraser && !held && type != MotionEvent.TOOL_TYPE_ERASER
            when {
                inHand.isEraser -> startErase(id, e.getX(i), e.getY(i))
                inHand.isLasso -> startLasso(id, e.getX(i), e.getY(i))
                inHand.kind == ToolKind.MASK -> startMask(id, e, i)
                inHand.kind == ToolKind.TEXT -> startTap(e, i, id)
                inHand.kind == ToolKind.SPACE -> startSpace(id, e.getX(i), e.getY(i))
                else -> startDraw(v, e, id)
            }
            return
        }
        if (!isFinger(type)) return
        if (scrubPointer >= 0) return
        if (restsAt(e, i)) {
            hand += id
            return
        }
        if (e.pointerCount == 1 && scrub?.down(e.getX(i), e.getY(i)) == true) {
            scrubPointer = id
            return
        }
        retarget(e.getX(i), e.getY(i))

        val nav = viewport != null
        if (nav && fingerCount(e) >= 2) {
            // second finger: this is a pinch/pan, not writing
            if ((drawStroke != null || shape != null) && isFingerPointer(e, drawPointer)) cancelDraw(e)
            cancelFingerErase(e)
            cancelFingerSelect(e)
            if (tapPointer >= 0 && isFingerPointer(e, tapPointer)) tapPointer = -1
            startPinch(e)
            return
        }
        if (drawStroke != null || shape != null || erasePointer >= 0 || spacePointer >= 0 || pinching) return
        val fingerDraws = !readOnly && if (canvasRules) prefs.fingerWrites && StylusTracker.fingerDraws() && !isPalm(e, i) && !isCanceled(e)
        else !StylusTracker.isStylusActive(e.eventTime)
        if (!fingerDraws) {
            if (nav) startPan(id, e.getX(i), e.getY(i))
            // «Текст»: a finger's tap still places a block (the keyboard writes it, not the finger)
            if (tool.kind == ToolKind.TEXT && !readOnly && e.pointerCount == 1) {
                target?.let(onTarget)
                if (onText != null) startTap(e, i, id)
            }
            return
        }
        target?.let(onTarget)
        inHand = tool
        eraserInHand = tool.isEraser
        when {
            tool.isEraser -> startErase(id, e.getX(i), e.getY(i))
            tool.isLasso -> startLasso(id, e.getX(i), e.getY(i))
            tool.kind == ToolKind.MASK -> startMask(id, e, i)
            tool.kind == ToolKind.SPACE -> startSpace(id, e.getX(i), e.getY(i))
            tool.kind == ToolKind.TEXT -> {
                if (nav) startPan(id, e.getX(i), e.getY(i))
                startTap(e, i, id)
            }
            else -> startDraw(v, e, id)
        }
    }

    /** «Только чтение»: one pointer of any kind scrolls and taps, two zoom. */
    private fun startReading(e: MotionEvent, i: Int, id: Int) {
        val type = e.getToolType(i)
        if (scrubPointer >= 0) return
        if (e.pointerCount == 1 && isFinger(type) && scrub?.down(e.getX(i), e.getY(i)) == true) {
            scrubPointer = id
            return
        }
        // a hand resting beside the pen that scrolls
        if (panPointer >= 0 && !isFingerPointer(e, panPointer)) return
        if (!isFinger(type)) endNavigation() // the pen wins over a palm that was panning
        retarget(e.getX(i), e.getY(i))
        if (isFinger(type) && fingerCount(e) >= 2) {
            tapPointer = -1
            startPinch(e)
            return
        }
        if (pinching) return
        startPan(id, e.getX(i), e.getY(i))
        startTap(e, i, id)
    }

    private fun startTap(e: MotionEvent, i: Int, id: Int) {
        tapPointer = id
        tapDownX = e.getX(i)
        tapDownY = e.getY(i)
        tapDownTime = e.eventTime
        if (!reading) layer?.clearSelection()
    }

    /** Where the contact that just lifted tapped (world coordinates); null when it moved or took long. */
    private fun tapPoint(e: MotionEvent): androidx.compose.ui.geometry.Offset? {
        val i = e.actionIndex
        if (isCanceled(e) || e.eventTime - tapDownTime > TAP_MS) return null
        if (hypot(e.getX(i) - tapDownX, e.getY(i) - tapDownY) > ViewConfiguration.get(view.context).scaledTouchSlop) return null
        // a page under a moving view: the point is where the finger went down
        return world(tapDownX, tapDownY)
    }

    // --- a double tap of the pen

    private fun trackPenDown(e: MotionEvent, i: Int, id: Int, type: Int) {
        penX = e.getX(i)
        penY = e.getY(i)
        penTime = e.eventTime
        val button = buttonHeld(e)
        hoverButton.reset(button)
        // a pen that tells of its button only while it touches
        if (prefs.button == PenButton.UNDO) { if (type == MotionEvent.TOOL_TYPE_STYLUS) pressButton(button) } else buttonPress.state(button)
        if (type != MotionEvent.TOOL_TYPE_STYLUS || button || onPenCall == null || viewport == null) {
            penPointer = -1
            penTaps.cancel(e.eventTime)
            commitHeld()
            return
        }
        penPointer = id
        // while this may be the second tap, what the first one made waits
        if (penTaps.down(penX, penY, e.eventTime)) view.removeCallbacks(heldTimeout) else commitHeld()
    }

    private fun trackPenMove(e: MotionEvent) {
        val pen = (0 until e.pointerCount).firstOrNull { !isFinger(e.getToolType(it)) }
        if (pen != null) {
            penTime = e.eventTime
            penX = e.getX(pen)
            penY = e.getY(pen)
        }
        if (penPointer < 0) return
        val i = e.findPointerIndex(penPointer)
        if (i < 0) return
        penX = e.getX(i)
        penY = e.getY(i)
        // writing after all: the first tap was writing too
        if (!penTaps.move(penX, penY, e.eventTime)) commitHeld()
    }

    private fun trackPenUp(e: MotionEvent): PenTap {
        val i = e.actionIndex
        if (!isFinger(e.getToolType(i))) {
            penTime = e.eventTime
            penX = e.getX(i)
            penY = e.getY(i)
        }
        if (penPointer < 0 || e.getPointerId(i) != penPointer) return PenTap.NONE
        penPointer = -1
        if (isCanceled(e)) {
            penTaps.cancel(e.eventTime)
            commitHeld()
            return PenTap.NONE
        }
        val tap = penTaps.up(e.getX(i), e.getY(i), e.eventTime)
        if (tap != PenTap.DOUBLE) commitHeld()
        return tap
    }

    private fun hold(h: Held) {
        commitHeld()
        held = h
        h.layer.waiting = { commitHeld() }
        view.postDelayed(heldTimeout, PenDoubleTap.WINDOW_MS + HELD_MARGIN_MS)
    }

    private fun takeHeld(): Held? {
        view.removeCallbacks(heldTimeout)
        val h = held ?: return null
        held = null
        h.layer.waiting = null
        return h
    }

    private fun commitHeld() {
        val h = takeHeld() ?: return
        h.commit()
        if (h.rendered && h.stroke != null) view.removeFinishedStrokes(setOf(h.stroke))
    }

    private fun dropHeld() {
        val h = takeHeld() ?: return
        h.drop()
        if (h.rendered && h.stroke != null) view.removeFinishedStrokes(setOf(h.stroke))
    }

    private fun isFingerPointer(e: MotionEvent, pointerId: Int): Boolean {
        val idx = e.findPointerIndex(pointerId)
        return idx >= 0 && isFinger(e.getToolType(idx))
    }

    private fun onMove(e: MotionEvent) {
        if (scrubPointer >= 0) {
            val i = e.findPointerIndex(scrubPointer)
            if (i >= 0) scrub?.move(e.getY(i))
            return
        }
        if (movePointer >= 0) {
            val i = e.findPointerIndex(movePointer)
            val b = moveBounds
            if (i >= 0 && b != null) {
                val m = SelectionHandles.transform(moveHandle, b, moveStart, world(e.getX(i), e.getY(i)))
                val limits = target?.moveLimits?.takeIf { moveHandle == Handle.MOVE }
                layer?.transformSelection(if (limits != null) FeedSelection.limit(m, b, limits) else m)
            }
            return
        }
        if (spacePointer >= 0) {
            val i = e.findPointerIndex(spacePointer)
            if (i >= 0) moveSpace(e.getY(i))
            return
        }
        if (lassoPointer >= 0) {
            val i = e.findPointerIndex(lassoPointer)
            if (i >= 0 && masking) moveMask(e.getX(i), e.getY(i), e.eventTime)
            else if (i >= 0 && !circling && lasso.mode == LassoMode.RECT) layer?.lasso = rectangle(lassoFrom, world(e.getX(i), e.getY(i)))
            else if (i >= 0) layer?.let { l -> l.lasso = l.lasso.orEmpty() + world(e.getX(i), e.getY(i)) }
            return
        }
        if (erasePointer >= 0) {
            val i = e.findPointerIndex(erasePointer)
            if (i >= 0) erase(e.getX(i), e.getY(i))
        }
        if (shape != null) {
            val di = e.findPointerIndex(drawPointer)
            if (di >= 0) moveShape(e, di)
        }
        drawStroke?.let { s ->
            val di = e.findPointerIndex(drawPointer)
            if (canvasRules && di >= 0 && isFinger(e.getToolType(di)) && isPalm(e, di)) {
                // the "finger" spread into a palm: drop the stroke
                cancelDraw(e)
                return@let
            }
            if (di >= 0) {
                capture?.let { addPoints(it, e, drawPointer, historical = true) }
                view.addToStroke(e, drawPointer, s)
                capture?.points?.lastOrNull()?.let { p ->
                    val slop = SLOP_DP * density / (viewport?.scale ?: 1f)
                    if (hypot(p.x - anchorX, p.y - anchorY) > slop) scheduleHold()
                }
            }
        }
        val vp = viewport ?: return
        if (pinching && fingerCount(e) >= 2) {
            val (fx, fy, span) = pinchGeometry(e)
            val zoom = if (lastSpan > 1f) span / lastSpan else 1f
            vp.transform(fx - lastFx, fy - lastFy, zoom, fx, fy)
            lastFx = fx; lastFy = fy; lastSpan = span
        } else if (panPointer >= 0) {
            val i = e.findPointerIndex(panPointer)
            if (i >= 0) {
                vp.transform(e.getX(i) - lastX, e.getY(i) - lastY, 1f, 0f, 0f)
                lastX = e.getX(i); lastY = e.getY(i)
                lastFx = lastX; lastFy = lastY
            }
        }
    }

    private fun onUp(e: MotionEvent) {
        val id = e.getPointerId(e.actionIndex)
        if (id == scrubPointer) {
            scrubPointer = -1
            scrub?.up()
            return
        }
        if (id == pipettePointer) {
            pipettePointer = -1
            if (!isCanceled(e)) onPipette?.let { Pipette.take(view, e.getX(e.actionIndex), e.getY(e.actionIndex), it) }
            return
        }
        val penTap = trackPenUp(e)
        if (hand.remove(id)) return
        if (id == tapPointer) {
            tapPointer = -1
            val at = tapPoint(e)
            val l = layer
            if (at != null) when {
                reading -> onReadTap?.invoke(at)
                penTap == PenTap.DOUBLE -> dropHeld()
                penTap == PenTap.FIRST && l != null -> onText?.let { text -> hold(Held(l, false, null, { text(at) }, {})) }
                else -> onText?.invoke(at)
            }
        }
        if (id == movePointer) {
            movePointer = -1
            if (isCanceled(e)) layer?.cancelTransform() else {
                layer?.endTransform()
                onStrokeFinished()
            }
        }
        if (id == lassoPointer) {
            lassoPointer = -1
            layer?.let { l ->
                val around = l.lasso.orEmpty()
                l.lasso = null
                if (circling) { if (!isCanceled(e) && l.eraseInside(around, eraser.target)) erasedSome() }
                else if (masking) { if (!isCanceled(e)) onMask?.invoke(around, maskGesture) }
                else {
                    l.selectInside(around, lasso)
                    if (!l.hasSelection && !isCanceled(e)) l.circled = areaOf(around)
                }
            }
        }
        if (id == spacePointer) {
            spacePointer = -1
            if (isCanceled(e)) space?.cancel() else {
                space?.end()
                onStrokeFinished()
            }
        }
        if (id == erasePointer) liftEraser(penTap)
        if (id == drawPointer && shape != null) {
            if (isCanceled(e)) clearShape() else commitShape(e)
            drawPointer = -1
        }
        if (id == drawPointer) {
            view.removeCallbacks(holdCheck)
            drawStroke?.let { s ->
                if (isCanceled(e)) {
                    view.cancelStroke(s, e)
                    capture = null
                } else if (penTap == PenTap.DOUBLE) {
                    view.cancelStroke(s, e)
                    capture = null
                    dropHeld()
                } else if (penTap == PenTap.FIRST) {
                    view.finishStroke(e, drawPointer, s)
                    holdCapture(s)
                } else {
                    capture?.let { addPoints(it, e, drawPointer, historical = true) }
                    view.finishStroke(e, drawPointer, s)
                    commitCapture()
                }
            }
            drawStroke = null
            drawPointer = -1
        }
        if (id == panPointer) {
            panPointer = -1
            val moved = hypot(lastX - startFx, lastY - startFy) > ViewConfiguration.get(view.context).scaledTouchSlop
            if (moved && !reading && !readOnly && tool.kind.draws && !prefs.fingerWrites && !StylusTracker.stylusSeen) onFingerMoved?.invoke()
            val swipe = if (reading && !isCanceled(e)) pageSwipe() else 0
            if (swipe == 0) onViewGestureEnd()
            onNavigationEnd()
            val (vx, vy) = if (isCanceled(e)) 0f to 0f else flingVelocity(e)
            onFling?.invoke(vx, vy)
            if (swipe != 0) onPageSwipe?.invoke(swipe)
        }
        val leaving = if (isFinger(e.getToolType(e.actionIndex))) 1 else 0
        if (pinching && (e.actionMasked == MotionEvent.ACTION_UP || fingerCount(e) - leaving < 2)) {
            val swipe = if (e.actionMasked == MotionEvent.ACTION_CANCEL) 0 else pageSwipe()
            val zoomed = startSpan < 1f || lastSpan / startSpan !in 0.9f..1.1f
            endNavigation(keepView = swipe != 0)
            val (vx, vy) = if (zoomed || isCanceled(e)) 0f to 0f else flingVelocity(e)
            onFling?.invoke(vx, vy)
            if (swipe != 0) onPageSwipe?.invoke(swipe)
        }
        if (penTap == PenTap.DOUBLE) {
            dropHeld()
            onPenCall?.invoke(e.getX(e.actionIndex), e.getY(e.actionIndex))
        }
    }

    private fun cancelAll(e: MotionEvent) {
        tapPointer = -1
        if (scrubPointer >= 0) { scrubPointer = -1; scrub?.up() }
        cancelDraw(e)
        drawPointer = -1
        if (movePointer >= 0) { movePointer = -1; layer?.cancelTransform() }
        if (spacePointer >= 0) { spacePointer = -1; space?.cancel() }
        lassoPointer = -1
        layer?.lasso = null
        finishErase()
        endNavigation()
    }

    private fun world(x: Float, y: Float): androidx.compose.ui.geometry.Offset {
        val vp = viewport
        return androidx.compose.ui.geometry.Offset(vp?.toWorldX(x) ?: x, vp?.toWorldY(y) ?: y)
    }

    private fun startLasso(pointerId: Int, x: Float, y: Float) {
        val l = layer ?: return
        val w = world(x, y)
        val b = l.selectionBounds()
        val handle = if (b == null) Handle.NONE else SelectionHandles.hit(w.x, w.y, b, viewport?.scale ?: 1f, TOUCH_DP * density)
        if (handle != Handle.NONE) {
            // the selection or one of its handles: move, scale or turn it
            movePointer = pointerId
            moveHandle = handle
            moveStart = w
            moveBounds = b
            l.beginTransform()
            return
        }
        masking = false
        circling = false
        lassoPointer = pointerId
        lassoFrom = w
        layer?.let { it.clearSelection(); it.lasso = listOf(w) }
    }

    /** Where a rectangle of the lasso began. */
    private var lassoFrom = androidx.compose.ui.geometry.Offset.Zero

    private fun rectangle(a: androidx.compose.ui.geometry.Offset, b: androidx.compose.ui.geometry.Offset) =
        listOf(a, androidx.compose.ui.geometry.Offset(b.x, a.y), b, androidx.compose.ui.geometry.Offset(a.x, b.y), a)

    /** What a lasso with nothing in it circled; null when it was a tap or a slip. */
    private fun areaOf(around: List<androidx.compose.ui.geometry.Offset>): app.wanki.ink.InkRect? {
        if (around.size < 3) return null
        val r = app.wanki.ink.InkRect(around.minOf { it.x }, around.minOf { it.y }, around.maxOf { it.x }, around.maxOf { it.y })
        val least = TOUCH_DP / 2 * density / (viewport?.scale ?: 1f)
        return r.takeIf { it.width >= least && it.height >= least }
    }

    // --- «Вставить место»

    private fun startSpace(pointerId: Int, x: Float, y: Float) {
        val l = layer ?: return
        val host = space ?: return
        val at = world(x, y).y
        // a line drawn before waits: a touch near it goes on with it
        spaceY = l.space?.y?.takeIf { kotlin.math.abs(it - at) <= TOUCH_DP / 2 * density / (viewport?.scale ?: 1f) } ?: at
        spacePointer = pointerId
        spaceDragged = false
        tapDownY = y
        host.begin(spaceY)
    }

    /** Drawing the line sideways does not move it: only past the slop it goes with the pen. */
    private fun moveSpace(y: Float) {
        val slop = SPACE_SLOP_DP * density
        if (!spaceDragged) {
            if (abs(y - tapDownY) < slop) return
            spaceDragged = true
        }
        val past = y - tapDownY - if (y > tapDownY) slop else -slop
        val inside = abs(y - tapDownY) < slop
        space?.move(if (inside) 0f else past / (viewport?.scale ?: 1f))
    }

    /** [EraserMode.AREA]: what is circled goes when the pen lifts. */
    private fun startCircle(pointerId: Int, x: Float, y: Float) {
        val l = layer ?: return
        masking = false
        circling = true
        lassoPointer = pointerId
        l.clearSelection()
        l.lasso = listOf(world(x, y))
    }

    private fun startMask(pointerId: Int, e: MotionEvent, i: Int) {
        val l = layer ?: return
        if (onMask == null) return
        masking = true
        circling = false
        maskGesture = MaskGesture.TAP
        maskDownTime = e.eventTime
        maskDownX = e.getX(i)
        maskDownY = e.getY(i)
        lassoPointer = pointerId
        l.clearSelection()
        l.lasso = listOf(world(maskDownX, maskDownY))
    }

    /** Out of the slop it becomes a rectangle, or a polygon when the finger or pen was held still first ([StraightLine.HOLD_MS]). */
    private fun moveMask(x: Float, y: Float, time: Long) {
        val l = layer ?: return
        if (maskGesture == MaskGesture.TAP) {
            if (hypot(x - maskDownX, y - maskDownY) <= SLOP_DP * density) return
            maskGesture = if (time - maskDownTime >= StraightLine.HOLD_MS) MaskGesture.POLYGON else MaskGesture.RECT
        }
        val p = world(x, y)
        if (maskGesture == MaskGesture.POLYGON) l.lasso = l.lasso.orEmpty() + p
        else {
            val a = world(maskDownX, maskDownY)
            l.lasso = listOf(a, androidx.compose.ui.geometry.Offset(p.x, a.y), p, androidx.compose.ui.geometry.Offset(a.x, p.y), a)
        }
    }

    private fun startDraw(v: View, e: MotionEvent, pointerId: Int) {
        val l = layer ?: return
        // inside a scrolling list (note blocks) the stroke must not turn into a scroll
        v.parent?.requestDisallowInterceptTouchEvent(true)
        l.clearSelection()
        v.requestUnbufferedDispatch(e)
        val scale = viewport?.scale ?: 1f
        val index = e.findPointerIndex(pointerId)
        val brush = inHand.brush().let { b ->
            val sized = if (prefs.sizeOnScreen && viewport != null) b.copy(size = b.size / scale) else b
            if (b.kind != BrushKind.PENCIL || index < 0 || e.getToolType(index) != MotionEvent.TOOL_TYPE_STYLUS) sized
            else sized.copy(color = PencilShade.color(b.color, e.getAxisValue(MotionEvent.AXIS_TILT, index)))
        }
        val toWorld: Matrix = viewport?.screenToWorld() ?: Matrix()
        val strokeId = view.startStroke(e, pointerId, StrokeConversion.brush(inkColor?.let { f -> brush.copy(color = f(brush.color)) } ?: brush), toWorld)
        if (l.timeBaseUptime < 0) l.timeBaseUptime = e.eventTime
        val smoothing = inHand.traits.smoothing
        capture = Capture(brush, toolOf(e.getToolType(index)), smoothing, smoothing.reach * density / scale).also { addPoints(it, e, pointerId, historical = false) }
        Log.d(TAG, "stroke start tool=${e.getToolType(e.findPointerIndex(pointerId))}")
        drawStroke = strokeId
        drawPointer = pointerId
        onStrokeStarted()
        scheduleHold()
    }

    /** A still pen sends no moves, so the hold is checked by a timer that every move pushes back. */
    private fun scheduleHold() {
        if (viewport == null || readOnly || !prefs.shapes) return
        capture?.points?.lastOrNull()?.let { anchorX = it.x; anchorY = it.y }
        view.removeCallbacks(holdCheck)
        view.postDelayed(holdCheck, StraightLine.HOLD_MS)
    }

    private fun checkHold() {
        val s = drawStroke ?: return
        val c = capture ?: return
        val vp = viewport ?: return
        val base = layer?.timeBaseUptime?.takeIf { it >= 0 } ?: return
        val scale = vp.scale
        val now = SystemClock.uptimeMillis() - base
        if (!StraightLine.isHeld(c.points, now, SLOP_DP * density / scale, MIN_LENGTH_DP * density / scale)) {
            scheduleHold() // too short or drifted: look again later
            return
        }
        // not a shape: it stays as written, and is looked at again when the pen has moved on
        val found = Shapes.recognize(c.points, SLOP_DP * density / scale, MIN_LENGTH_DP * density / scale) ?: return
        view.cancelStroke(s)
        drawStroke = null
        shape = found
        shapeFrom = c.points.last().let { Vec(it.x, it.y) }
        shapeTo = shapeFrom
        showShape()
    }

    private fun moveShape(e: MotionEvent, i: Int) {
        val w = world(e.getX(i), e.getY(i))
        shapeTo = Vec(w.x, w.y)
        showShape()
    }

    /** The shape as the pen has dragged it; a pen that only trembles changes nothing. */
    private fun draggedShape(): Shape? {
        val s = shape ?: return null
        val still = (shapeTo - shapeFrom).length <= SLOP_DP / 2 * density / (viewport?.scale ?: 1f)
        return if (still) s else s.dragged(shapeFrom, shapeTo)
    }

    private fun showShape() {
        val c = capture ?: return
        val s = draggedShape() ?: return
        onShapePreview(ShapePreview(s.outline(c.brush.size), c.brush))
    }

    private fun clearShape() {
        if (shape == null) return
        shape = null
        onShapePreview(null)
    }

    /** The pen lifted after a hold: the shape replaces the stroke, as one undo step. */
    private fun commitShape(e: MotionEvent) {
        val c = capture
        val l = layer
        val i = e.findPointerIndex(drawPointer)
        if (i >= 0) moveShape(e, i)
        val made = draggedShape()
        clearShape()
        capture = null
        if (c == null || made == null || l == null || c.points.isEmpty()) return
        val base = l.timeBaseUptime.takeIf { it >= 0 } ?: e.eventTime
        l.add(made.stroke(c.stroke(), e.eventTime - base))
        onStrokeFinished()
    }

    private fun cancelDraw(e: MotionEvent) {
        drawStroke?.let { view.cancelStroke(it, e) }
        clearShape()
        view.removeCallbacks(holdCheck)
        capture = null
        drawStroke = null
        drawPointer = -1
    }

    private fun startErase(pointerId: Int, x: Float, y: Float) {
        if (erasePointer >= 0) finishErase()
        if (eraser.mode == EraserMode.AREA) {
            startCircle(pointerId, x, y)
            return
        }
        erasePointer = pointerId
        // the second touch of a possible double tap goes on with the drag the first one began
        val goesOn = held?.let { it.erase && it.layer === layer } == true
        if (goesOn) takeHeld() else {
            commitHeld()
            layer?.beginErase()
        }
        onStrokeStarted()
        erase(x, y, first = true)
    }

    /** Erases from the previous sample to this one (a capsule, so a fast drag leaves no gaps). */
    private fun erase(sx: Float, sy: Float, first: Boolean = false) {
        val l = layer ?: return
        val vp = viewport
        val px = eraser.size.radiusDp * view.resources.displayMetrics.density
        val (fromX, fromY) = if (first) sx to sy else eraseLastX to eraseLastY
        val a = world(fromX, fromY)
        val b = world(sx, sy)
        val radius = px / (vp?.scale ?: 1f)
        val target = eraser.target
        if (target.takesInk) l.eraseAlong(a.x, a.y, b.x, b.y, radius, eraser.mode, target::takes)
        else l.eraseObjectsAlong(a.x, a.y, b.x, b.y, radius, target::takes)
        eraseLastX = sx
        eraseLastY = sy
        onEraserCursor(EraserCursor(sx, sy, px))
    }

    /** The eraser lifted: the whole drag becomes one undo step. */
    private fun finishErase() {
        if (erasePointer < 0) return
        erasePointer = -1
        onEraserCursor(null)
        if (layer?.endErase() == true) erasedSome()
    }

    private fun erasedSome(byTool: Boolean = eraserInHand) {
        onStrokeFinished()
        if (byTool) onErased?.invoke()
    }

    /** The pen lifted from erasing: half of a double tap takes back what it erased, or waits to be taken back. */
    private fun liftEraser(tap: PenTap) {
        val l = layer
        if (tap == PenTap.NONE || l == null) {
            finishErase()
            return
        }
        erasePointer = -1
        onEraserCursor(null)
        if (tap == PenTap.DOUBLE) l.cancelErase()
        else {
            val byTool = eraserInHand
            hold(Held(l, true, null, commit = { if (l.endErase()) erasedSome(byTool) }, drop = l::cancelErase))
        }
    }

    /** A finger lasso or selection drag that turned out to be a pinch or a tap: drop it without an undo step. */
    private fun cancelFingerSelect(e: MotionEvent) {
        if (spacePointer >= 0 && isFingerPointer(e, spacePointer)) {
            spacePointer = -1
            space?.cancel()
        }
        if (movePointer >= 0 && isFingerPointer(e, movePointer)) {
            movePointer = -1
            layer?.cancelTransform()
        }
        if (lassoPointer >= 0 && isFingerPointer(e, lassoPointer)) {
            lassoPointer = -1
            layer?.lasso = null
        }
    }

    /** A finger eraser drag that turned out to be a pinch, a tap or a palm under the pen: undo it silently. */
    private fun cancelFingerErase(e: MotionEvent) {
        if (erasePointer < 0 || !isFingerPointer(e, erasePointer)) return
        erasePointer = -1
        onEraserCursor(null)
        layer?.cancelErase()
    }

    private fun startPan(pointerId: Int, x: Float, y: Float) {
        panPointer = pointerId
        lastX = x; lastY = y
        // a one-finger page swipe, while reading
        startFx = x; startFy = y
        lastFx = x; lastFy = y
        startSpan = 1f; lastSpan = 1f
        rememberView()
    }

    private fun rememberView() {
        viewport?.let {
            startScale = it.scale; startOx = it.offsetX; startOy = it.offsetY
            startEdgeNext = it.edgeVisible(1); startEdgePrev = it.edgeVisible(-1)
        }
    }

    private fun startPinch(e: MotionEvent) {
        panPointer = -1
        pinching = true
        viewport?.pinching = true
        val (fx, fy, span) = pinchGeometry(e)
        lastFx = fx; lastFy = fy; lastSpan = span
        startFx = fx; startFy = fy; startSpan = span
        rememberView()
    }

    /**
     * +1 / -1 when the finished two-finger gesture was a horizontal fling over 30 % of the width without
     * zooming and with the page edge in that direction in view (the page fits); the view is put back then.
     */
    private fun pageSwipe(): Int {
        if (onPageSwipe == null || !enabled) return 0
        val vp = viewport ?: return 0
        val dx = lastFx - startFx
        val dy = lastFy - startFy
        val zoomed = startSpan < 1f || lastSpan / startSpan !in 0.8f..1.25f
        if (zoomed || abs(dx) < 0.3f * view.width || abs(dx) < 2 * abs(dy)) return 0
        val dir = if (dx < 0) 1 else -1
        if (!(if (dir > 0) startEdgeNext else startEdgePrev)) return 0
        vp.restore(startScale, startOx, startOy)
        return dir
    }

    private fun endNavigation(keepView: Boolean = false) {
        val moved = pinching || panPointer >= 0
        pinching = false
        viewport?.pinching = false
        panPointer = -1
        if (moved && !keepView) onViewGestureEnd()
        if (moved) onNavigationEnd()
    }

    private fun pinchGeometry(e: MotionEvent): Triple<Float, Float, Float> {
        val (a, b) = fingers(e).let { f -> if (f.size >= 2) f[0] to f[1] else 0 to 1 }
        val fx = (e.getX(a) + e.getX(b)) / 2
        val fy = (e.getY(a) + e.getY(b)) / 2
        return Triple(fx, fy, hypot(e.getX(a) - e.getX(b), e.getY(a) - e.getY(b)))
    }

    private fun commitCapture() {
        val c = capture ?: return
        capture = null
        val l = layer ?: return
        if (c.points.isEmpty()) return
        val stroke = c.stroke()
        // markers and highlighters go back and forth to fill
        val scratches = gestures && prefs.scratchOut && c.brush.kind != BrushKind.MARKER && c.brush.kind != BrushKind.HIGHLIGHTER
        if (scratches && Gestures.isScratchOut(stroke)) {
            val erased = l.scratchOut(stroke)
            if (erased > 0) {
                Log.d(TAG, "scratch-out erased $erased strokes")
                onStrokeFinished()
                return
            }
        }
        l.add(c.smoothed())
        Log.d(TAG, "stroke committed: ${c.points.size} points, layer=${l.strokes.size}")
        onStrokeFinished()
    }

    /** The stroke [s] may be the first half of a double tap: it stays on screen as it is until that is known. */
    private fun holdCapture(s: InProgressStrokeId) {
        val c = capture
        val l = layer
        capture = null
        if (c == null || l == null || c.points.isEmpty()) return
        val stroke = c.stroke()
        hold(Held(l, false, s, commit = { l.add(stroke); onStrokeFinished() }, drop = {}))
    }

    private fun addPoints(c: Capture, e: MotionEvent, pointerId: Int, historical: Boolean) {
        val i = e.findPointerIndex(pointerId)
        if (i < 0) return
        val base = layer?.timeBaseUptime?.takeIf { it >= 0 } ?: e.eventTime
        val vp = viewport
        fun add(x: Float, y: Float, t: Long, pressure: Float, tilt: Float, orientation: Float) {
            val wx = vp?.toWorldX(x) ?: x
            val wy = vp?.toWorldY(y) ?: y
            val last = c.points.lastOrNull()
            if (last != null && last.x == wx && last.y == wy) return
            c.points += InkPoint(wx, wy, (t - base).coerceAtLeast(last?.timeMs ?: 0), pressure, tilt, orientation)
        }
        val stylus = e.getToolType(i) == MotionEvent.TOOL_TYPE_STYLUS
        if (historical) {
            for (h in 0 until e.historySize) {
                add(
                    e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalEventTime(h),
                    if (stylus) e.getHistoricalPressure(i, h).coerceIn(0f, 1f) else Float.NaN,
                    if (stylus) e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h) else Float.NaN,
                    if (stylus) normalizeOrientation(e.getHistoricalOrientation(i, h)) else Float.NaN,
                )
            }
        }
        add(
            e.getX(i), e.getY(i), e.eventTime,
            if (stylus) e.getPressure(i).coerceIn(0f, 1f) else Float.NaN,
            if (stylus) e.getAxisValue(MotionEvent.AXIS_TILT, i) else Float.NaN,
            if (stylus) normalizeOrientation(e.getOrientation(i)) else Float.NaN,
        )
    }

    /** MotionEvent orientation is −π..π; storage uses 0..2π. */
    private fun normalizeOrientation(o: Float): Float = if (o < 0) o + (2 * Math.PI).toFloat() else o

    private fun toolOf(type: Int) = when (type) {
        MotionEvent.TOOL_TYPE_STYLUS -> InkTool.STYLUS
        MotionEvent.TOOL_TYPE_FINGER -> InkTool.FINGER
        MotionEvent.TOOL_TYPE_MOUSE -> InkTool.MOUSE
        else -> InkTool.UNKNOWN
    }

    /** The view goes away: no timer may outlive it. */
    fun release() {
        commitHeld()
        PenKeys.remove(this)
        view.removeCallbacks(holdCheck)
        velocity?.recycle()
        velocity = null
    }

    /** androidx.ink finished rendering: our layer already has the stroke, drop the in-progress copy. */
    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
        val h = held?.takeIf { it.stroke in strokes.keys }
        h?.rendered = true
        val done = if (h == null) strokes.keys else strokes.keys - setOfNotNull(h.stroke)
        if (done.isNotEmpty()) view.removeFinishedStrokes(done)
    }

    private companion object {
        const val TAG = "WankiInk"
        const val SLOP_DP = 6f
        const val MIN_LENGTH_DP = 24f
        /** «Вставить место»: how far the pen goes before the line does. */
        const val SPACE_SLOP_DP = 12f
        const val TOUCH_DP = 48f
        const val TAP_MS = 400L
        /** Events come late: a second touch made in time may be told after it. */
        const val HELD_MARGIN_MS = 50L
    }
}

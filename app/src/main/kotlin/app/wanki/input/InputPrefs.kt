package app.wanki.input

/** What the pen's side button does while it is held. */
enum class PenButton { ERASER, LASSO, PREVIOUS, UNDO;

    /** What the pen works with while the button is held; null: the contact does nothing. [previous]: the tool before [tool]. */
    fun tool(tool: ToolSelection, previous: ToolSelection): ToolSelection? = when (this) {
        ERASER -> tool.copy(kind = ToolKind.ERASER)
        LASSO -> tool.copy(kind = ToolKind.LASSO)
        PREVIOUS -> previous
        UNDO -> null
    }

    companion object {
        fun decode(s: String): PenButton = entries.firstOrNull { it.name == s } ?: ERASER
    }
}

/** How a canvas takes the pen and the fingers. The defaults are for canvases other than pages (answers, notes). */
data class InputPrefs(
    val button: PenButton = PenButton.ERASER,
    /** A finger writes (until a pen shows up, [StylusTracker]); otherwise it only moves the page. */
    val fingerWrites: Boolean = true,
    val leftHanded: Boolean = false,
    /** A line is as wide on screen at any zoom. */
    val sizeOnScreen: Boolean = false,
    /** A quick zigzag over ink erases it. */
    val scratchOut: Boolean = true,
    /** Holding the pen still at the end of a stroke makes a clean shape of it. */
    val shapes: Boolean = true,
)

/** A press of the pen's button, once, however often its state is told. Pure. */
class ButtonPress {
    private var down = false

    /** The button's state; true when it was just pressed. */
    fun state(now: Boolean): Boolean {
        val pressed = now && !down
        down = now
        return pressed
    }
}

/** Touches of the hand that holds the pen. Pure. */
object RestingHand {
    /** How long after the pen was last told of (it touches or hovers) a touch may be of its hand. */
    const val WINDOW_MS = 150L
    private const val ABOVE_DP = 48f
    private const val BEFORE_DP = 24f
    private const val BEHIND_DP = 360f
    private const val BELOW_DP = 480f

    /** Whether a touch at ([dx], [dy]) px from the pen's tip is where the writing hand rests: below it, on the hand's side. */
    fun covers(dx: Float, dy: Float, leftHanded: Boolean, density: Float): Boolean {
        val x = (if (leftHanded) -dx else dx) / density
        val y = dy / density
        return x in -BEFORE_DP..BEHIND_DP && y in -ABOVE_DP..BELOW_DP
    }
}

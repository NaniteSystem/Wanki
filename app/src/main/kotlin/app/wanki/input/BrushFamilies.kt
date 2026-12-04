package app.wanki.input

import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.BrushTip
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.behavior.DampingNode
import androidx.ink.brush.behavior.EasingFunction
import androidx.ink.brush.behavior.OutOfRange
import androidx.ink.brush.behavior.ProgressDomain
import androidx.ink.brush.behavior.ResponseNode
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode
import androidx.ink.brush.behavior.ValueNode
import app.wanki.ink.BrushKind
import app.wanki.ink.InkBrush
import app.wanki.ink.LineStyle

/**
 * The androidx.ink family of each pen ([InkBrush]): its tip and what pressure, tilt, speed and the ends of a stroke do to it.
 * The fountain pen, the marker and the slanted highlighter at their usual settings are the stock brushes strokes were always
 * drawn with. Finished ink is rasterized on software canvases, where a stroke has one colour: nothing here may change the
 * colour or opacity along a stroke (the shade of a pencil is in the stroke's colour, `PencilShade`). Thread-safe.
 */
@OptIn(ExperimentalInkCustomBrushApi::class)
object BrushFamilies {
    /** The grain of the pencil, see `InkTextures`. */
    const val PENCIL_TEXTURE = "wanki/pencil"
    /** One repeat of the grain, world units. */
    private const val GRAIN = 40f

    private data class Key(val kind: BrushKind, val style: LineStyle, val pressure: Float, val sharpness: Float, val angle: Int)

    private val families = HashMap<Key, BrushFamily>()

    fun of(b: InkBrush): BrushFamily {
        val key = Key(
            b.kind, if (b.kind.hasLineStyle) b.style else LineStyle.SOLID,
            if (b.kind.feelsPressure) b.pressure else InkBrush.DEFAULT_PRESSURE, if (b.kind.hasSharpness) b.sharpness else 0f, b.angle,
        )
        return synchronized(families) { families.getOrPut(key) { make(key) } }
    }

    private fun make(k: Key): BrushFamily = when {
        k.style == LineStyle.DASHED -> BrushFamily(tip = BrushTip(
            scaleX = 2f, scaleY = 1f, cornerRounding = 0.5f, particleGapDistanceScale = 3.4f,
            behaviors = listOf(BrushBehavior(TargetNode(
                TargetNode.Target.ROTATION_OFFSET_IN_RADIANS, -PI, PI,
                SourceNode(SourceNode.Source.DIRECTION_ABOUT_ZERO_IN_RADIANS, -PI, PI),
            ))),
        ), paint = paint(k.kind))
        k.style == LineStyle.DOTTED -> BrushFamily(tip = BrushTip(scaleX = 1.1f, scaleY = 1.1f, particleGapDistanceScale = 2.4f), paint = paint(k.kind))
        else -> solid(k)
    }

    private fun solid(k: Key): BrushFamily = when (k.kind) {
        BrushKind.MARKER -> StockBrushes.marker()
        BrushKind.HIGHLIGHTER ->
            if (k.angle < 0) StockBrushes.highlighter()
            else BrushFamily(tip = nib(k.angle, 0.12f, rounding = 0.1f), paint = BrushPaint(selfOverlap = SelfOverlap.DISCARD))
        BrushKind.BALLPOINT -> BrushFamily(tip = BrushTip())
        BrushKind.PEN ->
            if (k.pressure == InkBrush.DEFAULT_PRESSURE && k.sharpness == 0f) StockBrushes.pressurePen()
            else BrushFamily(tip = BrushTip(behaviors = listOfNotNull(pressed(1f - 0.8f * k.pressure, 1f + 0.5f * k.pressure, k.pressure)) + pointed(k.sharpness)))
        BrushKind.BRUSH -> BrushFamily(tip = BrushTip(
            behaviors = listOfNotNull(pressed(1f - 0.9f * k.pressure, 1f + 0.7f * k.pressure, k.pressure), hurried()) + pointed(k.sharpness),
        ))
        BrushKind.PENCIL -> BrushFamily(
            tip = BrushTip(behaviors = listOfNotNull(pressed(1f - 0.4f * k.pressure, 1f + 0.2f * k.pressure, k.pressure), leaning())), paint = paint(k.kind),
        )
        BrushKind.CALLIGRAPHY -> BrushFamily(
            tip = nib(if (k.angle < 0) CALLIGRAPHY_ANGLE else k.angle, 0.2f, rounding = 0.3f, listOfNotNull(pressed(1f - 0.3f * k.pressure, 1f + 0.2f * k.pressure, k.pressure))),
        )
    }

    private fun paint(kind: BrushKind): BrushPaint =
        if (kind != BrushKind.PENCIL) BrushPaint()
        else BrushPaint(textureLayers = listOf(BrushPaint.TilingTexture(
            clientTextureId = PENCIL_TEXTURE, sizeX = GRAIN, sizeY = GRAIN, sizeUnit = BrushPaint.TextureLayer.SizeUnit.STROKE_COORDINATES,
        )))

    /** A flat nib, [thin] of its length across. */
    private fun nib(angle: Int, thin: Float, rounding: Float, behaviors: List<BrushBehavior> = emptyList()) =
        BrushTip(scaleX = 1f, scaleY = thin, cornerRounding = rounding, rotationDegrees = angle.toFloat(), behaviors = behaviors)

    /** The pressure takes the size from [least] to [most] of it; null: it changes nothing. */
    private fun pressed(least: Float, most: Float, sensitivity: Float): BrushBehavior? =
        if (sensitivity == 0f) null
        else size(least, most, damped(SourceNode(SourceNode.Source.NORMALIZED_PRESSURE, 0f, 0.9f, OutOfRange.CLAMP)))

    /** Fast strokes are thinner. */
    private fun hurried() = size(1.1f, 0.55f, damped(SourceNode(SourceNode.Source.SPEED_IN_MULTIPLES_OF_BRUSH_SIZE_PER_SECOND, 5f, 250f, OutOfRange.CLAMP)))

    /** A pencil laid down draws with its side. */
    private fun leaning() = size(1f, 3f, SourceNode(SourceNode.Source.TILT_IN_RADIANS, 0.5f, 1.2f, OutOfRange.CLAMP))

    /** The ends grow thin over some widths; a dot stays a dot (at the sharpest, a third of the size). */
    private fun pointed(sharpness: Float): List<BrushBehavior> {
        if (sharpness == 0f) return emptyList()
        val long = 1f + 7f * sharpness
        return listOf(
            size(1f - 0.3f * sharpness, 1f, easeOut(SourceNode(SourceNode.Source.DISTANCE_TRAVELED_IN_MULTIPLES_OF_BRUSH_SIZE, 0f, long, OutOfRange.CLAMP))),
            size(1f - 0.6f * sharpness, 1f, easeOut(SourceNode(SourceNode.Source.DISTANCE_REMAINING_IN_MULTIPLES_OF_BRUSH_SIZE, 0f, long * 1.4f, OutOfRange.CLAMP))),
        )
    }

    private fun size(from: Float, to: Float, by: ValueNode) = BrushBehavior(TargetNode(TargetNode.Target.SIZE_MULTIPLIER, from, to, by))
    private fun damped(n: ValueNode) = DampingNode(ProgressDomain.TIME_IN_SECONDS, 0.03f, n)
    private fun easeOut(n: ValueNode) = ResponseNode(EasingFunction.Predefined.EASE_OUT, n)

    private const val PI = Math.PI.toFloat()
    /** As a pen held at 45°: «/». */
    const val CALLIGRAPHY_ANGLE = 135
}

/** Its line can be dashed or dotted. */
val BrushKind.hasLineStyle: Boolean get() = this != BrushKind.MARKER && this != BrushKind.HIGHLIGHTER

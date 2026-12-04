package app.wanki.input

import app.wanki.data.PageObjectKind
import app.wanki.ink.InkStroke

/** How the lasso is drawn: around things, or as a rectangle from corner to corner. */
enum class LassoMode { FREE, RECT }

/** What the lasso can take. */
enum class LassoTarget { WRITING, TEXT, PICTURES, SHAPES, TAPE;

    fun takes(s: InkStroke): Boolean = when (this) {
        WRITING -> s.shape == null
        SHAPES -> s.shape != null
        else -> false
    }

    fun takes(o: PageObject): Boolean = when (this) {
        TEXT -> o.kind == PageObjectKind.TEXT
        PICTURES -> o.kind == PageObjectKind.IMAGE
        TAPE -> o.kind == PageObjectKind.MASK
        WRITING, SHAPES -> false
    }
}

data class LassoSettings(val mode: LassoMode = LassoMode.FREE, val targets: Set<LassoTarget> = LassoTarget.entries.toSet()) {
    fun takes(s: InkStroke): Boolean = targets.any { it.takes(s) }
    fun takes(o: PageObject): Boolean = targets.any { it.takes(o) }

    /** [t] taken or not; the last one stays: a lasso that takes nothing looks broken. */
    fun with(t: LassoTarget, on: Boolean): LassoSettings = (if (on) targets + t else targets - t).let { if (it.isEmpty()) this else copy(targets = it) }

    companion object
}

/** "MODE" with ":TARGET,TARGET" unless it takes everything. */
fun LassoSettings.encode(): String =
    mode.name + if (targets.size == LassoTarget.entries.size) "" else ":" + LassoTarget.entries.filter { it in targets }.joinToString(",") { it.name }

/** Inverse of [encode]; what cannot be read is as usual. */
fun LassoSettings.Companion.decode(s: String?): LassoSettings {
    val parts = s?.split(':') ?: return LassoSettings()
    val mode = LassoMode.entries.firstOrNull { it.name == parts[0] } ?: LassoMode.FREE
    val targets = parts.getOrNull(1)?.split(',').orEmpty().mapNotNull { n -> LassoTarget.entries.firstOrNull { it.name == n } }.toSet()
    return LassoSettings(mode, targets.ifEmpty { LassoTarget.entries.toSet() })
}

package app.wanki.ui.common

import app.wanki.data.PageTemplate
import app.wanki.ink.ZoomFrame
import kotlin.math.floor

/**
 * Where one writes on a sheet of a template: lines at [first] + n × [pitch] between [left] and [right], as
 * [drawTemplate] draws them. Paper without lines has none drawn ([ruled] false), but is written on all the same.
 */
data class PageRows(val first: Float, val pitch: Float, val left: Float, val right: Float, val ruled: Boolean = true, val rtl: Boolean = false) {
    fun area(height: Float): ZoomFrame.Area = ZoomFrame.Area(left, right, 0f, height, pitch, rtl)

    companion object {
        private const val EDGE = 40f
        /** Next to a red margin line. */
        private const val MARGIN = 100f

        fun of(template: PageTemplate, width: Float): PageRows = when (template) {
            PageTemplate.BLANK -> PageRows(120f, 56f, EDGE, width - EDGE, ruled = false)
            PageTemplate.LINED -> PageRows(120f, 56f, MARGIN, width - EDGE)
            PageTemplate.LINED_RTL -> PageRows(120f, 56f, EDGE, width - MARGIN, rtl = true)
            PageTemplate.GRID, PageTemplate.DOTS -> PageRows(100f, 50f, EDGE, width - EDGE)
            PageTemplate.GENKOU, PageTemplate.WONGOJI -> {
                val cell = (width - 100f) / 20
                // the foot of a row of squares
                PageRows(50f + cell, cell * 1.3f, 50f, width - 50f)
            }
            // columns of squares, written from the top down: the squares of neighbouring columns stand in rows
            PageTemplate.GENKOU_VERTICAL -> {
                val cell = (width - 100f) / (20 + 19 * 0.3f)
                PageRows(50f + cell, cell, 50f, width - 50f, rtl = true)
            }
            PageTemplate.TIANZIGE, PageTemplate.MIZIGE -> {
                val cell = (width - 80f) / 8
                PageRows(40f + cell, cell, EDGE, EDGE + floor((width - 80f) / cell) * cell)
            }
            PageTemplate.ARABIC -> PageRows(120f, 84f, EDGE, width - MARGIN, rtl = true)
            PageTemplate.CORNELL -> PageRows(120f, 56f, 296f, width - EDGE)
        }
    }
}

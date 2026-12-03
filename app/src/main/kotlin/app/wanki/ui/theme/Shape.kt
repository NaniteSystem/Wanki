package app.wanki.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * [fields]: text fields, menus, badges; [chips]: chips, snackbars; [cards]: cards, lists; [bars]: toolbars, FABs;
 * [dialogs]: dialogs, bottom sheets.
 */
private fun shapes(fields: Dp, chips: Dp, cards: Dp, bars: Dp, dialogs: Dp) = Shapes(
    extraSmall = RoundedCornerShape(fields),
    small = RoundedCornerShape(chips),
    medium = RoundedCornerShape(cards),
    large = RoundedCornerShape(bars),
    extraLarge = RoundedCornerShape(dialogs),
)

private val MinimalShapes = shapes(10.dp, 10.dp, 12.dp, 12.dp, 12.dp)
private val StudioShapes = shapes(6.dp, 6.dp, 8.dp, 8.dp, 10.dp)
private val PaperShapes = shapes(8.dp, 10.dp, 12.dp, 16.dp, 20.dp)
private val ExpressiveShapes = shapes(16.dp, 16.dp, 20.dp, 24.dp, 24.dp)

fun shapesOf(style: AppStyle): Shapes = when (style) {
    AppStyle.MINIMAL -> MinimalShapes
    AppStyle.STUDIO -> StudioShapes
    AppStyle.PAPER -> PaperShapes
    AppStyle.EXPRESSIVE -> ExpressiveShapes
}

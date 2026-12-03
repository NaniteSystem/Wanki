package app.wanki.ui.common

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import app.wanki.ui.theme.AppTheme

/*
 * The interface's surfaces, drawn from the style's tokens (colour, corners, outline, shadow). Use these rather than
 * the bare Material ones, so a style changes them everywhere.
 */

/** A list card: a sheet on the screen's background. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = AppTheme.tokens
    val colors = CardDefaults.cardColors(containerColor = color)
    val elevation = CardDefaults.cardElevation(defaultElevation = t.lines.cardShadow)
    if (onClick == null) Card(modifier, MaterialTheme.shapes.medium, colors, elevation, t.border, content)
    else Card(onClick, modifier, shape = MaterialTheme.shapes.medium, colors = colors, elevation = elevation, border = t.border, content = content)
}

/** A floating strip of tools or actions over the screen. */
@Composable
fun AppBar(modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.large, content: @Composable () -> Unit) {
    val t = AppTheme.tokens
    Surface(
        modifier = modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = t.lines.barShadow,
        border = t.border,
        content = content,
    )
}

@Composable
fun AppMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val t = AppTheme.tokens
    DropdownMenu(
        expanded, onDismissRequest, modifier,
        shape = MaterialTheme.shapes.extraSmall,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = t.lines.menuShadow,
        border = t.border,
        content = content,
    )
}

@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val shape = MaterialTheme.shapes.extraLarge
    val border = AppTheme.tokens.border
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = if (border == null) modifier else modifier.border(border, shape),
        dismissButton = dismissButton,
        title = title,
        text = text,
        shape = shape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    )
}

package app.wanki.ui.notebooks

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.wanki.data.SubjectColor
import app.wanki.data.SubjectIcon
import app.wanki.ui.theme.AppTheme
import app.wanki.ui.theme.fill

/** A row of colours; the chosen one is ringed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubjectColorPicker(selected: SubjectColor, onPick: (SubjectColor) -> Unit, tag: String = "color") {
    FlowRow {
        SubjectColor.entries.forEach { c ->
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .selectable(c == selected, role = Role.RadioButton) { onPick(c) }
                    .semantics { contentDescription = c.label() }.testTag("$tag-${c.name}"),
                contentAlignment = Alignment.Center,
            ) {
                if (c == selected) Box(Modifier.size(42.dp).border(AppTheme.tokens.lines.focus, MaterialTheme.colorScheme.onSurface, CircleShape))
                Box(Modifier.size(32.dp).background(c.fill, CircleShape))
            }
        }
    }
}

/** The badges on the notebook's own colour; [title] gives the letter. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubjectIconPicker(selected: SubjectIcon, color: SubjectColor, title: String, onPick: (SubjectIcon) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        SubjectIcon.entries.forEach { i ->
            val shape = MaterialTheme.shapes.small
            Box(
                Modifier.size(48.dp).clip(shape)
                    .selectable(i == selected, role = Role.RadioButton) { onPick(i) }
                    .semantics { contentDescription = i.label() }.testTag("icon-${i.name}"),
                contentAlignment = Alignment.Center,
            ) {
                if (i == selected) Box(Modifier.size(46.dp).border(AppTheme.tokens.lines.focus, MaterialTheme.colorScheme.onSurface, shape))
                Box(Modifier.size(38.dp).background(color.fill, shape), contentAlignment = Alignment.Center) {
                    SubjectBadge(i, title, 24.dp, Modifier.padding(2.dp))
                }
            }
        }
    }
}

/**
 * A launcher of the system's photo picker, or null where results cannot be received. Tests answer it through
 * [PicturePickers.registry].
 */
@Composable
internal fun rememberPhotoPicker(onPicked: (Uri) -> Unit): (() -> Unit)? {
    val owner = PicturePickers.registry?.let { r ->
        remember(r) { object : ActivityResultRegistryOwner { override val activityResultRegistry = r } }
    } ?: LocalActivityResultRegistryOwner.current ?: return null
    var launch: (() -> Unit)? = null
    CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onPicked(uri) }
        launch = { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
    return launch
}

package app.wanki.ui.notebooks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wanki.R
import app.wanki.data.BookmarkEntity
import app.wanki.ui.common.HeaderAction
import app.wanki.ui.common.OverflowMenu
import app.wanki.ui.theme.AppTheme

/** Where the reader is among the pages of a screen. */
class PageNav(val index: Int, val count: Int, val onIndex: (Int) -> Unit) {
    val label: String get() = "стр. ${index + 1} из $count"
}

/**
 * The one thin row over a page: «Назад», the entry and its notebook, the page, search, the menu. [wide]: everything in one
 * line, with buttons to the next and previous page; else the page's number is under the title ([PageNavBar] turns pages).
 */
@Composable
internal fun EditorHeader(
    title: String,
    /** The notebook, or the day of the week. */
    place: String?,
    wide: Boolean,
    onBack: () -> Unit,
    nav: PageNav?,
    leading: HeaderAction?,
    /** Buttons before the menu: search, and what brings back what is off. */
    actions: List<HeaderAction>,
    menu: List<HeaderAction>,
    bookmark: BookmarkEntity?,
) {
    val space = AppTheme.tokens.spacing
    var jump by remember { mutableStateOf(false) }
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant
    val mark = @Composable {
        if (bookmark != null) Icon(
            painterResource(R.drawable.ic_bookmark_filled), contentDescription = "Закладка: ${bookmark.title.ifBlank { "без названия" }}",
            tint = bookmark.fill, modifier = Modifier.size(16.dp).testTag("header-bookmark"),
        )
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = space.xs).testTag("editor-header"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeaderButton(HeaderAction(R.drawable.ic_arrow_back, "Назад", "back", onClick = onBack))
        if (leading != null) HeaderButton(leading)
        if (wide) {
            Row(Modifier.weight(1f).padding(horizontal = space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.s)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (place != null) Text(
                    place, style = MaterialTheme.typography.bodyMedium, color = subtle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                mark()
            }
            if (nav != null) {
                HeaderButton(HeaderAction(R.drawable.ic_chevron_left, "Предыдущая страница", "page-prev", nav.index > 0) { nav.onIndex(nav.index - 1) })
                Text(
                    nav.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                    modifier = Modifier.heightIn(min = 48.dp).clickable(onClickLabel = "Перейти на страницу") { jump = true }
                        .padding(horizontal = space.xs, vertical = 14.dp).testTag("page-number"),
                )
                HeaderButton(HeaderAction(R.drawable.ic_chevron_right, "Следующая страница", "page-next", nav.index < nav.count - 1) { nav.onIndex(nav.index + 1) })
            }
        } else Column(Modifier.weight(1f).padding(horizontal = space.s)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (place != null || nav != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(space.s)) {
                if (nav != null) Text(nav.label, style = MaterialTheme.typography.bodySmall, color = subtle, maxLines = 1, softWrap = false)
                if (place != null) Text(
                    place, style = MaterialTheme.typography.bodySmall, color = subtle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                mark()
            }
        }
        actions.forEach { HeaderButton(it) }
        if (menu.isNotEmpty()) OverflowMenu(menu)
    }
    if (jump && nav != null) PageJumpDialog(nav.count, onIndex = { jump = false; nav.onIndex(it) }, onDismiss = { jump = false })
}

@Composable
private fun HeaderButton(a: HeaderAction) {
    IconButton(onClick = a.onClick, enabled = a.enabled, modifier = a.tag?.let { Modifier.testTag(it) } ?: Modifier) {
        Icon(painterResource(a.icon), contentDescription = a.label)
    }
}

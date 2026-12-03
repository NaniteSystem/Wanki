package app.wanki.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists

/** On a notebook's screen (sections and entries): opens the first entry of the section shown, at its first page. */
@OptIn(ExperimentalTestApi::class)
fun ComposeTestRule.openFirstEntry() {
    val card = hasClickAction() and hasAnyAncestor(hasTestTag("entries"))
    waitUntilAtLeastOneExists(card, 10_000)
    onAllNodes(card).onFirst().performClick()
}

/** An item of the ⋮ menu of an open page. */
@OptIn(ExperimentalTestApi::class)
fun ComposeTestRule.headerMenu(item: String) {
    // the screen before it has a menu too
    waitUntilAtLeastOneExists(hasTestTag("editor-header"), 10_000)
    onNodeWithTag("menu").performClick()
    waitUntilAtLeastOneExists(hasTestTag(item), 5_000)
    onNodeWithTag(item).performScrollTo().performClick()
}

/** Gestures over the whole canvas: the floating toolbar is off meanwhile. */
@OptIn(ExperimentalTestApi::class)
fun ComposeTestRule.withoutToolbar(gesture: () -> Unit) {
    onNodeWithTag("toolbar-hide").performClick()
    waitUntilAtLeastOneExists(hasTestTag("toolbar-show"), 5_000)
    gesture()
    onNodeWithTag("toolbar-show").performClick()
    waitUntilAtLeastOneExists(hasTestTag("floating-toolbar"), 5_000)
}

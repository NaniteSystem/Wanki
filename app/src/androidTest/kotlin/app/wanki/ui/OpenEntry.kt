package app.wanki.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists

/** On a notebook's screen (sections and entries): opens the first entry of the section shown, at its first page. */
@OptIn(ExperimentalTestApi::class)
fun ComposeTestRule.openFirstEntry() {
    val card = hasClickAction() and hasAnyAncestor(hasTestTag("entries"))
    waitUntilAtLeastOneExists(card, 10_000)
    onAllNodes(card).onFirst().performClick()
}

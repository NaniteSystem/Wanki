package app.wanki.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import app.wanki.MainActivity
import app.wanki.data.PageTemplate
import app.wanki.graph
import app.wanki.ink.InkBrush
import app.wanki.ink.InkPoint
import app.wanki.ink.InkStroke
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class PageGridTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val repo get() = rule.activity.graph.repository
    private val stamp = System.nanoTime().toString()

    /** A notebook with [count] pages; the first one carries a stroke. Returns its id. */
    private fun notebook(name: String, count: Int): String {
        val nb = runBlocking { repo.createNotebook("$name $stamp", PageTemplate.LINED, "auto") }
        runBlocking {
            repeat(count - 1) { repo.addPage(nb) }
            val first = repo.pages(nb.id).first()
            repo.saveInk(first, listOf(InkStroke((0..20).map { InkPoint(100f + it * 30f, 300f + it * 20f, it * 10L) }, brush = InkBrush(size = 8f, color = 0xFF000000.toInt()))))
        }
        return nb.id
    }

    private fun openGrid(name: String, pages: Int) {
        rule.waitUntilAtLeastOneExists(hasTestTag("tab-Тетради"), 15_000)
        rule.onNodeWithTag("tab-Тетради").performClick()
        rule.waitUntilAtLeastOneExists(hasText("$name $stamp"), 10_000)
        rule.onNode(hasText("$name $stamp")).performClick()
        rule.openFirstEntry()
        rule.waitUntilAtLeastOneExists(hasTestTag("pages-grid"), 10_000)
        rule.onNodeWithTag("pages-grid").performClick()
        // the grid is filled from the pages flow: wait for the last cell, not just the first
        rule.waitUntilAtLeastOneExists(hasTestTag("page-thumb-${pages - 1}"), 10_000)
    }

    /** Chooses a page by a long press and opens the menu of what to do with the chosen ones. */
    private fun menuOn(index: Int, item: String) {
        rule.onNodeWithTag("page-thumb-$index").performTouchInput { longClick() }
        openMenu(item)
    }

    private fun openMenu(item: String) {
        rule.waitUntilAtLeastOneExists(hasTestTag("pages-more"), 5_000)
        rule.onNodeWithTag("pages-more").performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag("item-$item"), 5_000)
    }

    private fun ids(nb: String) = runBlocking { repo.pages(nb).map { it.id } }

    @Test
    fun openPageFromGrid() {
        notebook("Open", 3)
        openGrid("Open", 3)
        rule.onNodeWithTag("page-thumb-2").performClick()
        rule.waitUntilAtLeastOneExists(hasText("стр. 3 из 3"), 10_000)
    }

    @Test
    fun insertBeforeAndAfter() {
        val nb = notebook("Ins", 2)
        val (a, b) = ids(nb)
        openGrid("Ins", 2)
        menuOn(0, "insert-before")
        rule.onNodeWithTag("item-insert-before").performScrollTo().performClick()
        rule.waitUntil(10_000) { ids(nb).size == 3 }
        val afterBefore = ids(nb)
        assertEquals(listOf(a, b), afterBefore.drop(1))
        menuOn(1, "insert-after")
        rule.onNodeWithTag("item-insert-after").performScrollTo().performClick()
        rule.waitUntil(10_000) { ids(nb).size == 4 }
        val now = ids(nb)
        assertEquals(afterBefore[0], now[0])
        assertEquals(a, now[1])
        assertNotEquals(b, now[2])
        assertEquals(b, now[3])
    }

    @Test
    fun duplicatePage() {
        val nb = notebook("Dup", 2)
        val (a, _) = ids(nb)
        openGrid("Dup", 2)
        menuOn(0, "duplicate")
        rule.onNodeWithTag("item-duplicate").performScrollTo().performClick()
        rule.waitUntil(10_000) { ids(nb).size == 3 }
        val copy = ids(nb)[1]
        assertNotEquals(a, copy)
        assertEquals(1, runBlocking { repo.loadInk(copy) }.size)
    }

    @Test
    fun deletePageWithUndo() {
        val nb = notebook("Del", 2)
        val (a, b) = ids(nb)
        openGrid("Del", 2)
        menuOn(0, "delete")
        rule.onNodeWithTag("item-delete").performScrollTo().performClick()
        rule.waitUntilAtLeastOneExists(hasText("Удалено"), 10_000)
        assertEquals(listOf(b), ids(nb))
        rule.onNodeWithText("Отменить").performClick()
        rule.waitUntil(10_000) { ids(nb).size == 2 }
        assertEquals(listOf(a, b), ids(nb))
    }

    @Test
    fun lastPageCannotBeDeleted() {
        val nb = notebook("Last", 1)
        openGrid("Last", 1)
        menuOn(0, "delete")
        rule.onNodeWithTag("item-delete").assertIsNotEnabled()
        assertEquals(1, ids(nb).size)
    }

    private fun undo() {
        rule.waitUntilAtLeastOneExists(hasText("Отменить"), 10_000)
        rule.onNodeWithText("Отменить").performClick()
    }

    @Test
    fun severalPagesAreDeletedTogetherAndComeBack() {
        val nb = notebook("Several", 4)
        val all = ids(nb)
        openGrid("Several", 4)
        rule.onNodeWithTag("page-thumb-1").performTouchInput { longClick() }
        rule.waitUntilAtLeastOneExists(hasTestTag("page-selection"), 5_000)
        // while choosing, a tap chooses
        rule.onNodeWithTag("page-thumb-3").performClick()
        rule.onNodeWithTag("pages-count").assertTextEquals("2")
        rule.onNodeWithTag("pages-delete").performClick()
        rule.waitUntil(10_000) { ids(nb) == listOf(all[0], all[2]) }
        rule.waitUntilDoesNotExist(hasTestTag("page-selection"), 5_000)
        undo()
        rule.waitUntil(10_000) { ids(nb) == all }
    }

    @Test
    fun turnPaperAndTheirUndo() {
        val nb = notebook("Turn", 2)
        val (a, _) = ids(nb)
        fun page() = runBlocking { repo.page(a)!! }
        openGrid("Turn", 2)
        menuOn(0, "turn")
        rule.onNodeWithTag("item-turn").performScrollTo().performClick()
        rule.waitUntil(10_000) { page().landscape }
        undo()
        rule.waitUntil(10_000) { !page().landscape }
        assertEquals(1, runBlocking { repo.loadInk(a) }.size)
        menuOn(0, "paper")
        rule.onNodeWithTag("item-paper").performScrollTo().performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag("paper-DOTS"), 5_000)
        rule.onNodeWithTag("paper-DOTS").performClick()
        rule.waitUntil(10_000) { page().template == PageTemplate.DOTS.name }
        undo()
        rule.waitUntil(10_000) { page().template == PageTemplate.LINED.name }
    }

    @Test
    fun pagesMoveToAnotherNotebook() {
        val other = notebook("Target", 1)
        val nb = notebook("Source", 3)
        val (a, b, c) = ids(nb)
        val to = runBlocking { repo.openingPages(other, null).first().entryId!! }
        openGrid("Source", 3)
        menuOn(1, "move")
        rule.onNodeWithTag("item-move").performScrollTo().performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag("entry-query"), 5_000)
        rule.onNodeWithTag("entry-query").performTextInput("Target $stamp")
        rule.waitUntilAtLeastOneExists(hasTestTag("entry-target-$to"), 5_000)
        rule.onNodeWithTag("entry-target-$to").performClick()
        rule.waitUntil(10_000) { ids(nb) == listOf(a, c) }
        assertEquals(b, ids(other).last())
        undo()
        rule.waitUntil(10_000) { ids(nb) == listOf(a, b, c) }
        assertEquals(1, ids(other).size)
    }

    @Test
    fun dragReorderPersists() {
        val nb = notebook("Drag", 3)
        val (a, b, c) = ids(nb)
        openGrid("Drag", 3)
        val target = rule.onNodeWithTag("page-thumb-2").fetchSemanticsNode().boundsInRoot.center
        // the item moves with the finger: carry its centre onto the centre of the target cell
        val start = rule.onNodeWithTag("page-thumb-0").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithTag("page-drag-0").performTouchInput {
            down(center)
            moveBy(Offset(1f, 1f))
            val delta = target - start
            val steps = 12
            repeat(steps) { moveBy(delta / steps.toFloat()) }
            moveBy(Offset(2f, 2f))
            up()
        }
        rule.waitUntil(10_000) { ids(nb) == listOf(b, c, a) }
        rule.onNodeWithTag("back").performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag("pages-grid"), 10_000)
        rule.onNodeWithTag("pages-grid").performClick()
        rule.waitUntilAtLeastOneExists(hasTestTag("page-thumb-2"), 10_000)
        assertEquals(listOf(b, c, a), ids(nb))
    }

    /** The system cancels the drag (ACTION_CANCEL): the order stays as stored, on screen and in the database. */
    @Test
    fun cancelledDragStoresNothing() {
        val nb = notebook("Cancel", 3)
        val (a, b, c) = ids(nb)
        openGrid("Cancel", 3)
        val target = rule.onNodeWithTag("page-thumb-2").fetchSemanticsNode().boundsInRoot.center
        val start = rule.onNodeWithTag("page-thumb-0").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithTag("page-drag-0").performTouchInput {
            down(center)
            moveBy(Offset(1f, 1f))
            val delta = target - start
            val steps = 12
            repeat(steps) { moveBy(delta / steps.toFloat()) }
            moveBy(Offset(2f, 2f))
            cancel()
        }
        rule.waitForIdle()
        // the old code stored the move a moment after the cancel: give it time
        Thread.sleep(1_000)
        rule.waitForIdle()
        assertEquals(listOf(a, b, c), ids(nb))
        // the cancelled drag left nothing behind: the next real drag is stored as usual
        val first = rule.onNodeWithTag("page-thumb-0").fetchSemanticsNode().boundsInRoot.center
        val second = rule.onNodeWithTag("page-thumb-1").fetchSemanticsNode().boundsInRoot.center
        rule.onNodeWithTag("page-drag-0").performTouchInput {
            down(center)
            moveBy(Offset(1f, 1f))
            val delta = second - first
            val steps = 8
            repeat(steps) { moveBy(delta / steps.toFloat()) }
            moveBy(Offset(2f, 2f))
            up()
        }
        rule.waitUntil(10_000) { ids(nb) == listOf(b, a, c) }
    }
}

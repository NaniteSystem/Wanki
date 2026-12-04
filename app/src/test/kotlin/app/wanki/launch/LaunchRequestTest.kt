package app.wanki.launch

import app.wanki.data.Lesson
import app.wanki.data.LessonSlot
import java.time.DayOfWeek
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaunchRequestTest {
    @Test
    fun readsActions() {
        assertEquals(LaunchRequest.QuickNote, LaunchRequest.of(LaunchRequest.ACTION_QUICK_NOTE, null, null, null))
        assertEquals(LaunchRequest.QuickNote, LaunchRequest.of("android.intent.action.CREATE_NOTE", null, null, null), "the note-taking role")
        assertEquals(LaunchRequest.StartLesson(), LaunchRequest.of(LaunchRequest.ACTION_START_LESSON, "", " ", null))
        assertEquals(LaunchRequest.StartLesson("nb", "s"), LaunchRequest.of(LaunchRequest.ACTION_START_LESSON, "nb", "s", null))
        assertEquals(LaunchRequest.OpenPage("nb", "p"), LaunchRequest.of(LaunchRequest.ACTION_OPEN_PAGE, "nb", null, "p"))
        assertNull(LaunchRequest.of(LaunchRequest.ACTION_OPEN_PAGE, "nb", null, null))
        assertNull(LaunchRequest.of("android.intent.action.MAIN", null, null, null))
        assertNull(LaunchRequest.of(null, "nb", null, "p"))
    }

    @Test
    fun startLessonGoesToItsSubjectElseTheLessonOnNow() {
        val slot = LessonSlot(DayOfWeek.MONDAY, 510, 600, "lectures")
        val now = Lesson("math", slot, LocalDateTime.of(2026, 12, 7, 8, 30))
        assertEquals("nb" to "s", LaunchRequest.lessonTarget(LaunchRequest.StartLesson("nb", "s"), now))
        assertEquals("nb" to null, LaunchRequest.lessonTarget(LaunchRequest.StartLesson("nb"), now))
        assertEquals("math" to "lectures", LaunchRequest.lessonTarget(LaunchRequest.StartLesson(), now))
        assertNull(LaunchRequest.lessonTarget(LaunchRequest.StartLesson(), null), "the user picks a subject")
    }
}

package app.wanki.launch

/**
 * What the app is started for from outside its screens: a shortcut of its icon, the quick settings tile, a lesson's notification,
 * the quick note screen over the lock screen. Read from an intent's action and extras ([of]); the shell carries it out.
 */
sealed interface LaunchRequest {
    /** «Быстрая заметка»: a new entry in «Быстрые заметки». */
    data object QuickNote : LaunchRequest

    /**
     * «Начать пару»: a new entry «Лекция N · дата» in [notebookId] (in [sectionId] if it is still there). No notebook: the subject
     * whose lesson is on now, else the user picks one.
     */
    data class StartLesson(val notebookId: String? = null, val sectionId: String? = null) : LaunchRequest

    /** A page of a notebook (a quick note written over the lock screen, opened in the app). */
    data class OpenPage(val notebookId: String, val pageId: String) : LaunchRequest

    companion object {
        const val ACTION_QUICK_NOTE = "app.wanki.action.QUICK_NOTE"
        const val ACTION_START_LESSON = "app.wanki.action.START_LESSON"
        const val ACTION_OPEN_PAGE = "app.wanki.action.OPEN_PAGE"
        /** Android 14's note-taking role starts its app with this (`Intent.ACTION_CREATE_NOTE`). */
        const val ACTION_CREATE_NOTE = "android.intent.action.CREATE_NOTE"
        const val EXTRA_NOTEBOOK = "app.wanki.extra.NOTEBOOK"
        const val EXTRA_SECTION = "app.wanki.extra.SECTION"
        const val EXTRA_PAGE = "app.wanki.extra.PAGE"
        /** `Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`: the task was brought back from «Недавние» with the intent that began it. */
        const val FLAG_FROM_HISTORY = 0x00100000

        /**
         * Whether an activity being created should carry out its intent's request: not when it is made anew from saved state
         * ([restored]), and not when the user only comes back to a task from «Недавние» ([intentFlags] has [FLAG_FROM_HISTORY]) —
         * its intent is still the shortcut or notification that began the task, which would make another lecture or quick note.
         */
        fun freshLaunch(restored: Boolean, intentFlags: Int): Boolean = !restored && intentFlags and FLAG_FROM_HISTORY == 0

        /**
         * Where «Начать пару» [request] starts the lesson: its own notebook and section, else those of the lesson on [now]
         * ([app.wanki.data.LessonSchedule.current]); null: the user has to pick a subject.
         */
        fun lessonTarget(request: StartLesson, now: app.wanki.data.Lesson?): Pair<String, String?>? =
            request.notebookId?.let { it to request.sectionId } ?: now?.let { it.notebookId to it.slot.sectionId }

        fun of(action: String?, notebookId: String?, sectionId: String?, pageId: String?): LaunchRequest? = when (action) {
            ACTION_QUICK_NOTE, ACTION_CREATE_NOTE -> QuickNote
            ACTION_START_LESSON -> StartLesson(notebookId?.takeIf { it.isNotBlank() }, sectionId?.takeIf { it.isNotBlank() })
            ACTION_OPEN_PAGE -> if (notebookId.isNullOrBlank() || pageId.isNullOrBlank()) null else OpenPage(notebookId, pageId)
            else -> null
        }
    }
}

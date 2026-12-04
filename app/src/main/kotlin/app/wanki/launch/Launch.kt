package app.wanki.launch

import android.content.Context
import android.content.Intent
import app.wanki.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * Intents that start the app for a [LaunchRequest] (shortcuts, the tile, a lesson's notification, a quick note opened from the lock
 * screen) and the request waiting for the shell: [MainActivity] [post]s what its intent asks, `MainShell` [take]s and carries it out.
 */
object Launch {
    private val waiting = MutableStateFlow<LaunchRequest?>(null)
    val pending: StateFlow<LaunchRequest?> get() = waiting

    /** The request [intent] carries, if any. */
    fun request(intent: Intent?): LaunchRequest? = intent?.let {
        LaunchRequest.of(
            it.action, it.getStringExtra(LaunchRequest.EXTRA_NOTEBOOK), it.getStringExtra(LaunchRequest.EXTRA_SECTION),
            it.getStringExtra(LaunchRequest.EXTRA_PAGE),
        )
    }

    /** Leaves [intent]'s request for the shell; false when it carries none. */
    fun post(intent: Intent?): Boolean {
        val r = request(intent) ?: return false
        waiting.value = r
        return true
    }

    /** The waiting request, once. */
    fun take(): LaunchRequest? = waiting.getAndUpdate { null }

    fun quickNote(context: Context): Intent = main(context, LaunchRequest.ACTION_QUICK_NOTE)

    fun startLesson(context: Context, notebookId: String? = null, sectionId: String? = null): Intent =
        main(context, LaunchRequest.ACTION_START_LESSON).apply {
            notebookId?.let { putExtra(LaunchRequest.EXTRA_NOTEBOOK, it) }
            sectionId?.let { putExtra(LaunchRequest.EXTRA_SECTION, it) }
        }

    fun openPage(context: Context, notebookId: String, pageId: String): Intent =
        main(context, LaunchRequest.ACTION_OPEN_PAGE)
            .putExtra(LaunchRequest.EXTRA_NOTEBOOK, notebookId)
            .putExtra(LaunchRequest.EXTRA_PAGE, pageId)

    // an open app gets the intent in onNewIntent instead of a second copy of its screen on top
    private fun main(context: Context, action: String): Intent = Intent(context, MainActivity::class.java)
        .setAction(action)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
}

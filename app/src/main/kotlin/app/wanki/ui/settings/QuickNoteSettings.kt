package app.wanki.ui.settings

import android.app.role.RoleManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag

/**
 * «Быстрая заметка»: where quick notes come from, and (Android 14+) asking to be the note-taking app (`ROLE_NOTES`), which the lock
 * screen and a stylus's button start.
 */
@Composable
internal fun QuickNoteSettings() {
    val context = LocalContext.current
    Text("Быстрая заметка", style = MaterialTheme.typography.titleMedium)
    Text(
        "Долгое нажатие на значок Wanki — «Быстрая заметка» и «Начать пару»; плитку «Заметка Wanki» можно добавить в быстрые настройки. " +
            "Заметки попадают в тетрадь «Быстрые заметки», оттуда их можно перенести в предмет (меню записи → «Перенести…»).",
        style = MaterialTheme.typography.bodySmall,
    )
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
    val roles = context.getSystemService(RoleManager::class.java) ?: return
    if (!roles.isRoleAvailable(RoleManager.ROLE_NOTES)) return
    var held by remember { mutableStateOf(holdsNotes(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { held = holdsNotes(context) }
    Text(
        if (held) "Wanki — приложение для заметок: заметку можно начать с экрана блокировки и кнопкой стилуса (где система это поддерживает)."
        else "Сделайте Wanki приложением для заметок, чтобы начинать заметку с экрана блокировки и кнопкой стилуса.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (!held) OutlinedButton(
        onClick = { ask.launch(roles.createRequestRoleIntent(RoleManager.ROLE_NOTES)) },
        modifier = Modifier.testTag("settings-notes-role"),
    ) { Text("Сделать приложением для заметок") }
}

private fun holdsNotes(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_NOTES) == true

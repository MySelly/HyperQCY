package dev.hyperqcy.ui.pages

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.hyperqcy.appText
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.ui.SettingsGroup
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Creates the backup text, and applies one; [restore] is false for text that is no backup. */
class BackupActions(val export: () -> String, val restore: (String) -> Boolean)

private const val MAX_BACKUP_BYTES = 1_000_000

/** Everything the app remembers, in one text file the user keeps wherever they like. */
internal fun LazyListScope.BackupGroup(actions: BackupActions) {
    SettingsGroup(key = "backup", title = "Backup") {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var chosen by remember { mutableStateOf<Uri?>(null) }

        fun tell(english: String) =
            Toast.makeText(context, context.appText(english), Toast.LENGTH_SHORT).show()

        val create = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/plain"),
        ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            val text = actions.export()
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        // "wt" cuts off what an older, longer file had after the new text.
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                            .use { it.write(text.toByteArray()) }
                    }.isSuccess
                }
                tell(if (saved) "Backup saved" else "The file could not be written")
            }
        }
        val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { chosen = it }

        ArrowPreference(
            title = "Save a backup",
            summary = "Appearance, automation, app profiles, curves and saved equalisers",
            icon = HqIcons.Save,
            onClick = {
                runCatching { create.launch("hyperqcy-${LocalDate.now()}.txt") }
                    .onFailure { tell("No app for files on this phone") }
            },
        )
        ArrowPreference(
            title = "Restore a backup",
            summary = "Replaces this app's settings with those in a file",
            icon = HqIcons.Reset,
            onClick = {
                runCatching { open.launch(arrayOf("text/plain", "application/octet-stream")) }
                    .onFailure { tell("No app for files on this phone") }
            },
        )

        val uri = chosen
        OverlayDialog(
            show = uri != null,
            title = "Restore this backup?",
            summary = "The app's present settings are replaced. The headset's own settings are not touched.",
            onDismissRequest = { chosen = null },
        ) {
            DialogActions(
                confirmLabel = "Restore",
                onConfirm = {
                    chosen = null
                    scope.launch {
                        val text = withContext(Dispatchers.IO) {
                            runCatching {
                                checkNotNull(context.contentResolver.openInputStream(checkNotNull(uri)))
                                    .use { it.readNBytes(MAX_BACKUP_BYTES + 1) }
                                    .takeIf { it.size <= MAX_BACKUP_BYTES }
                                    ?.toString(Charsets.UTF_8)
                            }.getOrNull()
                        }
                        val restored = text != null && actions.restore(text)
                        tell(if (restored) "Backup restored" else "This file is not a HyperQCY backup")
                    }
                },
                onDismiss = { chosen = null },
            )
        }
    }
}

package dev.hyperqcy.ui.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.TextField
import dev.hyperqcy.protocol.EqShareCode
import dev.hyperqcy.protocol.EqShareKind
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.ui.SettingsGroup

/**
 * Community equaliser sharing: export the current curve as a code or import a friend's.
 *
 * Only the curve itself travels — no noise mode, buttons, game mode or device settings.
 */
fun LazyListScope.EqShareGroup(
    shared: SharedEq?,
    onImport: (SharedEq) -> Unit,
) {
    SettingsGroup(key = "sound-share", title = "Community") {
        val context = LocalContext.current
        var showShare by remember { mutableStateOf(false) }
        var showImport by remember { mutableStateOf(false) }
        var code by remember { mutableStateOf("") }

        ArrowPreference(
            title = "Share this EQ",
            icon = HqIcons.Share,
            summary = if (shared != null) {
                "Create a code to send to a friend"
            } else {
                "No equaliser curve reported by this headset yet"
            },
            onClick = {
                if (shared != null) {
                    code = EqShareCode.export(shared)
                    showShare = true
                }
            },
            enabled = shared != null,
        )
        ArrowPreference(
            title = "Import an EQ",
            icon = HqIcons.Paste,
            summary = "Paste a code from another HyperQCY user",
            onClick = { showImport = true },
        )

        if (showShare) {
            OverlayDialog(
                show = true,
                title = "Share equaliser",
                summary = "Send this code to a friend. It contains only the equaliser, not " +
                    "noise, buttons or other settings.",
                onDismissRequest = { showShare = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = code, style = ZeroTheme.typography.caption)
                    ActionButton(
                        text = "Copy code",
                        onClick = {
                            context.copyEqCodeToClipboard(code)
                            showShare = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ActionButton(
                        text = "Share via…",
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, code)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(send, "Share equaliser"))
                            }
                            showShare = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        style = ActionStyle.Quiet,
                    )
                    ActionButton(
                        text = "Cancel",
                        onClick = { showShare = false },
                        modifier = Modifier.fillMaxWidth(),
                        style = ActionStyle.Quiet,
                    )
                }
            }
        }

        if (showImport) {
            var input by remember { mutableStateOf("") }
            var invalid by remember { mutableStateOf(false) }
            OverlayDialog(
                show = true,
                title = "Import equaliser",
                summary = "Placing the shared curve on this headset replaces its current " +
                    "equaliser. Only equaliser data is applied.",
                onDismissRequest = { showImport = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextField(
                        value = input,
                        onValueChange = {
                            input = it
                            invalid = false
                        },
                        label = "HQE1-…",
                        singleLine = true,
                    )
                    if (invalid) {
                        Text(
                            text = "That code is not a valid equaliser code.",
                            style = ZeroTheme.typography.caption,
                            color = ZeroTheme.colors.danger,
                        )
                    }
                    val parsedPreview = remember(input) { EqShareCode.parse(input) }
                    if (parsedPreview != null) {
                        Text(
                            text = parsedPreview.bandSummary() +
                                (parsedPreview.model?.let { " · $it" } ?: ""),
                            style = ZeroTheme.typography.caption,
                        )
                    }
                    ActionButton(
                        text = "Apply",
                        onClick = {
                            val parsed = EqShareCode.parse(input)
                            if (parsed == null) {
                                invalid = true
                            } else {
                                onImport(parsed)
                                showImport = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ActionButton(
                        text = "Cancel",
                        onClick = { showImport = false },
                        modifier = Modifier.fillMaxWidth(),
                        style = ActionStyle.Quiet,
                    )
                }
            }
        }
    }
}

/** Friendly description of the shared curve for a dialog or summary row. */
internal fun SharedEq.bandSummary(): String {
    val kind = if (kind == EqShareKind.PARAMETRIC) "parametric" else "10-band graphic"
    return "${bands.size} bands · $kind"
}

private fun Context.copyEqCodeToClipboard(text: String) {
    val manager = getSystemService(ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(ClipData.newPlainText("HyperQCY equaliser", text))
}

package dev.hyperqcy.ui.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zeroui.kit.theme.ZeroTheme
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.designsystem.Text
import dev.hyperqcy.designsystem.TextField
import dev.hyperqcy.eq.NamedCurve
import dev.hyperqcy.eq.cleanCurveName
import dev.hyperqcy.protocol.SharedEq
import dev.hyperqcy.ui.SettingsGroup

/** The user's own curves: one row each, and one to keep the curve that is playing now. */
internal fun LazyListScope.MyCurvesGroup(
    curves: List<NamedCurve>,
    shared: SharedEq?,
    onSave: (String, SharedEq) -> Unit,
    onApply: (SharedEq) -> Unit,
    onDelete: (String) -> Unit,
) {
    SettingsGroup(key = "sound-curves", title = "My curves") {
        var opened by remember { mutableStateOf<NamedCurve?>(null) }
        var naming by remember { mutableStateOf(false) }

        for (curve in curves) {
            ArrowPreference(
                title = curve.name,
                summary = curve.shared.bandSummary(),
                icon = HqIcons.Equalizer,
                onClick = { opened = curve },
            )
        }
        ArrowPreference(
            title = "Save the current curve",
            summary = if (shared != null) {
                "Keep it under a name of your own"
            } else {
                "No equaliser curve reported by this headset yet"
            },
            icon = HqIcons.Plus,
            enabled = shared != null,
            onClick = { naming = true },
        )

        opened?.let { curve ->
            OverlayDialog(show = true, title = curve.name, onDismissRequest = { opened = null }) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EqCurveChart(curve = curve.shared.asCurve(), rangeDb = 12f)
                    ActionButton(
                        text = "Apply",
                        style = ActionStyle.Primary,
                        onClick = {
                            opened = null
                            onApply(curve.shared)
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    ActionButton(
                        text = "Delete",
                        style = ActionStyle.Danger,
                        onClick = {
                            opened = null
                            onDelete(curve.name)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ActionButton(
                        text = "Cancel",
                        onClick = { opened = null },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        if (naming && shared != null) {
            CurveNameDialog(
                title = "Save the current curve",
                curves = curves,
                onSave = {
                    naming = false
                    onSave(it, shared)
                },
                onDismiss = { naming = false },
            )
        }
    }
}

/** Asks for the name of a new curve; one that exists is replaced. */
@Composable
internal fun CurveNameDialog(
    title: String,
    curves: List<NamedCurve>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("") }
    val clean = cleanCurveName(name)
    val replaces = curves.any { it.name.equals(clean, ignoreCase = true) }
    OverlayDialog(show = true, title = title, onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(value = name, onValueChange = { name = it }, label = "Name", singleLine = true)
            if (replaces) {
                Text(
                    text = "A curve of this name is replaced",
                    style = ZeroTheme.typography.caption,
                    color = ZeroTheme.colors.contentMuted,
                )
            }
            DialogActions(
                confirmLabel = if (replaces) "Replace" else "Save",
                confirmEnabled = clean.isNotEmpty(),
                onConfirm = { onSave(clean) },
                onDismiss = onDismiss,
            )
        }
    }
}

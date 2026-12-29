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
import dev.hyperqcy.designsystem.ActionButton
import dev.hyperqcy.designsystem.ActionStyle
import dev.hyperqcy.designsystem.ArrowPreference
import dev.hyperqcy.designsystem.HqIcons
import dev.hyperqcy.designsystem.OverlayDialog
import dev.hyperqcy.protocol.PairedPhone
import dev.hyperqcy.protocol.PhoneActionStatus
import dev.hyperqcy.ui.PageItem
import dev.hyperqcy.ui.SettingsGroup

/**
 * Paired-phone / multipoint device management (cmd 77, APK panel type 113
 * `PairPhoneConfigActivity`).
 *
 * Rows split the way the APK's `PairPhoneBeanList` does: status 2/3 land in the
 * connected section and only offer a disconnect, everything else lands in history
 * and offers connect (status 1) or delete. Connect is refused past
 * [PairedPhone.MAX_CONNECTED] linked rows or while another connect is in flight,
 * matching `showMaxDialog` / `showConnectingToast`.
 */
fun LazyListScope.SettingsPairedPhonesPage(
    phones: List<PairedPhone>?,
    actionStatus: PhoneActionStatus?,
    onConnect: (String) -> Unit,
    onDisconnect: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismissStatus: () -> Unit,
) {
    if (phones == null) {
        PageItem(key = "paired") {
            NotReportedRow()
        }
        return
    }

    val linked = phones.filter { it.isConnected }
    val history = phones.filterNot { it.isConnected }
    val connecting = phones.any { it.isConnecting }
    val atLimit = linked.size >= PairedPhone.MAX_CONNECTED

    val statusMessage = actionStatus?.let { phoneActionStatusMessage(it) }
    if (statusMessage != null) {
        SettingsGroup(key = "paired-status") {
            PhoneActionStatusRow(
                message = statusMessage,
                onDismiss = onDismissStatus,
            )
        }
    }

    SettingsGroup(key = "paired-connected", title = "Connected") {
        if (linked.isEmpty()) {
            ArrowPreference(
                title = "No connected phones",
                summary = "Up to ${PairedPhone.MAX_CONNECTED} phones can stay linked",
            )
        }
        for (phone in linked.sortedBy { it.displayName() }) {
            PhoneRow(
                phone = phone,
                summary = listOfNotNull(
                    phone.mac,
                    if (phone.isConnecting) "Connecting" else null,
                ).joinToString(" · "),
                actionLabel = "Disconnect",
                actionEnabled = !connecting,
                onAction = { onDisconnect(phone.mac) },
            )
        }
    }

    SettingsGroup(key = "paired-history", title = "History") {
        if (history.isEmpty()) {
            ArrowPreference(
                title = "No other phones",
                summary = "Phones the headset remembers but is not linked to",
            )
        }
        for (phone in history.sortedBy { it.displayName() }) {
            HistoryRow(
                phone = phone,
                connectEnabled = !connecting && !atLimit && phone.isAvailable,
                atLimit = atLimit,
                connecting = connecting,
                onConnect = { onConnect(phone.mac) },
                onDelete = { onDelete(phone.mac) },
            )
        }
    }
}

@Composable
private fun PhoneRow(
    phone: PairedPhone,
    summary: String,
    actionLabel: String,
    actionEnabled: Boolean,
    onAction: () -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }

    ArrowPreference(
        title = phone.displayName(),
        summary = summary,
        icon = HqIcons.Phone,
        onClick = { showConfirm = true },
    )

    if (showConfirm) {
        OverlayDialog(
            show = true,
            title = "$actionLabel ${phone.displayName()}?",
            summary = when (actionLabel) {
                "Disconnect" -> "The phone stays paired and can reconnect later."
                else -> "The phone is removed from the headset's list."
            },
            onDismissRequest = { showConfirm = false },
        ) {
            DialogActions(
                confirmLabel = actionLabel,
                onConfirm = {
                    showConfirm = false
                    onAction()
                },
                onDismiss = { showConfirm = false },
                confirmEnabled = actionEnabled,
            )
        }
    }
}

@Composable
private fun HistoryRow(
    phone: PairedPhone,
    connectEnabled: Boolean,
    atLimit: Boolean,
    connecting: Boolean,
    onConnect: () -> Unit,
    onDelete: () -> Unit,
) {
    var showActions by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    val summary = when {
        phone.isConnecting -> "Connecting"
        atLimit -> "Disconnect a phone to connect another"
        connecting -> "Another connect is in progress"
        else -> phone.mac
    }

    ArrowPreference(
        title = phone.displayName(),
        summary = summary,
        icon = HqIcons.Phone,
        onClick = { showActions = true },
    )

    if (showActions) {
        OverlayDialog(
            show = true,
            title = phone.displayName(),
            summary = phone.mac,
            onDismissRequest = { showActions = false },
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActionButton(
                    text = "Connect",
                    icon = HqIcons.Link,
                    style = ActionStyle.Primary,
                    enabled = connectEnabled,
                    onClick = {
                        showActions = false
                        onConnect()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                ActionButton(
                    text = "Delete",
                    icon = HqIcons.Trash,
                    style = ActionStyle.Danger,
                    onClick = {
                        showActions = false
                        showDelete = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                ActionButton(
                    text = "Cancel",
                    onClick = { showActions = false },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showDelete) {
        OverlayDialog(
            show = true,
            title = "Delete ${phone.displayName()}?",
            summary = "The headset forgets this phone.",
            onDismissRequest = { showDelete = false },
        ) {
            DialogActions(
                confirmLabel = "Delete",
                onConfirm = {
                    showDelete = false
                    onDelete()
                },
                onDismiss = { showDelete = false },
                danger = true,
            )
        }
    }
}

@Composable
private fun PhoneActionStatusRow(
    message: String,
    onDismiss: () -> Unit,
) {
    ArrowPreference(
        title = message,
        summary = "Tap to dismiss",
        icon = HqIcons.Warning,
        onClick = onDismiss,
    )
}

/**
 * Human wording for the cmd 79 outcome codes `PairPhoneConfigActivity` branches on.
 * Success codes are not surfaced — the re-pulled list already shows the result.
 */
internal fun phoneActionStatusMessage(status: PhoneActionStatus): String? = when {
    status.isMaxReached -> "Too many phones connected"
    status.isBusy -> "Another connect is already in progress"
    status.status == PhoneActionStatus.STATUS_FAIL_HARD -> "The headset refused the request"
    status.isRetryable -> "Could not connect — tap the phone to retry"
    status.isSuccess -> null
    status.status == PhoneActionStatus.STATUS_IGNORED -> null
    else -> null
}
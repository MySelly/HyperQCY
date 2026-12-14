package dev.hyperqcy.protocol

/**
 * Paired-phone / multipoint device management
 * ([QcyCommandId.PHONE_INFO], APK `PairPhoneBeanList` / `PairPhoneBean`,
 * panel type 113 `PairPhoneConfigActivity`).
 *
 * **Report** payload is what `PairPhoneBeanList.setReceiveData` walks:
 *
 * ```
 * [count, (len, record[len])*n]
 * ```
 *
 * `count` is a plain u8 header the APK stores but never uses as a limit — the walk
 * is length-prefixed and stops on its own. Each record is `[status, mac(6), name…\0]`:
 * 1 status byte, 6 raw MAC bytes, then a NUL-terminated UTF-8 name (which may be
 * empty and is not necessarily NUL-terminated on the wire).
 *
 * Records shorter than 7 bytes cannot hold status + MAC and are skipped; so is a
 * trailing partial record. Unlike the alarm list this is **not** a fixed stride —
 * do not share parsers between the two.
 *
 * **Write** payload is what `QCYConnectManager.setPhoneBTAction` builds:
 *
 * ```
 * [action, mac(6)]
 * ```
 *
 * The MAC is the colon-stripped hex form of the target phone's address. Action ids
 * come from `PairPhoneConfigActivity`'s three call sites:
 * [Action.CONNECT] from a disconnected row, [Action.DELETE] from that same row in
 * edit mode, [Action.DISCONNECT] from a connected row.
 *
 * [QcyCommandId.PHONE_STATUS] (`PhoneStatusBean`) is the follow-up push:
 * `[mac(6), status]`, 7 bytes. The APK re-requests [QcyCommandId.PHONE_INFO] on
 * every status except 7; see [PhoneActionStatus].
 */
data class PairedPhone(
    val status: Int,
    val mac: String,
    val name: String,
) {
    /** `status` 2 or 3 — the APK's `connectList` split. */
    val isConnected: Boolean
        get() = status == STATUS_CONNECTED || status == STATUS_CONNECTED_ALT

    /** `status` 4 — only ever set locally after sending [Action.CONNECT]. */
    val isConnecting: Boolean
        get() = status == STATUS_CONNECTING

    /** `status` 1 — the actionable "history" row. Status 0 lands in the same list but is inert. */
    val isAvailable: Boolean
        get() = status == STATUS_DISCONNECTED

    /** The label the APK's rows show: the phone name, falling back to the address. */
    fun displayName(): String = name.ifBlank { mac }

    /** 7-byte write body for [action] against this phone. */
    fun toActionCommand(action: Action): QcyCommand = actionCommand(action, mac)

    /** Write opcodes, matching `setPhoneBTAction`'s `i` argument. */
    enum class Action(val wire: Int) {
        /** Make the headset connect to this phone. */
        CONNECT(1),

        /** Drop this phone from the headset's paired list. */
        DELETE(2),

        /** Drop the active link without unpairing. */
        DISCONNECT(3),
    }

    companion object {
        /** `PairPhoneConfigActivity.showMaxDialog` fires once this many are connected. */
        const val MAX_CONNECTED = 3

        /** Unknown / not actionable; still listed under history. */
        const val STATUS_UNKNOWN = 0

        /** Paired but not connected — the "history" row that offers connect / delete. */
        const val STATUS_DISCONNECTED = 1

        /** Connected. */
        const val STATUS_CONNECTED = 2

        /** Connected, alternate code the APK treats identically to [STATUS_CONNECTED]. */
        const val STATUS_CONNECTED_ALT = 3

        /** Connecting — local optimistic state only, never parsed off the wire. */
        const val STATUS_CONNECTING = 4

        /** Minimum record size: status + 6 MAC bytes. */
        const val MIN_RECORD = 7

        /** `AA:BB:CC:DD:EE:FF`, the form `PairPhoneBean` formats and `setPhoneBTAction` re-parses. */
        fun formatMac(bytes: ByteArray, offset: Int = 0): String {
            require(bytes.size - offset >= 6) { "need 6 mac bytes, have ${bytes.size - offset}" }
            return buildString {
                for (i in 0 until 6) {
                    if (i > 0) append(':')
                    append(String.format("%02X", bytes[offset + i].toInt() and 0xFF))
                }
            }
        }

        /**
         * Inverse of [formatMac]. Accepts colons, dashes or bare hex — the APK only
         * strips colons, but the extra separators are free and keep callers honest.
         */
        fun encodeMac(mac: String): ByteArray {
            val hex = mac.replace(":", "").replace("-", "").trim()
            require(hex.length == 12) { "mac must be 6 bytes: $mac" }
            return ByteArray(6) { index ->
                val pair = hex.substring(index * 2, index * 2 + 2)
                pair.toInt(16).toByte()
            }
        }

        /**
         * Parses the report body `[count, (len, record[len])*n]`.
         *
         * The walk is length-prefixed exactly as the APK's `while (i3 < size &&
         * (i2 = i3 + len) < size)` loop: a record is kept only when its body fits
         * entirely inside the buffer. Bodies without a count byte decode as an empty
         * list rather than a failure, so a bare "no phones" push is accepted.
         */
        fun decodeList(payload: ByteArray): List<PairedPhone> {
            val phones = ArrayList<PairedPhone>()
            var index = 1
            while (index < payload.size) {
                val len = payload[index].toInt() and 0xFF
                val end = index + len
                if (end >= payload.size) break
                if (len >= MIN_RECORD) {
                    phones.add(decodeRecord(payload, index + 1, len))
                }
                index = end + 1
            }
            return phones
        }

        /** One `[status, mac(6), name…\0]` body. */
        fun decodeRecord(body: ByteArray, offset: Int = 0, length: Int = body.size - offset): PairedPhone {
            require(length >= MIN_RECORD) { "record too short: $length" }
            val status = body[offset].toInt() and 0xFF
            val mac = formatMac(body, offset + 1)
            var end = offset + MIN_RECORD
            val limit = offset + length
            while (end < limit && body[end].toInt() != 0) {
                end++
            }
            val name = if (end == offset + MIN_RECORD) {
                ""
            } else {
                String(body, offset + MIN_RECORD, end - (offset + MIN_RECORD), Charsets.UTF_8)
            }
            return PairedPhone(status = status, mac = mac, name = name)
        }

        /** 7-byte action body: `[action, mac(6)]`. */
        fun actionCommand(action: Action, mac: String): QcyCommand =
            QcyCommand(QcyCommandId.PHONE_INFO, byteArrayOf(action.wire.toByte()) + encodeMac(mac))

        fun connectCommand(mac: String): QcyCommand = actionCommand(Action.CONNECT, mac)

        fun deleteCommand(mac: String): QcyCommand = actionCommand(Action.DELETE, mac)

        fun disconnectCommand(mac: String): QcyCommand = actionCommand(Action.DISCONNECT, mac)

        /** Statuses the APK treats as "already connected" when enforcing [MAX_CONNECTED]. */
        fun isLinkedStatus(status: Int): Boolean =
            status == STATUS_CONNECTED || status == STATUS_CONNECTED_ALT
    }
}

/**
 * Follow-up push ([QcyCommandId.PHONE_STATUS], APK `PhoneStatusBean`) after a
 * phone action: `[mac(6), status]`, 7 bytes.
 *
 * The status is the action outcome, not the paired-list status. From
 * `PairPhoneConfigActivity.onMessageReceive`:
 * 0 and 2 fail to connect (retryable), 1 / 3 / 5 / 8 succeed, 4 means the headset
 * is already at [PairedPhone.MAX_CONNECTED], 6 means another connect is already in
 * flight, 9 is a hard failure, and 7 is ignored outright.
 */
data class PhoneActionStatus(
    val mac: String,
    val status: Int,
) {
    /** The headset refused because its connected list is full. */
    val isMaxReached: Boolean get() = status == STATUS_MAX

    /** A connect is already in flight. */
    val isBusy: Boolean get() = status == STATUS_BUSY

    /** The action landed; the list should be re-pulled. */
    val isSuccess: Boolean get() = status in SUCCESS_STATUSES

    /** The action failed; [isRetryable] says whether sending CONNECT again is worth it. */
    val isFailure: Boolean get() = status in FAILURE_STATUSES

    val isRetryable: Boolean get() = status == 0 || status == 2

    companion object {
        /** Connect failed; the APK offers a retry. */
        const val STATUS_FAIL_SOFT = 0

        const val STATUS_OK = 1

        /** Connect failed; the APK offers a retry. */
        const val STATUS_FAIL_RETRY = 2

        const val STATUS_OK_ALT = 3

        /** The headset is already at `PairedPhone.MAX_CONNECTED`. */
        const val STATUS_MAX = 4

        const val STATUS_OK_ALT_2 = 5

        /** Another connect is already in flight. */
        const val STATUS_BUSY = 6

        /** The APK returns early and does not even re-pull the list. */
        const val STATUS_IGNORED = 7

        const val STATUS_OK_ALT_3 = 8

        /** Hard failure with no retry. */
        const val STATUS_FAIL_HARD = 9

        val SUCCESS_STATUSES: Set<Int> = setOf(STATUS_OK, STATUS_OK_ALT, STATUS_OK_ALT_2, STATUS_OK_ALT_3)

        val FAILURE_STATUSES: Set<Int> = setOf(STATUS_FAIL_SOFT, STATUS_FAIL_RETRY, STATUS_FAIL_HARD)

        /** `[mac(6), status]` — null when the body is short of the 7 bytes the APK requires. */
        fun decode(payload: ByteArray): PhoneActionStatus? {
            if (payload.size < 7) return null
            return PhoneActionStatus(
                mac = PairedPhone.formatMac(payload, 0),
                status = payload[6].toInt() and 0xFF,
            )
        }
    }
}
package dev.hyperqcy.protocol

/**
 * The generic "single value" picker — an on/off switch paired with a selected index,
 * carried in one 2-byte little-endian value.
 *
 * This is the shape behind the APK's *AI picking* screen (panel type 117,
 * `AIPickingActivity` / `AIPickJson`), which is a plain list of `PickItemBean(name,
 * index)` rows under one switch:
 *
 * * the switch is read as `value & 0xFF == 1` and written as `[on?1:0, cachedIndex]`
 *   — the APK keeps the selected index in its own single-value cache and re-sends it
 *   so a plain toggle never clears the choice;
 * * picking row *i* writes `[switchChecked?1:0, i]` and then re-requests the command.
 *
 * Reports arrive as `SingleDataBean` (`DataBean.getDataBean`'s default branch: any
 * command id not in its switch list whose payload is ≤ 2 bytes), so the value is
 * assembled little-endian from byte 0 (switch) and byte 1 (index).
 *
 * Both the command id and the item names/labels come from the control-panel JSON the
 * official app downloads per device — they are **not** baked into the APK. HyperQCY
 * therefore cannot invent a command id or a list of choices; it only models the wire
 * shape so any panel-driven picker the device reports can be decoded and written.
 */
data class SingleValuePicker(
    val enabled: Boolean,
    val index: Int,
) {
    /** `[on ? 1 : 0, index]` — the only write shape either control produces. */
    fun encode(): ByteArray = byteArrayOf(
        if (enabled) 1 else 0,
        index.coerceIn(0, 0xFF).toByte(),
    )

    fun toCommand(cmdId: Int): QcyCommand = QcyCommand(cmdId, encode())

    companion object {
        /** `SingleDataBean` only decodes payloads of 1 or 2 bytes. */
        const val MAX_BYTES = 2

        /**
         * `SingleDataBean.setReceiveData`: 1 byte is the switch alone; 2+ bytes are
         * `low | high << 8`. Longer payloads are not single values in the APK.
         */
        fun decode(payload: ByteArray): SingleValuePicker? {
            if (payload.isEmpty() || payload.size > MAX_BYTES) return null
            val enabled = (payload[0].toInt() and 0xFF) == 1
            val index = if (payload.size > 1) payload[1].toInt() and 0xFF else 0
            return SingleValuePicker(enabled, index)
        }
    }
}

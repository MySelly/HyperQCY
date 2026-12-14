package dev.hyperqcy.protocol

/**
 * Touch check — the APK's `TouchCheckActivity` / `TouchCheckView` test screen.
 *
 * The flow is entirely command 13 ([QcyCommandId.TEST_MODE], `TestModeDataBean`):
 *
 * * entering the screen writes test mode on — `[13, 1, 1]` (`getTestModeCMD(true)`);
 * * leaving it writes test mode off — `[13, 1, 2]`;
 * * while test mode is on the headset pushes `[value]` reports: `1` means a touch was
 *   registered (the APK restarts its 60-second timer and hides the exit dialog), `2`
 *   means the timer expired and the APK offers to keep testing or leave, and any other
 *   value is the id of the gesture that was just touched, which highlights that row.
 *
 * Which gestures exist comes from panel JSON (`touchCheckJson.funcIDs`). The ids the
 * APK labels are the `funcname_*` array in `TouchCheckView`, indexed from 3:
 * `cleft, cright, dleft, dright, sleft, sright, fleft, fright, lleft, lright` — i.e.
 * click / double / 三(san) / 四(si) / long, left then right. Those names are in the
 * APK, so [gestureLabel] can label them; a device reporting an id outside the table is
 * the only case the UI has to fall back on.
 */
object TouchTest {
    /** Report `[0] == 1`: a touch registered, restart the idle timer. */
    const val REPORT_ON = 1

    /** Report `[0] == 2`: the idle timer expired. */
    const val REPORT_OFF = 2

    /** Idle timeout the APK arms after entering the screen (`TouchTimeOut`). */
    const val IDLE_TIMEOUT_MILLIS = 60_000L

    /** First and last gesture ids in `TouchCheckView.funcStrings`. */
    const val FIRST_GESTURE_ID = 3
    const val LAST_GESTURE_ID = 12

    /** `TestModeDataBean.getTestModeCMD(on)` — `[13, 1, on ? 1 : 2]`. */
    fun command(enabled: Boolean): QcyCommand = SettingsCommands.testMode(enabled)

    /** `TestModeDataBean.setReceiveData`: the report is a single byte. */
    fun decodeReport(payload: ByteArray): Int? =
        payload.firstOrNull()?.let { it.toInt() and 0xFF }

    private val GESTURES = mapOf(
        3 to "Left tap",
        4 to "Right tap",
        5 to "Left double tap",
        6 to "Right double tap",
        7 to "Left triple tap",
        8 to "Right triple tap",
        9 to "Left quadruple tap",
        10 to "Right quadruple tap",
        11 to "Left long press",
        12 to "Right long press",
    )

    /** Label for a reported gesture id, or null when the id is outside the APK table. */
    fun gestureLabel(id: Int): String? = GESTURES[id]

    /** Every gesture id the APK shows, in its own order. */
    val gestureIds: List<Int> = GESTURES.keys.toList()
}

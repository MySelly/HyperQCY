package dev.hyperqcy.protocol

/**
 * Head-gesture action config — the APK's panel type 114 `HeadActionConfigActivity`.
 *
 * Two commands, and they are **not** the same shape (an earlier HyperQCY model got
 * this backwards):
 *
 * - [QcyCommandId.HEAD_ACTION] (80) is the **master enable**, a single value. The APK
 *   writes it through `QCYConnectManager.setSingleValue(mac, 80, enabled ? 1 : 0)` and
 *   reads it back through `SingleDataBean` — one byte, `1` on / `0` off. See
 *   [SettingsCommands.headActionEnable].
 * - [QcyCommandId.SENSOR_CONFIG] (81) is the **eventID → funCmd pair map**, the thing
 *   `SensorFuncDataBean` walks as `[key][fun]` stride-2 pairs. The APK writes **one
 *   pair per change** (`QCYConnectManager.setHeadAction(mac, eventID, funCmd)` →
 *   `setBytesValue(mac, 81, [eventID, funCmd])`), not the whole map. See
 *   [SettingsCommands.headAction].
 *
 * The event catalog is **panel-JSON defined per device model** and fetched from QCY's
 * server — `HeadActionConfigActivity` reads it out of the `objJson` intent extra
 * (`ActionConfigData` / `EventItemData` / `FunItemData`). Nothing in the APK hard-codes
 * head-gesture event ids or their labels, so HyperQCY must not invent them either: a
 * catalog the app is given wins, and otherwise the events the headset itself reported on
 * cmd 81 are listed with honest fallback names. The *function* ids are a different story
 * — those are the shared `FunCons` table, which [DEFAULT_FUNCTION_LIST] ships.
 */

/**
 * One assignable function: a display name plus its `FunCons` wire id.
 *
 * Mirrors the APK's `FunItemData(name, cmd)`. [cmd] is in the `FunCons` id space
 * (0–13), not a per-event code — confirmed by `EarphoneKey.setCmdBytes` which packs
 * `format("%02x%02x", eventID, cmd)`.
 */
data class HeadActionFun(
    val name: String = "",
    val cmd: Int = -1,
) {
    init {
        require(cmd in -1..0xFF) { "function id out of range: $cmd" }
    }

    /** Matches [TouchAction] when this is a `FunCons` id HyperQCY knows. */
    val touchAction: TouchAction?
        get() = TouchAction.fromWire(cmd)
}

/**
 * One head gesture the user can assign. Mirrors the APK's
 * `EventItemData(eventID, name, showTitle, helpTip, list, defaultFun)`.
 *
 * [list] is the per-event function catalog from panel JSON; when it is empty the UI
 * falls back to [DEFAULT_FUNCTION_LIST]. [defaultFun] is what the APK pre-selects when
 * the device has not answered cmd 81 for this event yet.
 */
data class HeadActionEvent(
    val eventId: Int = -1,
    val name: String = "",
    val showTitle: String = "",
    val helpTip: String = "",
    val list: List<HeadActionFun> = emptyList(),
    val defaultFun: Int = -1,
) {
    init {
        require(eventId in -1..0xFF) { "event id out of range: $eventId" }
        require(defaultFun in -1..0xFF) { "default function id out of range: $defaultFun" }
    }

    /** Picker title: the APK prefers `showTitle` and only falls back to `name`. */
    val title: String
        get() = showTitle.ifBlank { name }.ifBlank { fallbackName(eventId) }

    /** Functions offered for this event — the panel list, else the shared default. */
    val functions: List<HeadActionFun>
        get() = list.ifEmpty { DEFAULT_FUNCTION_LIST }

    /** Current selection given the reported cmd 81 map, falling back to [defaultFun]. */
    fun resolvedFun(reported: Map<Int, Int>): Int {
        reported[eventId]?.let { return it }
        if (defaultFun >= 0) return defaultFun
        return TouchAction.NONE.wireId
    }

    companion object {
        /**
         * Honest placeholder for an event id the app was never given a name for.
         * The APK has no baked-in head-gesture labels, so HyperQCY does not invent one.
         */
        fun fallbackName(eventId: Int): String = "Gesture $eventId"

        /** Builds a minimal event from an id the headset reported on cmd 81. */
        fun fromReportedId(eventId: Int): HeadActionEvent =
            HeadActionEvent(eventId = eventId, name = fallbackName(eventId))
    }
}

/** A gesture-type tab. Mirrors the APK's `ActionConfigData(keyID, keyName, icon, keyImg, events)`. */
data class HeadActionGroup(
    val keyId: Int = 0,
    val keyName: String = "",
    val events: List<HeadActionEvent> = emptyList(),
)

/** The whole panel-114 catalog: one or more gesture-type groups. */
data class HeadActionCatalog(val groups: List<HeadActionGroup> = emptyList()) {
    val events: List<HeadActionEvent>
        get() = groups.flatMap { it.events }

    fun event(eventId: Int): HeadActionEvent? = events.firstOrNull { it.eventId == eventId }

    /** Function list offered for [eventId] — the event's own list, else the default. */
    fun functionsFor(eventId: Int): List<HeadActionFun> = event(eventId)?.functions ?: DEFAULT_FUNCTION_LIST

    /** Picker title for [eventId] — the event's title, else the honest fallback. */
    fun titleFor(eventId: Int): String = event(eventId)?.title ?: HeadActionEvent.fallbackName(eventId)

    /** Current selection for [eventId] given the reported cmd 81 map. */
    fun resolvedFun(eventId: Int, reported: Map<Int, Int>): Int =
        event(eventId)?.resolvedFun(reported) ?: reported[eventId] ?: TouchAction.NONE.wireId

    /**
     * Catalog covering exactly the event ids the headset reported. Names are the
     * honest fallbacks — see [HeadActionEvent.fallbackName].
     */
    fun covering(reportedEventIds: Collection<Int>): HeadActionCatalog {
        val known = events.associateBy { it.eventId }
        val merged = reportedEventIds.toSortedSet().map { id ->
            known[id] ?: HeadActionEvent.fromReportedId(id)
        }
        if (merged.isEmpty()) return this
        return HeadActionCatalog(groups = listOf(HeadActionGroup(keyId = 0, keyName = "Head controls", events = merged)))
    }

    companion object {
        /** Empty catalog: everything falls back to reported ids + shared function list. */
        val EMPTY = HeadActionCatalog()
    }
}

/**
 * The `FunCons` function list the official app offers when panel JSON does not narrow
 * it: ids 0–7 and 10–13. Ids 8/9/14/15 are HyperQCY extensions and stay out of the
 * default list — see [TouchAction.official].
 */
val DEFAULT_FUNCTION_LIST: List<HeadActionFun> =
    TouchAction.entries.filter { it.official }.map { HeadActionFun(name = it.label, cmd = it.wireId) }
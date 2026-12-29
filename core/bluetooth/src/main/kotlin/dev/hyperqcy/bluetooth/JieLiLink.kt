package dev.hyperqcy.bluetooth

import dev.hyperqcy.protocol.AdvNoiseMode
import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.ClassicEqualizer
import dev.hyperqcy.protocol.H3Commands
import dev.hyperqcy.protocol.JieLiAdvInfo
import dev.hyperqcy.protocol.JieLiCommands
import dev.hyperqcy.protocol.JieLiEq
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.EqSettings
import dev.hyperqcy.protocol.TouchSettings
import dev.hyperqcy.protocol.QcyCommandId
import dev.hyperqcy.protocol.QcyUuids
import dev.hyperqcy.protocol.RcspFrame
import dev.hyperqcy.protocol.RcspPacket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * RCSP link to a JieLi headset.
 *
 * Requests are written to [QcyUuids.JIELI_WRITE] and responses arrive on
 * [QcyUuids.JIELI_NOTIFY], possibly fragmented or several at once; [onNotification]
 * reassembles frames and completes the matching pending request by sequence number.
 *
 * Three firmware generations are handled:
 *
 * * **H3-style** ([h3]) — QCY custom commands on opcode `FF`, state reports on opcode `C1`.
 *   The device pushes responses asynchronously, so writes are fire-and-forget.
 * * **New JieLi** — QCY custom commands (`FE 01 <cmd>` reads, `[cmd][len][data]` writes).
 * * **Old JieLi** — ADV info attributes, see [dev.hyperqcy.protocol.QcyAdvertisement.isNewJieLi].
 */
class JieLiLink(
    private val client: GattLink,
    newFirmware: Boolean?,
    h3: Boolean = false,
    deviceName: String? = null,
) {
    /** Advertised or reported model name, used for model-specific ADV mode numbering. */
    @Volatile
    var deviceName: String? = deviceName
    /** null until the advertisement (or a probe) tells us which firmware branch to use. */
    private var newFirmware: Boolean? = if (h3) true else newFirmware

    /**
     * Whether to treat this link as the H3 family (status handshake and ADV reports).
     *
     * A headset that did not advertise a name starts on the generic branch; when its ADV
     * device-name attribute reveals an H3-family model, [adoptH3] upgrades the link.
     */
    private var h3: Boolean = h3

    private companion object {
        const val RESPONSE_TIMEOUT_MS = 4_000L
        const val PROBE_TIMEOUT_MS = 2_000L
        const val MAX_BUFFER = 4096

        /** Matches `Thread.sleep(10)` between reads in the vendor app. */
        const val READ_GAP_MS = 10L
    }

    private val _packets = MutableSharedFlow<RcspPacket>(extraBufferCapacity = 32)
    val packets: SharedFlow<RcspPacket> = _packets.asSharedFlow()

    private var buffer = ByteArray(0)
    private var sequence = 0
    private val awaiting = java.util.concurrent.ConcurrentHashMap<Int, CompletableDeferred<RcspPacket>>()

    @Volatile
    var currentNoise: AdvNoiseMode? = null
        private set

    @Volatile
    var currentTouchSettings: TouchSettings? = null
        private set

    /** Last graphic-equaliser report (`GET_SYS_INFO`), used by models without parametric EQ. */
    @Volatile
    var currentClassicEq: ClassicEqualizer? = null
        private set

    /**
     * True once the headset has reported ANC state through a custom response.
     *
     * Kept for diagnostics only: the vendor app picks the ANC write transport from the model
     * family, never from which read happened to answer. Older JieLi firmware always writes the
     * ADV-info noise attribute, so a stray custom answer must not switch it to command 23.
     */
    @Volatile
    private var customAncReported = false

    suspend fun start() {
        client.enableNotifications(QcyUuids.JIELI_SERVICE, QcyUuids.JIELI_NOTIFY)
        if (newFirmware == null) probeFirmware()
        refresh()
    }

    /**
     * Switches to the H3-family flow after the headset named itself.
     *
     * Scanning only sees what the advertisement carries; a unit that advertises no name is
     * registered as "QCY headset" and starts on the generic branch. The ADV device-name
     * attribute (type 1) reveals the real model, and this re-runs the handshake that only
     * the H3 flow sends.
     */
    suspend fun adoptH3() {
        if (h3) return
        h3 = true
        newFirmware = true
        refresh()
    }

    /**
     * Asks only for the battery level.
     *
     * JieLi firmware pushes battery on its own schedule only rarely, and some models never do;
     * the vendor app polls it instead. Without this the value read once at connect would stay
     * frozen for the whole session.
     */
    suspend fun requestBattery() {
        if (newFirmware != true) {
            // Old firmware carries the level in the ADV-info battery attribute, but some
            // models only answer the custom read; a duplicate answer is harmless.
            sendPaced(RcspFrame.getAdvInfo(nextSequence(), JieLiAdvInfo.MASK_BATTERY))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.batteryRequest()))
            return
        }
        if (h3) {
            // The H3 answers the custom battery read empty; its status handshake carries it.
            sendPaced(H3Commands.statusQuery(nextSequence()))
            return
        }
        send(RcspFrame.custom(nextSequence(), JieLiCommands.batteryRequest()))
    }

    /** Asks the device for its current battery and noise-control state. */
    suspend fun refresh() {
        if (newFirmware != true) {
            request(RcspFrame.getAdvInfo(nextSequence(), JieLiAdvInfo.MASK_ALL))
            // Old JieLi still answers the custom reads the vendor app uses for EQ. Some units
            // also answer the custom ANC and button reads; other ADV-era units (a T13 ANC
            // probe showed 0 of 127 ids with data) ACK every one empty and expose their state
            // only through the ADV attributes and `C1` reports. Space the reads like the
            // vendor app so the later answers are not dropped.
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.EQ)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.EQ_PARAMS)))
            // Models without a panel-defined parametric EQ (the T13 ANC among them) keep the
            // curve in the JieLi SDK equaliser instead; the vendor app reads it with
            // `getEqInfo()` on opcode 7.
            sendPaced(RcspFrame.getSysInfo(nextSequence(), JieLiEq.readBody()))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.batteryRequest()))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.ancRequest()))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.KEY_FUNCTION)))
            // A T13 ANC ACKs every custom read empty; units that do answer still override the
            // optimistic default the session sets for old firmware.
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.MUSIC_MODE)))
            return
        }

        // H3 firmware reports its state as ADV-info triples on the same opcode (`C1`):
        // `04 00 <battery>` and `07 01 "QCY H3"` come in the short reply to the status
        // handshake, while the full set — including type 2 with the button map (sides
        // 3/5/7/9, slots 1-5 and 0x81-0x85) — answers `GET_ADV_INFO`. The two answers carry
        // consecutive sequence numbers, so both requests are needed. The custom reads below
        // are the vendor app's own sequence and are kept for fidelity, but a firmware probe
        // showed the H3 ACKs every one of them empty even at 40 ms spacing.
        if (h3) {
            sendPaced(H3Commands.statusQuery(nextSequence()))
            sendPaced(RcspFrame.getAdvInfo(nextSequence(), JieLiAdvInfo.MASK_ALL))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.KEY_FUNCTION)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.batteryRequest()))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.SLEEP_MODE)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.MONITOR)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.PAIR_NAME)))
            sendPaced(H3Commands.noiseQuery(nextSequence()))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.EQ)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.EQ_PARAMS)))
            sendPaced(RcspFrame.getSysInfo(nextSequence(), JieLiEq.readBody()))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.JIELI_GAME_MODE)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.GAME_CONFIG)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.ENV_ADAPTATION)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.VOICE_NAME)))
            // Newer H3-family firmware answers these custom reads (the H3S probe returned
            // data for 20/29/31/35/36/45/46); older H3 units ACK them empty, harmlessly.
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.AUTO_POWER_OFF)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.TONE_VOLUME)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.STANDBY)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.LDAC)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.MORE_DEVICE)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.SPACE_AUDIO)))
            sendPaced(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.MUSIC_MODE)))
            return
        }
        // Attribute reports carry the model name, button map and balance. Without this a
        // headset that advertised no name would stay unrecognised and its balance (ADV
        // type 12, the H3S's only balance path) would never be read.
        sendPaced(RcspFrame.getAdvInfo(nextSequence(), JieLiAdvInfo.MASK_ALL))
        // The H3S ignores MASK_ALL and instead answers the status handshake with a full
        // `C1` push (name, battery, button map, balance). It is a read-only request, so
        // send it here as well; the reply is what lets the session adopt the real model.
        sendPaced(H3Commands.statusQuery(nextSequence()))
        send(RcspFrame.custom(nextSequence(), JieLiCommands.batteryRequest()))
        send(RcspFrame.custom(nextSequence(), JieLiCommands.ancRequest()))
        send(RcspFrame.getSysInfo(nextSequence(), JieLiEq.readBody()))
        if (!h3) {
            send(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.EQ)))
            send(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.EQ_PARAMS)))
            send(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.KEY_FUNCTION)))
            send(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.JIELI_GAME_MODE)))
            // Remaining A001-numbered features, in OpenQCY RefreshAsync order. A headset
            // that does not support an id simply never answers it, leaving that state null.
            for (id in QcyCommandId.REFRESH_COMMANDS) {
                if (id == QcyCommandId.EQ_PARAMS || id == QcyCommandId.KEY_FUNCTION ||
                    id == QcyCommandId.GAME_MODE || id == QcyCommandId.ANC_SETTING ||
                    id == QcyCommandId.BATTERY
                ) {
                    continue
                }
                send(RcspFrame.custom(nextSequence(), JieLiCommands.read(id)))
            }
        }
    }

    /**
     * Applies a noise-control mode / scene change.
     *
     * New firmware takes the custom-command triple `[23, 3, mode, subScene, noiseValue]`.
     * ADV-era firmware (the T13 ANC among them) acknowledges that triple but does not apply
     * it: a firmware probe on a T13 ANC showed every custom write and read answered with an
     * empty ACK, while its real state — noise mode included — only travelled on the ADV
     * attributes (`C1` reports, type 11). So on the old branch the requested mode is also
     * written through `SET_ADV_INFO` type 11, which is the same attribute its strength
     * slider already uses. The device-reported gain window is preserved when one exists;
     * a window is never invented.
     */
    suspend fun setAnc(setting: AncSetting) {
        send(
            RcspFrame.custom(
                nextSequence(),
                JieLiCommands.setAnc(setting),
                // The vendor app sends these through sendCommandAsync, which sets the RCSP
                // response-request flag even when the headset reports state separately.
                wantsResponse = true,
            ),
        )
        if (newFirmware == true) return

        val known = currentNoise
        val modeValue = setting.mode.advValueFor(deviceName)
        val value = if (known != null && known.hasGainWindow) {
            AdvNoiseMode(modeValue, known.minGain, known.maxGain, known.currentGain)
                .encode()
        } else {
            AdvNoiseMode(modeValue, 0, 0, 0).encodeModeOnly()
        }
        sendPaced(RcspFrame.setAdvInfo(nextSequence(), JieLiAdvInfo.TYPE_NOISE_MODE, value))
        currentNoise = AdvNoiseMode(
            mode = modeValue,
            minGain = known?.minGain ?: 0,
            maxGain = known?.maxGain ?: 0,
            currentGain = known?.currentGain ?: 0,
        )
    }

    /**
     * Applies an ANC strength percentage (0..100).
     *
     * On new firmware this is the same command-23 triple the vendor app writes; on older
     * firmware it is ADV attribute type 11 carrying the *device-reported* gain window
     * (`setCurrentNoiseMode` → `modifyAdvInfo(11, noiseMode.toData())`). When the window is
     * unknown, ask for it; if the headset still has not reported one, write the mode alone
     * (`[mode, 0]`) rather than inventing a window, which that firmware rejects.
     *
     * The command-23 triple always carries a mode and a scene next to the strength, so [active]
     * must be the setting in effect: anything else would switch the headset away from it.
     */
    suspend fun setAncLevel(levelPercent: Int, active: AncSetting? = null) {
        val level = levelPercent.coerceIn(0, 100)
        if (newFirmware == true) {
            val mode = active?.mode ?: currentNoise?.noiseModeFor(deviceName) ?: NoiseMode.ANC
            // ADV reports carry no scene and leave it at 0; the firmware expects 1 outside "off".
            val subScene = when {
                mode == NoiseMode.OFF -> 0
                else -> active?.subScene?.takeIf { it != 0 } ?: 1
            }
            send(
                RcspFrame.custom(
                    nextSequence(),
                    JieLiCommands.setAnc(
                        AncSetting(mode, subScene = subScene, level = level),
                    ),
                    wantsResponse = true,
                ),
            )
            return
        }

        val known = currentNoise ?: requestNoiseMode()
        if (known == null || !known.hasGainWindow) {
            request(
                RcspFrame.setAdvInfo(
                    nextSequence(),
                    JieLiAdvInfo.TYPE_NOISE_MODE,
                    AdvNoiseMode(
                        known?.mode ?: NoiseMode.ANC.advValueFor(deviceName),
                        0,
                        0,
                        0,
                    ).encodeModeOnly(),
                ),
            )
            return
        }
        val gain = known.minGain + (known.maxGain - known.minGain) * level / 100
        val noise = AdvNoiseMode(
            mode = known.mode,
            minGain = known.minGain,
            maxGain = known.maxGain,
            currentGain = gain,
        )
        request(RcspFrame.setAdvInfo(nextSequence(), JieLiAdvInfo.TYPE_NOISE_MODE, noise.encode()))
        currentNoise = noise
    }

    suspend fun setEqualizer(setting: EqSettings) {
        send(RcspFrame.custom(nextSequence(), JieLiCommands.write(setting.command, setting.payload())))
    }

    /** Re-reads the SDK graphic equaliser (opcode 7). */
    suspend fun requestClassicEq() {
        send(RcspFrame.getSysInfo(nextSequence(), JieLiEq.readBody()))
    }

    /** Writes the SDK graphic equaliser (opcode 8), the vendor app's `setEQ` transport. */
    suspend fun setClassicEq(eq: ClassicEqualizer) {
        send(RcspFrame.setSysInfo(nextSequence(), JieLiEq.writeBody(eq)))
        currentClassicEq = eq
    }

    suspend fun setGameMode(enabled: Boolean) {
        if (newFirmware == true) {
            // QCY's JLDeviceImpl.setGameMode uses custom command [09, 01, state].
            // H3/new-JL firmware defines 1=on and 2=off; command 74 is for A001.
            send(
                RcspFrame.custom(
                    nextSequence(),
                    byteArrayOf(
                        QcyCommandId.JIELI_GAME_MODE.toByte(),
                        1,
                        if (enabled) 1 else 2,
                    ),
                    wantsResponse = true,
                ),
            )
            return
        }

        // Older JieLi firmware stores game mode in ADV attribute type 5 (opposite polarity).
        send(
            RcspFrame.setAdvInfo(
                nextSequence(),
                type = 5,
                value = byteArrayOf(if (enabled) 2 else 1),
            ),
        )
    }

    /**
     * Sends an arbitrary QCY CUSTOM command (`[cmd][len][data…]`) on the RCSP CUSTOM
     * opcode, the same path `setEqualizer` uses. Used for every feature that is not
     * JieLi-specific so the A001 and RCSP transports share one setter surface.
     */
    suspend fun sendCustom(command: Int, data: ByteArray) {
        send(
            RcspFrame.custom(
                nextSequence(),
                JieLiCommands.write(command, data),
                wantsResponse = true,
            ),
        )
    }

    /** Asks the device to push one feature via `FE 01 <cmd>`. */
    suspend fun requestCustom(command: Int) {
        send(RcspFrame.custom(nextSequence(), JieLiCommands.read(command)))
    }

    /**
     * Writes stereo balance through ADV attribute 12.
     *
     * Newer firmware (the H3S among them) leaves custom command 22 unanswered and keeps the
     * balance in ADV info; 50 is centre, matching the 0..100 scale command 22 uses.
     */
    suspend fun setAdvBalance(percent: Int) {
        send(
            RcspFrame.setAdvInfo(
                nextSequence(),
                JieLiAdvInfo.TYPE_BALANCE,
                byteArrayOf(percent.coerceIn(0, 100).toByte()),
            ),
        )
    }

    /** True when the advertisement (or a probe) identified the new-firmware branch. */
    val usesNewFirmware: Boolean
        get() = newFirmware == true

    /**
     * Writes the old-firmware sleep / touch-enable toggle through ADV attribute 10.
     *
     * The vendor SDK's old-firmware branch (`setSleepMode`) writes `2` for on and `1` for
     * off via `modifyAdvInfo(10, …)`, the opposite polarity of custom command 16.
     */
    suspend fun setAdvSleepMode(enabled: Boolean) {
        sendPaced(
            RcspFrame.setAdvInfo(
                nextSequence(),
                JieLiAdvInfo.TYPE_SLEEP_MODE,
                byteArrayOf(if (enabled) 2 else 1),
            ),
        )
    }

    /**
     * Asks for the state handshake frames the diagnostic probe wants to observe.
     *
     * H3-class firmware reports battery, noise state and the button map as unprompted pushes
     * on opcode `C1` (and, on older firmware, ADV info), not as answers to a custom read, and
     * it only sends them while it has a reason to: a connection, or this handshake. Sending
     * the same read-only requests [refresh] sends makes the headset report again during a
     * probe run, so the probe can record those frames. No state is written.
     */
    suspend fun provokeReports() {
        sendPaced(H3Commands.statusQuery(nextSequence()))
        sendPaced(RcspFrame.getAdvInfo(nextSequence(), JieLiAdvInfo.MASK_ALL))
    }

    /**
     * Read-only firmware probe: one `FE 01 <cmd>` request, matched to its answer by sequence.
     *
     * H3-class firmware also pushes reports on other opcodes without echoing the request
     * sequence, so the decoded packet stream is watched for the same command id as well;
     * whichever answer arrives first wins. Returns the encoded request and the response
     * packet (any opcode, not just CUSTOM), or null after [timeoutMs]. Used only by the
     * diagnostics screen; no state is written.
     */
    suspend fun probe(command: Int, timeoutMs: Long): Pair<ByteArray, RcspPacket?> {
        val frame = RcspFrame.custom(nextSequence(), JieLiCommands.read(command))
        val encoded = RcspFrame.encode(frame)
        val response = coroutineScope {
            val answer = CompletableDeferred<RcspPacket>()
            // Subscribed before the write: a fast answer must not be missed.
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                packets.first { it.matchesProbedCommand(command) }.also(answer::complete)
            }
            val requester = launch {
                request(frame, timeoutMs)?.let(answer::complete)
            }
            withTimeoutOrNull(timeoutMs) { answer.await() }.also {
                watcher.cancel()
                requester.cancel()
            }
        }
        return encoded to response
    }

    private fun RcspPacket.matchesProbedCommand(command: Int): Boolean =
        !isCommand && JieLiCommands.parseResponse(payload)?.command == command

    /**
     * Asks for one ADV attribute type; see [QcySession.probeAdvAttribute].
     *
     * A reply may carry several attributes and can arrive on the status opcode, so it counts
     * only when the requested type is actually present. A bare ACK on the same sequence is
     * ignored and the wait continues.
     */
    suspend fun probeAdvType(type: Int, timeoutMs: Long): Pair<ByteArray, RcspPacket?> {
        val frame = RcspFrame.getAdvInfo(nextSequence(), 1 shl type)
        val encoded = RcspFrame.encode(frame)
        val response = coroutineScope {
            val answer = CompletableDeferred<RcspPacket>()
            // Subscribed before the write: a fast answer must not be missed.
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                packets.first { it.carriesAdvType(type) }.also(answer::complete)
            }
            val requester = launch {
                request(frame, timeoutMs)?.takeIf { it.carriesAdvType(type) }
                    ?.let(answer::complete)
            }
            withTimeoutOrNull(timeoutMs) { answer.await() }.also {
                watcher.cancel()
                requester.cancel()
            }
        }
        return encoded to response
    }

    private fun RcspPacket.carriesAdvType(type: Int): Boolean =
        !isCommand && JieLiAdvInfo.parse(payload).attributes.containsKey(type)

    /**
     * Re-reads the button/touch map on demand.
     *
     * The map is normally part of [refresh], but a dropped answer leaves it unknown until the
     * next reconnect; this asks again without disturbing any other state.
     */
    suspend fun requestKeyFunctions() {
        if (h3) {
            // The H3 ACKs the custom button read (cmd 43) empty at any spacing; its map is
            // in the full `GET_ADV_INFO` reply on opcode `C1` (the status handshake itself
            // only returns battery and the name). Ask for that instead, so "Read buttons
            // again" actually returns a map on this firmware.
            sendPaced(RcspFrame.getAdvInfo(nextSequence(), JieLiAdvInfo.MASK_ALL))
            return
        }
        if (newFirmware != true) {
            request(RcspFrame.getAdvInfo(nextSequence(), JieLiAdvInfo.MASK_ALL))
            // The T13 ANC answers the custom button read even on the ADV-based branch.
            send(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.KEY_FUNCTION)))
            return
        }
        send(RcspFrame.custom(nextSequence(), JieLiCommands.read(QcyCommandId.KEY_FUNCTION)))
    }

    suspend fun setTouchAction(settings: TouchSettings, gesture: Int, action: Int) {
        if (gesture < 0) {
            // Bulk write: one frame per gesture, in key order like the vendor's `saveKeyFunction`.
            for ((id, function) in settings.actions.toSortedMap()) {
                setTouchAction(settings, id, function)
            }
            return
        }
        // A packed id (> 0xFF) is a physical button, `(side shl 8) or key`. The vendor writes
        // those with `setBtnClickFunction(side, key, fn)`, i.e. the three-byte ADV-info triple,
        // on every firmware generation — and the H3 reports its map back in exactly that
        // triple form on the status opcode, so both ends agree on this shape. The command-43
        // write below is a two-byte `[gesture][function]` pair and cannot carry the side:
        // using it for a packed id would silently remap key 1 of side 0 instead.
        if (newFirmware != true || gesture > 0xFF) {
            // Gesture ids 1..10 use the ear/gesture numbering the vendor's typed setters use.
            val mapping = oldJieLiGesture(gesture) ?: ((gesture shr 8) and 0xFF) to (gesture and 0xFF)
            val packet = RcspFrame.setAdvInfo(
                nextSequence(),
                JieLiAdvInfo.TYPE_TOUCH_SETTINGS,
                byteArrayOf(mapping.first.toByte(), mapping.second.toByte(), (if (action == 0) 127 else action).toByte()),
            )
            // H3 pushes answers asynchronously, so waiting for one on a write only stalls.
            if (newFirmware == true) send(packet) else request(packet)
            currentTouchSettings = settings
            return
        }
        send(
            RcspFrame.custom(
                nextSequence(),
                JieLiCommands.write(QcyCommandId.KEY_FUNCTION, byteArrayOf(gesture.toByte(), action.toByte())),
            ),
        )
        currentTouchSettings = settings
    }

    /** Must be called for every notification on [QcyUuids.JIELI_NOTIFY]. */
    fun onNotification(chunk: ByteArray) {
        if (chunk.isEmpty()) return
        val data = if (buffer.isEmpty()) chunk else buffer + chunk
        val result = RcspFrame.decode(data)
        buffer = if (result.consumed >= data.size) {
            ByteArray(0)
        } else {
            data.copyOfRange(result.consumed, data.size)
        }
        // Guard against a peer that never sends a frame terminator.
        if (buffer.size > MAX_BUFFER) buffer = ByteArray(0)

        for (packet in result.packets) {
            if (!packet.isCommand &&
                (packet.opCode == RcspFrame.OPCODE_GET_SYS_INFO ||
                    packet.opCode == RcspFrame.OPCODE_SET_SYS_INFO)
            ) {
                // The SDK graphic equaliser report: `FF 0C 04 <mode> <ten gains>`.
                // A write is acknowledged with the same attribute body on opcode 8.
                JieLiEq.parse(packet.payload)?.let { currentClassicEq = it }
            }
            if (!packet.isCommand && packet.opCode == RcspFrame.OPCODE_GET_ADV_INFO) {
                JieLiAdvInfo.parse(packet.payload).also { state ->
                    state.noise?.let { currentNoise = it }
                    state.touchSettings?.let { currentTouchSettings = it }
                }
            }
            if (!packet.isCommand && packet.opCode == RcspFrame.OPCODE_CUSTOM) {
                // A custom ANC answer marks the write path this device expects.
                if (JieLiCommands.parseResponse(packet.payload)?.command == QcyCommandId.ANC_SETTING) {
                    customAncReported = true
                }
            }
            awaiting.remove(packet.sequence)?.complete(packet)
            _packets.tryEmit(packet)
        }
    }

    /**
     * Older and newer JieLi firmware are indistinguishable in GATT. Try one custom command
     * with a short timeout: answering devices are new firmware, silent ones are old.
     */
    private suspend fun probeFirmware() {
        val response = request(
            RcspFrame.custom(nextSequence(), JieLiCommands.batteryRequest()),
            timeoutMs = PROBE_TIMEOUT_MS,
        )
        newFirmware = response != null && JieLiCommands.battery(response.payload) != null
    }

    private suspend fun requestNoiseMode(): AdvNoiseMode? {
        val response = request(
            RcspFrame.getAdvInfo(nextSequence(), JieLiAdvInfo.MASK_NOISE_MODE),
        ) ?: return null
        return JieLiAdvInfo.parse(response.payload).noise
    }

    private fun oldJieLiGesture(id: Int): Pair<Int, Int>? = when (id) {
        1 -> 1 to 1; 2 -> 2 to 1; 3 -> 1 to 2; 4 -> 2 to 2
        5 -> 1 to 3; 6 -> 2 to 3; 7 -> 1 to 4; 8 -> 2 to 4
        9 -> 1 to 5; 10 -> 2 to 5
        else -> null
    }

    private suspend fun send(packet: RcspPacket) {
        client.write(QcyUuids.JIELI_SERVICE, QcyUuids.JIELI_WRITE, RcspFrame.encode(packet))
    }

    /** Sends after the vendor app's 10 ms read spacing. */
    private suspend fun sendPaced(packet: RcspPacket) {
        delay(READ_GAP_MS)
        send(packet)
    }

    private suspend fun request(
        packet: RcspPacket,
        timeoutMs: Long = RESPONSE_TIMEOUT_MS,
    ): RcspPacket? {
        val deferred = CompletableDeferred<RcspPacket>()
        awaiting[packet.sequence] = deferred
        return try {
            client.write(QcyUuids.JIELI_SERVICE, QcyUuids.JIELI_WRITE, RcspFrame.encode(packet))
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            awaiting.remove(packet.sequence)
        }
    }

    /**
     * Synchronised because the periodic battery poll and a user action can ask at the same
     * time; a duplicate sequence number would make one answer complete the wrong request.
     */
    @Synchronized
    private fun nextSequence(): Int {
        sequence = (sequence + 1) and 0xFF
        return sequence
    }
}

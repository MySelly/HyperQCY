package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coverage for the two QCY 4.0.7 features that arrived as raw payloads first:
 * eartip-fit (cmd 17, `CompactnessDataBean`) and AI ANC (cmd 84, `AIANCSettingDataBean`).
 */
class CompactnessAiAncTest {

    // --- Compactness / eartip fit (cmd 17) ---

    @Test
    fun `compactness enable command writes three identical bytes`() {
        // setCompactnessEnable(mac, on) sends [on, on, on] — the only live writer in the APK.
        val on = Compactness.enableCommand(true)
        assertEquals(QcyCommandId.COMPACTNESS, on.id)
        assertArrayEquals(byteArrayOf(1, 1, 1), on.payload)

        val off = Compactness.enableCommand(false)
        assertEquals(QcyCommandId.COMPACTNESS, off.id)
        assertArrayEquals(byteArrayOf(0, 0, 0), off.payload)
    }

    @Test
    fun `compactness enable payload is three bytes and never the dead per ear shape`() {
        assertEquals(3, Compactness.enableCommand(true).payload.size)
        assertEquals(3, Compactness.enableCommand(false).payload.size)
        // getCompactnessCMD([left?1:2, right?1:2]) is never called in the APK; a 2-byte
        // ONE_TWO payload does not match the wire.
        assertTrue(Compactness.enableCommand(true).payload.all { it == 1.toByte() })
        assertTrue(Compactness.enableCommand(false).payload.all { it == 0.toByte() })
    }

    @Test
    fun `compactness decode reads status left and right results`() {
        val decoded = Compactness.decode(byteArrayOf(2, 3, 1))
        assertNotNull(decoded)
        val value = requireNotNull(decoded)
        assertEquals(Compactness.STATUS_RESULT, value.status)
        assertEquals(3, value.leftResult)
        assertEquals(1, value.rightResult)
    }

    @Test
    fun `compactness decode accepts the ready status`() {
        val decoded = requireNotNull(Compactness.decode(byteArrayOf(0, 0, 0)))
        assertEquals(Compactness.STATUS_READY, decoded.status)
    }

    @Test
    fun `compactness decode rejects short payloads`() {
        assertNull(Compactness.decode(byteArrayOf()))
        assertNull(Compactness.decode(byteArrayOf(2)))
        assertNull(Compactness.decode(byteArrayOf(2, 3)))
    }

    @Test
    fun `compactness decode masks high bits`() {
        val decoded = requireNotNull(Compactness.decode(byteArrayOf(0x82.toByte(), 0x03, 0xFF.toByte())))
        assertEquals(0x82, decoded.status)
        assertEquals(3, decoded.leftResult)
        assertEquals(0xFF, decoded.rightResult)
    }

    // --- AI ANC state (cmd 84) ---

    @Test
    fun `ai anc encode writes six bytes`() {
        val state = AiAncState(
            status = 2,
            noiseScene = 1,
            mode = 3,
            subScene = 4,
            noiseValue = 5,
            touchIndex = 1,
        )
        assertArrayEquals(byteArrayOf(2, 1, 3, 4, 5, 1), state.encode())
    }

    @Test
    fun `ai anc to command targets cmd 84`() {
        val command = AiAncState(0, 0, 0, 0, 0, touchIndex = 1).toCommand()
        assertEquals(QcyCommandId.AI_ANC, command.id)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0, 1), command.payload)
    }

    @Test
    fun `ai anc round-trips the six-byte form`() {
        val state = AiAncState(status = 1, noiseScene = 2, mode = 3, subScene = 4, noiseValue = 5, touchIndex = 1)
        assertEquals(state, AiAncState.decode(state.encode()))
    }

    @Test
    fun `ai anc decode defaults touch index for the five-byte form`() {
        val decoded = requireNotNull(AiAncState.decode(byteArrayOf(4, 0, 0, 0, 0)))
        assertEquals(4, decoded.status)
        assertEquals(0, decoded.touchIndex)
    }

    @Test
    fun `ai anc decode rejects short payloads`() {
        assertNull(AiAncState.decode(byteArrayOf()))
        assertNull(AiAncState.decode(byteArrayOf(0, 0, 0, 0)))
    }

    @Test
    fun `ai anc enabled encoding matches the apk enable blob`() {
        // setAIANCEnable(true) writes {0, 0, 0, 0, 0, 1}; disabled is {4, 0, 0, 0, 0, 1}.
        val on = AiAncState(status = 0, noiseScene = 0, mode = 0, subScene = 0, noiseValue = 0, touchIndex = 1)
        val off = on.copy(status = 4)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0, 1), on.encode())
        assertArrayEquals(byteArrayOf(4, 0, 0, 0, 0, 1), off.encode())
    }

    @Test
    fun `ai anc enable command is the fixed six byte blob`() {
        // setAIANCEnable never preserves mode / subScene / noiseValue across the toggle.
        val on = AiAncState.enableCommand(true)
        assertEquals(QcyCommandId.AI_ANC, on.id)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0, 1), on.payload)

        val off = AiAncState.enableCommand(false)
        assertEquals(QcyCommandId.AI_ANC, off.id)
        assertArrayEquals(byteArrayOf(4, 0, 0, 0, 0, 1), off.payload)
    }

    @Test
    fun `ai anc config command is five bytes on cmd 86`() {
        // setAIANCConfig writes [status, noiseScene, mode, subScene, noiseValue] — no touch index.
        val entry = AiAncState(status = 1, noiseScene = 2, mode = 3, subScene = 4, noiseValue = 5, touchIndex = 9)
        val command = entry.configCommand()
        assertEquals(QcyCommandId.AI_ANC_CFG2, command.id)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5), command.payload)
    }

    @Test
    fun `ai anc preview command is four bytes with apk opcodes`() {
        val enter = AiAncPreview.command(AiAncPreview.ENTER)
        assertEquals(QcyCommandId.AI_ANC_PREVIEW, enter.id)
        assertArrayEquals(byteArrayOf(1, 0, 0, 0), enter.payload)

        val apply = AiAncPreview.command(AiAncPreview.APPLY, mode = 3, subScene = 4, noiseValue = 5)
        assertArrayEquals(byteArrayOf(2, 3, 4, 5), apply.payload)

        val exit = AiAncPreview.command(AiAncPreview.EXIT)
        assertArrayEquals(byteArrayOf(3, 0, 0, 0), exit.payload)
    }

    @Test
    fun `ai anc decode config list rejects payloads under 45 bytes`() {
        assertNull(AiAncState.decodeConfigList(byteArrayOf()))
        assertNull(AiAncState.decodeConfigList(ByteArray(44)))
    }

    @Test
    fun `ai anc decode config list treats an all zero table as empty`() {
        // AIANCConfigDataBean leaves configList null when every byte is zero; the
        // APK scans the whole payload, so trailing zero padding still counts.
        assertEquals(emptyList<AiAncState>(), AiAncState.decodeConfigList(ByteArray(45)))
        assertEquals(emptyList<AiAncState>(), AiAncState.decodeConfigList(ByteArray(50)))
    }

    @Test
    fun `ai anc decode config list parses nine slots from the first 45 bytes`() {
        val payload = ByteArray(50) { 0 }
        for (i in 0 until 9) {
            payload[i * 5 + 0] = (i + 1).toByte()
            payload[i * 5 + 1] = (i + 10).toByte()
            payload[i * 5 + 2] = (i + 20).toByte()
            payload[i * 5 + 3] = (i + 30).toByte()
            payload[i * 5 + 4] = (i + 40).toByte()
        }
        payload[45] = 0x7F // trailing bytes past the 45-byte table are ignored

        val entries = requireNotNull(AiAncState.decodeConfigList(payload))
        assertEquals(9, entries.size)
        assertEquals(AiAncState(1, 10, 20, 30, 40), entries[0])
        assertEquals(AiAncState(9, 18, 28, 38, 48), entries[8])
        // Slots decode with touchIndex 0 — the 5-byte form has no touch byte.
        assertEquals(0, entries[0].touchIndex)
    }

    // --- AI ANC config lists (cmds 85 / 86) ---

    @Test
    fun `ai anc decode list parses packed five-byte entries`() {
        val payload = byteArrayOf(
            1, 2, 3, 4, 5,
            6, 7, 8, 9, 10,
        )
        val list = AiAncState.decodeList(payload)
        assertNotNull(list)
        val entries = requireNotNull(list)
        assertEquals(2, entries.size)
        assertEquals(AiAncState(1, 2, 3, 4, 5), entries[0])
        assertEquals(AiAncState(6, 7, 8, 9, 10), entries[1])
    }

    @Test
    fun `ai anc decode list rejects non multiples of five`() {
        assertNull(AiAncState.decodeList(byteArrayOf()))
        assertNull(AiAncState.decodeList(byteArrayOf(1, 2, 3, 4)))
        assertNull(AiAncState.decodeList(byteArrayOf(1, 2, 3, 4, 5, 6)))
    }

    @Test
    fun `ai anc command ids match the apk table`() {
        assertEquals(17, QcyCommandId.COMPACTNESS)
        assertEquals(84, QcyCommandId.AI_ANC)
        assertEquals(85, QcyCommandId.AI_ANC_CFG)
        assertEquals(86, QcyCommandId.AI_ANC_CFG2)
        assertEquals(90, QcyCommandId.AI_ANC_PREVIEW)
    }
}
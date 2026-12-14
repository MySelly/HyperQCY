package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coverage for the game-mode config blob (cmd 74, `GameModeConfigActivity`) and the
 * per-ear EQ curves (cmds 70 / 71, `CMDID_MULTIEQ_LEFT` / `CMDID_MULTIEQ_RIGHT`).
 */
class GameConfigEqPerEarTest {

    // --- GameConfig (cmd 74) ---

    @Test
    fun `game config encode writes two independent flags`() {
        assertArrayEquals(byteArrayOf(0, 0), GameConfig(enabled = false, tipEnabled = false).encode())
        assertArrayEquals(byteArrayOf(1, 0), GameConfig(enabled = true, tipEnabled = false).encode())
        assertArrayEquals(byteArrayOf(0, 1), GameConfig(enabled = false, tipEnabled = true).encode())
        assertArrayEquals(byteArrayOf(1, 1), GameConfig(enabled = true, tipEnabled = true).encode())
    }

    @Test
    fun `game config to command targets cmd 74`() {
        val command = GameConfig(enabled = true, tipEnabled = true).toCommand()
        assertEquals(QcyCommandId.GAME_CONFIG, command.id)
        assertArrayEquals(byteArrayOf(1, 1), command.payload)
    }

    @Test
    fun `game config decode reads both flags`() {
        val decoded = requireNotNull(GameConfig.decode(byteArrayOf(1, 1)))
        assertTrue(decoded.enabled)
        assertTrue(decoded.tipEnabled)

        val off = requireNotNull(GameConfig.decode(byteArrayOf(0, 0)))
        assertFalse(off.enabled)
        assertFalse(off.tipEnabled)

        // The APK writes both bytes in one shot; either can flip alone.
        val tipOnly = requireNotNull(GameConfig.decode(byteArrayOf(0, 1)))
        assertFalse(tipOnly.enabled)
        assertTrue(tipOnly.tipEnabled)
    }

    @Test
    fun `game config decode only treats byte one as on`() {
        val decoded = requireNotNull(GameConfig.decode(byteArrayOf(2, 3)))
        assertFalse(decoded.enabled)
        assertFalse(decoded.tipEnabled)
    }

    @Test
    fun `game config decode rejects short payloads`() {
        assertNull(GameConfig.decode(byteArrayOf()))
        assertNull(GameConfig.decode(byteArrayOf(1)))
    }

    @Test
    fun `game config round-trips`() {
        val state = GameConfig(enabled = true, tipEnabled = false)
        assertEquals(state, GameConfig.decode(state.encode()))
    }

    @Test
    fun `settings commands game config keeps the tip byte`() {
        val command = SettingsCommands.gameConfig(enabled = true, tipEnabled = true)
        assertArrayEquals(byteArrayOf(1, 1), command.payload)
        val tipOff = SettingsCommands.gameConfig(enabled = true)
        assertArrayEquals(byteArrayOf(1, 0), tipOff.payload)
    }

    // --- Per-ear EQ (cmds 70 / 71) ---

    @Test
    fun `eq settings decode accepts the per-ear v2 commands`() {
        // Header (index, masterGain i16 LE) + one v2 band: freq u16 LE, gain i16 LE, Q u16 LE, type u8.
        val curve = byteArrayOf(
            8,
            0x2C, 0x01, // masterGain = 300
            0xE8.toByte(), 0x03, // freq = 1000 Hz
            0xB0.toByte(), 0xFF.toByte(), // gain = -80
            0x64, 0x00, // Q = 100
            0x01, // type
        )
        for (command in intArrayOf(QcyCommandId.MULTIEQ_LEFT, QcyCommandId.MULTIEQ_RIGHT)) {
            val decoded = requireNotNull(EqSettings.decode(command, curve))
            assertEquals(command, decoded.command)
            assertEquals(8, decoded.index)
            assertEquals(300, decoded.masterGainCentiDb)
            assertEquals(1, decoded.bands.size)
            val band = decoded.bands[0]
            assertEquals(1000, band.frequencyHz)
            assertEquals(-80, band.gainCentiDb)
            assertEquals(100, band.qHundredths)
            assertEquals(1, band.type)
        }
    }

    @Test
    fun `eq settings per ear uses the v2 stride`() {
        val left = requireNotNull(
            EqSettings.decode(
                QcyCommandId.MULTIEQ_LEFT,
                byteArrayOf(0, 0, 0, 0xE8.toByte(), 0x03, 0, 0, 0, 0, 0x02),
            ),
        )
        assertTrue(left.usesTypeByte)
        // payload() must round-trip the command's own stride: 3 + 7 bytes.
        assertEquals(10, left.payload().size)
        assertEquals(0x02, left.bands[0].type)

        val shared = requireNotNull(
            EqSettings.decode(QcyCommandId.EQ, byteArrayOf(0, 0, 0, 0xE8.toByte(), 0x03, 0, 0, 0, 0)),
        )
        assertFalse(shared.usesTypeByte)
        assertEquals(9, shared.payload().size)
        assertEquals(0xFF, shared.bands[0].type)
    }

    @Test
    fun `eq settings per ear rejects the wrong stride`() {
        // v1 stride-6 body must not decode as a v2 per-ear curve.
        val v1Body = byteArrayOf(0, 0, 0, 0xE8.toByte(), 0x03, 0, 0, 0, 0)
        assertNull(EqSettings.decode(QcyCommandId.MULTIEQ_LEFT, v1Body))
        assertNull(EqSettings.decode(QcyCommandId.MULTIEQ_RIGHT, v1Body))

        // …and a v2 body must not decode as the v1 command.
        val v2Body = byteArrayOf(0, 0, 0, 0xE8.toByte(), 0x03, 0, 0, 0, 0, 0x02)
        assertNull(EqSettings.decode(QcyCommandId.EQ, v2Body))
    }

    @Test
    fun `eq settings per ear round-trips through payload`() {
        val original = requireNotNull(
            EqSettings.decode(
                QcyCommandId.MULTIEQ_RIGHT,
                byteArrayOf(
                    8,
                    0x2C, 0x01,
                    0xE8.toByte(), 0x03,
                    0xF0.toByte(), 0xFC.toByte(),
                    0x64, 0x00,
                    0x01,
                ),
            ),
        )
        val rewritten = requireNotNull(EqSettings.decode(original.command, original.payload()))
        assertEquals(original, rewritten)
    }

    @Test
    fun `eq settings supported commands include both ears`() {
        assertTrue(QcyCommandId.MULTIEQ_LEFT in EqSettings.SUPPORTED_COMMANDS)
        assertTrue(QcyCommandId.MULTIEQ_RIGHT in EqSettings.SUPPORTED_COMMANDS)
        assertEquals(70, QcyCommandId.MULTIEQ_LEFT)
        assertEquals(71, QcyCommandId.MULTIEQ_RIGHT)
        assertEquals(74, QcyCommandId.GAME_CONFIG)
    }

    @Test
    fun `eq settings decode still rejects unrelated commands`() {
        assertNull(EqSettings.decode(QcyCommandId.KEY_FUNCTION, byteArrayOf(0, 0, 0, 1, 2, 3, 4, 5, 6)))
        assertNotNull(EqSettings.decode(QcyCommandId.EQ_PARAMS, byteArrayOf(0, 0, 0, 1, 2, 3, 4, 5, 6, 7)))
    }
}
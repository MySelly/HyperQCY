package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Round-trip coverage for the feature models ported from QCY 4.0.7 / OpenQCY. */
class HeadsetSettingsTest {

    // --- Toggle command conventions ---

    @Test
    fun `toggle oneTwo encodes 1 for on and 2 for off`() {
        assertArrayEquals(byteArrayOf(1), ToggleCommand.oneTwo(9, true).payload)
        assertArrayEquals(byteArrayOf(2), ToggleCommand.oneTwo(9, false).payload)
        assertEquals(9, ToggleCommand.oneTwo(9, true).id)
    }

    @Test
    fun `toggle zeroOne encodes 1 for on and 0 for off`() {
        assertArrayEquals(byteArrayOf(1), ToggleCommand.zeroOne(53, true).payload)
        assertArrayEquals(byteArrayOf(0), ToggleCommand.zeroOne(53, false).payload)
    }

    @Test
    fun `toggle reports treat only byte 1 as on`() {
        assertEquals(true, ToggleCommand.isOn(byteArrayOf(1)))
        assertEquals(false, ToggleCommand.isOn(byteArrayOf(0)))
        assertEquals(false, ToggleCommand.isOn(byteArrayOf(2)))
        assertNull(ToggleCommand.isOn(byteArrayOf()))
    }

    // --- Wear detection (cmd 44) ---

    @Test
    fun `wear detection round-trips three bytes`() {
        val setting = WearDetection(enabled = true, musicAction = 3, ancAction = 1)
        assertArrayEquals(byteArrayOf(1, 3, 1), setting.encode())

        val decoded = WearDetection.decode(setting.encode())
        assertNotNull(decoded)
        assertEquals(setting, decoded)
    }

    @Test
    fun `wear detection round-trips the optional tone byte`() {
        val setting = WearDetection(enabled = false, musicAction = 0, ancAction = 2, toneEnable = true)
        assertArrayEquals(byteArrayOf(0, 0, 2, 1), setting.encode())

        val decoded = WearDetection.decode(setting.encode())
        assertNotNull(decoded)
        assertEquals(setting, decoded)
    }

    @Test
    fun `wear detection rejects wrong lengths`() {
        assertNull(WearDetection.decode(byteArrayOf(1, 2)))
        assertNull(WearDetection.decode(byteArrayOf(1, 2, 3, 4, 5)))
    }

    // --- Auto power-off (cmd 20) ---

    @Test
    fun `auto power-off writes minutes as little-endian u16`() {
        assertArrayEquals(byteArrayOf(15, 0, 0, 0), AutoPowerOff(15).encode())
        assertArrayEquals(byteArrayOf(-1, -1, 0, 0), AutoPowerOff(AutoPowerOff.NEVER).encode())
    }

    @Test
    fun `auto power-off decodes the four-byte report`() {
        val decoded = requireNotNull(AutoPowerOff.decode(byteArrayOf(30, 0, 10, 0)))
        assertEquals(30, decoded.minutes)
        assertEquals(10, decoded.currentMinutes)
        assertFalse(decoded.isNever)
    }

    @Test
    fun `auto power-off recognises never`() {
        val decoded = requireNotNull(AutoPowerOff.decode(byteArrayOf(-1, -1, 0, 0)))
        assertTrue(decoded.isNever)
    }

    // --- Prompt volume (cmd 29) ---

    @Test
    fun `prompt volume writes only the current value`() {
        val command = PromptVolume(current = 4, max = 15).toCommand()
        assertEquals(QcyCommandId.TONE_VOLUME, command.id)
        assertArrayEquals(byteArrayOf(4), command.payload)
    }

    @Test
    fun `prompt volume decodes current and max`() {
        // Hardware transcript FF 04 1D 02 04 0F -> current 4 / max 15.
        val decoded = requireNotNull(PromptVolume.decode(byteArrayOf(4, 15)))
        assertEquals(4, decoded.current)
        assertEquals(15, decoded.max)
    }

    // --- Balance (cmd 22) ---

    @Test
    fun `balance round-trips one byte`() {
        assertArrayEquals(byteArrayOf(42), Balance(42).encode())
        assertEquals(Balance(42), Balance.decode(byteArrayOf(42)))
    }

    /**
     * The vendor app keeps balance on a 0..100 percentage scale with 50 centred
     * (`EQInfoFragment` passes `progress * 100 / max`). A headset answering 50 is centred,
     * not a fifth of the way from the left.
     */
    @Test
    fun `balance centre is 50 percent`() {
        assertEquals(Balance.CENTRE, Balance.decode(byteArrayOf(50))?.value)
        assertEquals(0x32.toByte(), Balance(Balance.CENTRE).encode()[0])
    }

    @Test
    fun `out-of-range balance reports clamp to the centre scale`() {
        assertEquals(100, Balance.decode(byteArrayOf(0xFF.toByte()))?.value)
    }

    // --- Pair name (cmd 24) ---

    @Test
    fun `pair name round-trips utf-8`() {
        val name = PairName("QCY T13 ANC")
        assertEquals("QCY T13 ANC", PairName.decode(name.encode()).name)
    }

    @Test
    fun `pair name stops at the first NUL`() {
        assertEquals("H3", PairName.decode(byteArrayOf(72, 51, 0, 88)).name)
    }

    // --- Volume (cmd 8) ---

    @Test
    fun `volume encodes left right and max`() {
        assertArrayEquals(byteArrayOf(5, 7, 15), Volume(5, 7, 15).encode())
    }

    @Test
    fun `volume decodes three bytes`() {
        val decoded = Volume.decode(byteArrayOf(5, 7, 15))
        assertNotNull(decoded)
        assertEquals(Volume(5, 7, 15), decoded)
    }

    // --- LED effect (cmd 54) ---

    @Test
    fun `led effect round-trips speed brightness index and colours`() {
        val effect = LedEffect(
            speed = 2,
            brightness = 3,
            effectIndex = 1,
            colors = listOf(RgbColor(255, 0, 0), RgbColor(0, 255, 0)),
        )
        assertArrayEquals(
            byteArrayOf(2, 3, 1, -1, 0, 0, 0, -1, 0),
            effect.encode(),
        )
        assertEquals(effect, LedEffect.decode(effect.encode()))
    }

    @Test
    fun `led effect decodes without colours`() {
        val effect = LedEffect(speed = 0, brightness = 0, effectIndex = 5)
        assertArrayEquals(byteArrayOf(0, 0, 5), effect.encode())
        assertEquals(effect, LedEffect.decode(byteArrayOf(0, 0, 5)))
    }

    // --- Music state (cmd 58) ---

    @Test
    fun `music state round-trips id playing and play mode`() {
        val state = MusicState(musicId = 0x01020304L, isPlaying = true, playMode = 2)
        val decoded = MusicState.decode(state.encode())
        assertNotNull(decoded)
        assertEquals(state, decoded)
    }

    // --- Sync time (cmd 62) ---

    @Test
    fun `sync time encodes seven bytes`() {
        // The wire year is a 2000-based byte; the model holds a full year like 2024.
        val time = SyncTime(2024, 11, 5, 13, 45, 30, weekdayMask = 0b0100000)
        assertArrayEquals(
            byteArrayOf(24, 11, 5, 13, 45, 30, 0b0100000),
            time.encode(),
        )
        assertEquals(time, SyncTime.decode(time.encode()))
    }

    // --- Firmware version (cmd 48) ---

    @Test
    fun `firmware version decodes the six-byte form`() {
        val version = requireNotNull(FirmwareVersion.decode(byteArrayOf(3, 0, 13, 3, 0, 13)))
        assertEquals(Triple(3, 0, 13), version.left)
        assertEquals("3.0.13", version.leftString)
        assertNotNull(version.right)
        assertEquals("3.0.13", version.rightString)
    }

    @Test
    fun `firmware version accepts the three-byte form`() {
        val version = requireNotNull(FirmwareVersion.decode(byteArrayOf(1, 2, 3)))
        assertEquals("1.2.3", version.leftString)
        assertNull(version.right)
    }

    // --- ANC scenes ---

    @Test
    fun `anc scene presets match the vendor control panel`() {
        // Scene ids from the H3's own panel data: Noisy 0x0101xx, Commuting 0x0102xx,
        // Indoor 0x0103xx, Wind 0x0104xx, Adaptive 0x0105xx.
        val adaptive = NoiseCommands.forScene(AncScene.ADAPTIVE)
        assertArrayEquals(byteArrayOf(1, 5, 0), adaptive.toCommand().payload)

        val noisy = NoiseCommands.forScene(AncScene.NOISY)
        assertArrayEquals(byteArrayOf(1, 1, 2), noisy.toCommand().payload)

        val indoor = NoiseCommands.forScene(AncScene.INDOOR)
        assertArrayEquals(byteArrayOf(1, 3, 2), indoor.toCommand().payload)

        assertArrayEquals(byteArrayOf(3, 1, 4), NoiseCommands.transparencyPayload())
        assertArrayEquals(byteArrayOf(2, 0, 0), NoiseCommands.offPayload())
    }

    @Test
    fun `anc setting parse recognises scenes`() {
        val setting = requireNotNull(NoiseCommands.parseAncSetting(byteArrayOf(1, 2, 2)))
        assertEquals(NoiseMode.ANC, setting.mode)
        assertEquals(AncScene.COMMUTING, NoiseCommands.sceneOf(setting))
    }

    // --- Model-specific ANC scenes and presets (H3S panel, 2026-12-15) ---

    @Test
    fun `anc scenes follow the model panel`() {
        assertEquals(
            listOf(AncScene.ADAPTIVE, AncScene.NOISY, AncScene.COMMUTING, AncScene.INDOOR, AncScene.ANTI_WIND),
            AncScene.scenesFor("QCY H3"),
        )
        assertEquals(
            listOf(AncScene.ADAPTIVE, AncScene.OUTDOOR, AncScene.COMMUTING, AncScene.INDOOR, AncScene.ANTI_WIND),
            AncScene.scenesFor("QCY H3S"),
        )
        assertEquals(AncScene.INDOOR, AncScene.fromSubScene("QCY H3S", 1))
        assertEquals(AncScene.OUTDOOR, AncScene.fromSubScene("QCY H3S", 3))
        assertEquals(AncScene.NOISY, AncScene.fromSubScene("QCY H3", 1))
        assertEquals(AncScene.INDOOR, AncScene.fromSubScene("QCY H3", 3))
    }

    @Test
    fun `anc strength range follows the model panel`() {
        assertEquals(0, AncScene.maxLevelFor("QCY H3S", AncScene.ADAPTIVE))
        assertEquals(2, AncScene.maxLevelFor("QCY H3S", AncScene.OUTDOOR))
        assertEquals(100, AncScene.maxLevelFor("QCY H3", AncScene.INDOOR))
        assertEquals(100, AncScene.maxLevelFor(null, AncScene.INDOOR))
    }

    @Test
    fun `the H3S preset table starts at one and includes the extra presets`() {
        val presets = EqPreset.presetsFor("QCY H3S app")
        assertEquals(1, presets.first().index)
        assertEquals("Default", EqPreset.fromIndex("QCY H3S", 1).name)
        assertEquals("Spatial Sound", EqPreset.fromIndex("QCY H3S", 10).name)
        assertEquals("Soft Dive", EqPreset.fromIndex("QCY H3S", 15).name)
        assertEquals("Original Sound Enhancement", EqPreset.fromIndex("QCY H3S", 16).name)
        assertEquals("Pure Vocal", EqPreset.fromIndex("QCY H3S", 17).name)
        assertEquals("Custom", EqPreset.fromIndex("QCY H3S", EqPreset.CUSTOM_INDEX).name)
        // The H3 keeps its zero-based table.
        assertEquals(0, EqPreset.presetsFor("QCY H3").first().index)
    }

    // --- Disconnect power-off (cmd 31) ---

    @Test
    fun `disconnect power-off round-trips minutes`() {
        assertArrayEquals(byteArrayOf(5, 0), DisconnectPowerOff(5).encode())
        assertEquals(5, DisconnectPowerOff.decode(byteArrayOf(5, 0))?.minutes)
        assertEquals(60, DisconnectPowerOff.decode(byteArrayOf(60, 0))?.minutes)
        assertTrue(DisconnectPowerOff.decode(byteArrayOf(0xFF.toByte(), 0xFF.toByte()))!!.isOff)
    }

    // --- Touch actions follow FunCons for ids 10-13 ---

    @Test
    fun `touch actions match the FunCons table`() {
        assertEquals(TouchAction.MONITOR_TOGGLE, TouchAction.fromWire(10))
        assertEquals(TouchAction.ANC_MODE_CYCLE, TouchAction.fromWire(11))
        assertEquals(TouchAction.EQ_CYCLE, TouchAction.fromWire(12))
        assertEquals(TouchAction.EQ_TOGGLE, TouchAction.fromWire(13))
        assertEquals(TouchAction.GAME_MODE, TouchAction.fromWire(7))
    }

    @Test
    fun `touch settings keep unknown key ids`() {
        val settings = TouchSettings(mapOf(1 to 1, 42 to 3))
        val encoded = settings.encode()
        assertEquals(TouchSettings(mapOf(1 to 1, 42 to 3)), TouchSettings.decode(encoded))
    }

    /**
     * The vendor panels narrow the FunCons table: the H3's button page (`type` 14) lists
     * only cmds 0-7, and the T13 ANC's touch page (`type` 1) adds `0A` (ANC mode) but no
     * EQ-cycle ids. The picker should not offer writes the panel never showed.
     */
    @Test
    fun `touch picker follows the model panel`() {
        assertEquals((0..7).toSet(), TouchAction.panelActions("QCY H3").map { it.wireId }.toSet())
        assertEquals(
            (0..7).toSet() + 10,
            TouchAction.panelActions("QCY-T13 ANC2").map { it.wireId }.toSet(),
        )
        assertEquals(TouchAction.entries, TouchAction.panelActions("Some other headset"))
        assertEquals(TouchAction.entries, TouchAction.panelActions(null))
    }

    @Test
    fun `the T13 panel calls function 10 ANC mode`() {
        assertEquals("ANC mode", TouchAction.MONITOR_TOGGLE.pickerLabelFor("QCY-T13 ANC2"))
        assertEquals("Monitor toggle", TouchAction.MONITOR_TOGGLE.pickerLabelFor("QCY H3"))
    }

    // --- Command ids ---

    @Test
    fun `command ids match the QCY 407 table`() {
        assertEquals(1, QcyCommandId.RESET_DEFAULT)
        assertEquals(6, QcyCommandId.IN_EAR_DETECTION)
        assertEquals(9, QcyCommandId.GAME_MODE)
        assertEquals(9, QcyCommandId.JIELI_GAME_MODE)
        assertEquals(12, QcyCommandId.NOISE_MODE)
        assertEquals(20, QcyCommandId.AUTO_POWER_OFF)
        assertEquals(23, QcyCommandId.ANC_SETTING)
        assertEquals(29, QcyCommandId.TONE_VOLUME)
        assertEquals(34, QcyCommandId.EQ_PARAMS)
        assertEquals(43, QcyCommandId.KEY_FUNCTION)
        assertEquals(44, QcyCommandId.WEARING_DETECTION)
        assertEquals(47, QcyCommandId.BATTERY)
        assertEquals(48, QcyCommandId.VERSION)
        assertEquals(0xFE, QcyCommandId.REQUEST_DATA)
    }
}
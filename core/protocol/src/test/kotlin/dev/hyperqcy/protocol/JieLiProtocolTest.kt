package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JieLiProtocolTest {

    @Test
    fun `read request is FE 01 followed by the command id`() {
        assertArrayEquals(
            byteArrayOf(0xFE.toByte(), 0x01, 47),
            JieLiCommands.batteryRequest(),
        )
    }

    @Test
    fun `anc set request matches the official app bytes`() {
        val bytes = JieLiCommands.setAnc(AncSetting(NoiseMode.ANC, subScene = 1, level = 60))

        assertArrayEquals(byteArrayOf(23, 3, 1, 1, 60), bytes)
    }

    @Test
    fun `anc off uses the A001 mode number verified on the H3`() {
        val bytes = JieLiCommands.setAnc(AncSetting(NoiseMode.OFF, subScene = 0, level = 0))

        assertArrayEquals(byteArrayOf(23, 3, 2, 0, 0), bytes)
    }

    @Test
    fun `transparency uses the A001 mode number verified on the H3`() {
        val bytes = JieLiCommands.setAnc(AncSetting(NoiseMode.TRANSPARENCY, subScene = 1, level = 4))

        assertArrayEquals(byteArrayOf(23, 3, 3, 1, 4), bytes)
    }

    @Test
    fun `parses anc off custom response`() {
        val anc = JieLiCommands.ancSetting(byteArrayOf(23, 3, 2, 0, 0))!!

        assertEquals(NoiseMode.OFF, anc.mode)
    }

    @Test
    fun `parses battery custom response`() {
        val response = byteArrayOf(47, 3, 80, (0x80 or 40).toByte(), 90)

        val battery = JieLiCommands.battery(response)!!

        assertEquals(80, battery.leftPercent)
        assertEquals(40, battery.rightPercent)
        assertEquals(90, battery.casePercent)
        assertTrue(battery.rightCharging)
    }

    @Test
    fun `parses anc custom response`() {
        val response = byteArrayOf(23, 3, 3, 1, 55)

        val anc = JieLiCommands.ancSetting(response)!!

        assertEquals(NoiseMode.TRANSPARENCY, anc.mode)
        assertEquals(1, anc.subScene)
        assertEquals(55, anc.level)
    }

    @Test
    fun `ignores responses for other commands`() {
        assertNull(JieLiCommands.battery(byteArrayOf(48, 3, 0, 0, 0)))
        assertNull(JieLiCommands.battery(byteArrayOf(47, 9, 0)))
    }

    @Test
    fun `parses adv info battery and noise attributes`() {
        val payload =
            // Battery: len 4, type 0, left/right/case.
            byteArrayOf(4, 0, 80, 40, 90) +
                // Noise: len 8, type 11, mode 1, len 6, min 10, max 110, current 60.
                byteArrayOf(
                    9, 11, 1, 6,
                    0, 10,
                    0, 110,
                    0, 60,
                ) +
                // Unknown attribute is skipped.
                byteArrayOf(2, 99, 7)

        val state = JieLiAdvInfo.parse(payload)
        val battery = state.battery!!
        val noise = state.noise!!

        assertEquals(80, battery.leftPercent)
        assertEquals(90, battery.casePercent)
        assertEquals(NoiseMode.ANC, noise.noiseMode)
        assertEquals(50, noise.levelPercent)
    }

    @Test
    fun `T13 ADV noise modes use the panel ancindex numbering`() {
        val t13 = "QCY-T13 ANC"
        val off = AdvNoiseMode.decode(byteArrayOf(2, 0))
        val anc = AdvNoiseMode.decode(byteArrayOf(65, 0))
        val transparency = AdvNoiseMode.decode(byteArrayOf(3, 0))

        assertEquals(NoiseMode.OFF, off?.noiseModeFor(t13))
        assertEquals(NoiseMode.ANC, anc?.noiseModeFor(t13))
        assertEquals(NoiseMode.TRANSPARENCY, transparency?.noiseModeFor(t13))

        // Other models keep the generic 0/1/2 numbering.
        assertEquals(NoiseMode.TRANSPARENCY, off?.noiseModeFor("QCY H3S"))
        assertNull(anc?.noiseModeFor("QCY H3S"))

        assertEquals(65, NoiseMode.ANC.advValueFor(t13))
        assertEquals(3, NoiseMode.TRANSPARENCY.advValueFor(t13))
        assertEquals(2, NoiseMode.OFF.advValueFor(t13))
        assertEquals(1, NoiseMode.ANC.advValueFor("QCY H3S"))
        assertEquals(0, NoiseMode.OFF.advValueFor("QCY H3S"))
    }

    @Test
    fun `adv parse decodes the old firmware sleep attribute`() {
        // Old JieLi polarity: 2 = on, 1 = off (T13 probe reported 10=02).
        assertEquals(true, JieLiAdvInfo.parse(byteArrayOf(2, 10, 2)).sleepMode)
        assertEquals(false, JieLiAdvInfo.parse(byteArrayOf(2, 10, 1)).sleepMode)
        assertNull(JieLiAdvInfo.parse(byteArrayOf(2, 10, 9)).sleepMode)
    }

    @Test
    fun `prompt language command and decode use the panel ASCII codes`() {
        val command = PromptLanguage.CHINESE.toCommand()
        assertEquals(QcyCommandId.VOICE_NAME, command.id)
        assertArrayEquals(byteArrayOf(0x4A, 0x4C, 0x30, 0x31), command.payload)
        assertEquals(
            PromptLanguage.ENGLISH,
            PromptLanguage.decode(byteArrayOf(0x4A, 0x4C, 0x30, 0x30, 0)),
        )
        assertEquals(
            PromptLanguage.CHINESE,
            PromptLanguage.decode(byteArrayOf(0x4A, 0x4C, 0x30, 0x31)),
        )
        assertEquals(
            PromptLanguage.ENGLISH,
            PromptLanguage.decode("WQ00".toByteArray(Charsets.US_ASCII)),
        )
        assertNull(PromptLanguage.decode(byteArrayOf(1, 2)))
    }

    @Test
    fun `adv parse decodes the game mode attribute`() {
        // T13 ANC probe: len 2, type 5, value 0x02 = on; 0x01 is off.
        val on = JieLiAdvInfo.parse(byteArrayOf(2, 5, 2))
        val off = JieLiAdvInfo.parse(byteArrayOf(2, 5, 1))
        val unknown = JieLiAdvInfo.parse(byteArrayOf(2, 5, 3))

        assertEquals(true, on.gameMode)
        assertEquals(false, off.gameMode)
        assertNull(unknown.gameMode)
    }

    @Test
    fun `adv parse decodes the balance attribute`() {
        // H3S probe 2026-12-15: len 2, type 12, value 0x32 (50 = centre).
        val payload = byteArrayOf(2, 12, 50) + byteArrayOf(2, 99, 7)

        val state = JieLiAdvInfo.parse(payload)

        assertEquals(50, state.balance)
        assertEquals(setOf(12, 99), state.attributes.keys)
    }

    @Test
    fun `adv parse keeps every attribute including unknown types`() {
        val payload =
            byteArrayOf(4, 0, 80, 40, 90) +
                byteArrayOf(2, 99, 7) +
                byteArrayOf(2, 5, 2)

        val state = JieLiAdvInfo.parse(payload)

        assertEquals(setOf(0, 99, 5), state.attributes.keys)
        assertArrayEquals(byteArrayOf(7), state.attributes[99])
        assertArrayEquals(byteArrayOf(2), state.attributes[5])
    }

    @Test
    fun `adv noise value round trips`() {
        val original = AdvNoiseMode(mode = 1, minGain = 0, maxGain = 100, currentGain = 75)

        assertEquals(original, AdvNoiseMode.decode(original.encode()))
    }

    @Test
    fun `h3 status query matches the vendor bytes`() {
        assertArrayEquals(
            byteArrayOf(
                0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0xC0.toByte(),
                0xC1.toByte(), 0x00, 0x05, 5,
                0x00, 0x00, 0x0D, 0x21,
                0xEF.toByte(),
            ),
            RcspFrame.encode(H3Commands.statusQuery(5)),
        )
    }

    @Test
    fun `h3 noise query asks for the custom ANC command`() {
        assertArrayEquals(
            byteArrayOf(
                0xFE.toByte(), 0xDC.toByte(), 0xBA.toByte(), 0xC0.toByte(),
                0xFF.toByte(), 0x00, 0x04, 6,
                0xFE.toByte(), 0x01, 23,
                0xEF.toByte(),
            ),
            RcspFrame.encode(H3Commands.noiseQuery(6)),
        )
    }

    @Test
    fun `h3 status report yields an aggregate battery percent`() {
        assertEquals(80, H3Commands.batteryPercent(byteArrayOf(4, 0, 80, 0)))
        assertNull(H3Commands.batteryPercent(byteArrayOf(4, 0, 120, 0)))
        assertNull(H3Commands.batteryPercent(byteArrayOf(4)))
    }

    @Test
    fun `adv replies without the battery attribute are not battery readings`() {
        // `07 01 "QCY H3"`: a blind offset-2 read would say 81 %.
        val name = byteArrayOf(7, 1, 0x51, 0x43, 0x59, 0x20, 0x48, 0x33)
        assertNull(H3Commands.batteryPercent(name))
        // `79 02 …` button map: offset 2 is 7.
        val buttonMap = byteArrayOf(0x79, 2, 7, 1, 1)
        assertNull(H3Commands.batteryPercent(buttonMap))
    }
}

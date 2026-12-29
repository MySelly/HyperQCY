package dev.hyperqcy.apps

import dev.hyperqcy.protocol.NoiseMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppProfileCodecTest {
    private val profiles = listOf(
        AppProfile("com.game", "Oyun Dünyası", NoiseMode.ANC, true, "Bass - 1", restore = false),
        AppProfile("com.phone", "Phone"),
    )

    @Test
    fun `profiles come back as they were`() {
        assertEquals(profiles, AppProfileCodec.decode(AppProfileCodec.encode(profiles)))
    }

    @Test
    fun `nothing stored is no profiles`() {
        assertTrue(AppProfileCodec.decode("").isEmpty())
    }

    @Test
    fun `bad lines and second entries for an app are left out`() {
        val text = AppProfileCodec.encode(profiles)
        assertEquals(profiles, AppProfileCodec.decode("x y\n$text\n$text\n"))
    }

    @Test
    fun `an unknown noise mode is left alone rather than guessed`() {
        val line = AppProfileCodec.encode(profiles.take(1)).replace("ANC", "FUTURE")
        assertEquals(null, AppProfileCodec.decode(line).single().noiseMode)
    }
}

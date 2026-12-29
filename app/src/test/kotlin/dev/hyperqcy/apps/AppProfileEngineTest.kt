package dev.hyperqcy.apps

import dev.hyperqcy.FakePreferencesContext
import dev.hyperqcy.protocol.NoiseMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppProfileEngineTest {
    private class FakeHeadset : AppProfileHeadset {
        var noise: NoiseMode? = NoiseMode.OFF
        var game: Boolean? = false
        var eq: Any? = "original"
        var refuseNoise = false
        val curves = setOf("Bass", "Voice")
        val writes = mutableListOf<String>()

        override fun noiseMode() = noise
        override fun gameMode() = game
        override fun equalizer() = eq
        override suspend fun setNoiseMode(mode: NoiseMode) {
            if (refuseNoise) error("refused")
            writes += "noise $mode"
            noise = mode
        }

        override suspend fun setGameMode(enabled: Boolean) {
            writes += "game $enabled"
            game = enabled
        }

        override suspend fun setCurve(name: String): Boolean {
            if (name !in curves) return false
            writes += "curve $name"
            eq = name
            return true
        }

        override suspend fun restoreEqualizer(saved: Any) {
            writes += "restore $saved"
            eq = saved
        }

        override suspend fun keepCurve() {
            writes += "keep $eq"
        }
    }

    private val headset = FakeHeadset()
    private var app: String? = HOME
    private var asked = 0
    private val foreground = object : ForegroundApp {
        override fun current(): String? = app.also { asked++ }
    }

    private fun TestScope.engine(vararg profiles: AppProfile) =
        AppProfileEngine(AppProfileStore(FakePreferencesContext().context), foreground, headset, backgroundScope)
            .also { engine -> profiles.forEach(engine::save) }

    private suspend fun AppProfileEngine.open(packageName: String?) {
        app = packageName
        tick()
    }

    private val game = AppProfile("game", "Game", NoiseMode.ANC, gameMode = true, curve = "Bass")

    @Test
    fun `a profile applies once and is taken back when the app is left`() = runTest {
        val engine = engine(game)
        engine.open("game")
        engine.tick()
        assertEquals(listOf("noise ANC", "game true", "curve Bass"), headset.writes)
        assertEquals(game, engine.active.value)
        headset.writes.clear()

        engine.open(HOME)
        engine.tick()
        assertEquals(listOf("noise OFF", "game false", "restore original"), headset.writes)
        assertNull(engine.active.value)
    }

    @Test
    fun `an unknown app or a dark screen changes nothing`() = runTest {
        val engine = engine(game)
        engine.open("game")
        headset.writes.clear()
        engine.open(null)
        assertEquals(emptyList<String>(), headset.writes)
        assertEquals(game, engine.active.value)
    }

    @Test
    fun `what the user changed in the meantime stays`() = runTest {
        val engine = engine(game)
        engine.open("game")
        headset.noise = NoiseMode.TRANSPARENCY
        engine.onEqualizerChangedByUser()
        headset.writes.clear()
        engine.open(HOME)
        assertEquals(listOf("game false"), headset.writes)
        assertEquals(NoiseMode.TRANSPARENCY, headset.noise)
    }

    @Test
    fun `from one profile to the next the first settings are remembered`() = runTest {
        val call = AppProfile("call", "Call", NoiseMode.TRANSPARENCY)
        val engine = engine(game, call)
        engine.open("game")
        headset.writes.clear()
        engine.open("call")
        assertEquals(listOf("game false", "restore original", "noise TRANSPARENCY"), headset.writes)
        engine.open(HOME)
        assertEquals(NoiseMode.OFF, headset.noise)
    }

    @Test
    fun `a profile that stays makes its settings the normal ones`() = runTest {
        val engine = engine(game.copy(restore = false), AppProfile("call", "Call", NoiseMode.OFF))
        engine.open("game")
        headset.writes.clear()
        engine.open(HOME)
        // Nothing is sent; the curve only becomes the user's own.
        assertEquals(listOf("keep Bass"), headset.writes)
        engine.open("call")
        engine.open(HOME)
        assertEquals(NoiseMode.ANC, headset.noise)
    }

    @Test
    fun `a refused write does not stop the others and is not taken back`() = runTest {
        val engine = engine(game)
        headset.refuseNoise = true
        engine.open("game")
        assertEquals(listOf("game true", "curve Bass"), headset.writes)
        headset.refuseNoise = false
        headset.writes.clear()
        engine.open(HOME)
        assertEquals(listOf("game false", "restore original"), headset.writes)
    }

    @Test
    fun `a deleted curve is skipped`() = runTest {
        val engine = engine(AppProfile("game", "Game", curve = "Gone"))
        engine.open("game")
        engine.open(HOME)
        assertEquals(emptyList<String>(), headset.writes)
    }

    @Test
    fun `an edited profile applies while its app is open and keeps the first settings`() = runTest {
        val engine = engine(game)
        engine.open("game")
        engine.save(game.copy(noiseMode = NoiseMode.TRANSPARENCY, curve = "Voice"))
        engine.tick()
        assertEquals(NoiseMode.TRANSPARENCY, headset.noise)
        assertEquals("Voice", headset.eq)
        engine.open(HOME)
        assertEquals(NoiseMode.OFF, headset.noise)
        assertEquals("original", headset.eq)
    }

    @Test
    fun `a deleted profile is taken back`() = runTest {
        val engine = engine(game)
        engine.open("game")
        engine.delete("game")
        engine.tick()
        assertEquals(NoiseMode.OFF, headset.noise)
        assertEquals(false, headset.game)
    }

    @Test
    fun `a drop in the middle of an app is taken back after the reconnect`() = runTest {
        val engine = engine(game)
        val ready = MutableStateFlow(true)
        app = "game"
        engine.start(ready)
        runCurrent()
        engine.stop()
        app = HOME
        engine.start(ready)
        runCurrent()
        assertEquals(NoiseMode.OFF, headset.noise)
        assertEquals(false, headset.game)
        assertEquals("original", headset.eq)
    }

    @Test
    fun `it waits for the automation and does not poll without profiles`() = runTest {
        val engine = engine()
        val ready = MutableStateFlow(false)
        app = "game"
        engine.start(ready)
        ready.value = true
        advanceTimeBy(60_000)
        assertEquals(0, asked)
        engine.save(game)
        runCurrent()
        assertEquals(NoiseMode.ANC, headset.noise)
    }

    private companion object {
        const val HOME = "launcher"
    }
}

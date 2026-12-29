package dev.hyperqcy.scenes

import dev.hyperqcy.FakePreferences
import dev.hyperqcy.protocol.AncScene
import dev.hyperqcy.protocol.NoiseMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneStoreTest {
    private val prefs = FakePreferences()
    private val store = SceneStore(prefs) { it }
    private fun again() = SceneStore(prefs) { it }.scenes.value
    private fun names() = store.scenes.value.map { it.name }

    @Test
    fun `examples are there until the user deletes them, and then stay away`() {
        assertEquals(SceneStore.examples(), store.scenes.value)
        names().forEach(store::delete)
        assertTrue(again().isEmpty())
    }

    @Test
    fun `every field survives a restart`() {
        val full = Scene("Akşam 1", NoiseMode.ANC, AncScene.COMMUTING, "Bas · güçlü", gameMode = false, touchControls = true)
        store.save(full)
        store.save(Scene("Boş"))
        assertEquals(listOf(full, Scene("Boş")), again().takeLast(2))
    }

    @Test
    fun `renaming keeps the place, and a taken name is replaced`() {
        store.save(Scene("Nap", noiseMode = NoiseMode.OFF), replacing = "Sleep")
        assertEquals(listOf("Nap", "Commute", "Gaming", "Meeting"), names())
        store.save(Scene("GAMING", gameMode = true), replacing = "Nap")
        assertEquals(listOf("GAMING", "Commute", "Meeting"), names())
    }

    @Test
    fun `there is a limit, and no scene without a name`() {
        repeat(20) { store.save(Scene("Scene $it")) }
        store.save(Scene("   "))
        assertEquals(SceneStore.MAX_SCENES, names().size)
        assertFalse("" in names())
    }

    @Test
    fun `a damaged line does not lose the others`() {
        store.save(Scene("Last", gameMode = true))
        prefs.values[SceneStore.KEY_SCENES] = "nonsense\n%% - - - - -\n" + prefs.values[SceneStore.KEY_SCENES]
        store.reload()
        assertEquals("Last", names().last())
        assertEquals(5, names().size)
    }

    @Test
    fun `a scene is on when everything it sets is so`() {
        val scene = Scene("a", noiseMode = NoiseMode.OFF, gameMode = false)
        assertTrue(scene.matches(NoiseMode.OFF, game = false, touch = true))
        assertFalse(scene.matches(NoiseMode.OFF, game = null, touch = true))
        assertFalse(scene.matches(NoiseMode.ANC, game = false, touch = true))
        assertFalse(Scene("curve only", curve = "x").matches(NoiseMode.OFF, false, true))
    }
}

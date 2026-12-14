package dev.hyperqcy.protocol

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Head-gesture action config (cmds 80/81, APK panel type 114 `HeadActionConfigActivity`).
 *
 * The two commands are different shapes and this suite is what keeps that straight:
 * cmd 80 is a one-byte master enable (`setSingleValue` / `SingleDataBean`), cmd 81 is a
 * `[eventID][funCmd]` pair map written one pair at a time (`setHeadAction` /
 * `SensorFuncDataBean`).
 */
class HeadActionTest {

    // --- cmd 80: master enable ---

    @Test
    fun `headActionEnable true writes a single one on command eighty`() {
        val command = SettingsCommands.headActionEnable(true)
        assertEquals(QcyCommandId.HEAD_ACTION, command.id)
        assertArrayEquals(byteArrayOf(1), command.payload)
    }

    @Test
    fun `headActionEnable false writes a single zero on command eighty`() {
        val command = SettingsCommands.headActionEnable(false)
        assertEquals(QcyCommandId.HEAD_ACTION, command.id)
        assertArrayEquals(byteArrayOf(0), command.payload)
    }

    @Test
    fun `cmd eighty report is a single value not a pair map`() {
        assertEquals(1, SettingsCommands.decodeSingleValue(byteArrayOf(1)))
        assertEquals(0, SettingsCommands.decodeSingleValue(byteArrayOf(0)))
        assertNull(SettingsCommands.decodeSingleValue(ByteArray(0)))
        // A multi-byte body is still just the first byte for SingleDataBean length == 1.
        assertEquals(1, SettingsCommands.decodeSingleValue(byteArrayOf(1, 0)))
    }

    @Test
    fun `cmd eighty enable is true only for value one`() {
        assertTrue((SettingsCommands.decodeSingleValue(byteArrayOf(1)) ?: -1) == 1)
        assertTrue((SettingsCommands.decodeSingleValue(byteArrayOf(0)) ?: -1) != 1)
        assertTrue((SettingsCommands.decodeSingleValue(byteArrayOf(2)) ?: -1) != 1)
    }

    // --- cmd 81: one pair per write ---

    @Test
    fun `headAction writes exactly one event and function pair`() {
        val command = SettingsCommands.headAction(eventId = 3, funCmd = 1)
        assertEquals(QcyCommandId.SENSOR_CONFIG, command.id)
        assertArrayEquals(byteArrayOf(3, 1), command.payload)
    }

    @Test
    fun `headAction pair is two bytes and never the whole map`() {
        assertEquals(2, SettingsCommands.headAction(0, 0).payload.size)
        assertEquals(2, SettingsCommands.headAction(255, 13).payload.size)
    }

    @Test
    fun `headAction rejects out of range ids`() {
        assertFails { SettingsCommands.headAction(-1, 0) }
        assertFails { SettingsCommands.headAction(256, 0) }
        assertFails { SettingsCommands.headAction(0, -1) }
        assertFails { SettingsCommands.headAction(0, 256) }
    }

    @Test
    fun `cmd eighty one pair covers the full unsigned byte range`() {
        val edge = SettingsCommands.headAction(255, 13)
        assertArrayEquals(byteArrayOf(-1, 13), edge.payload)
    }

    // --- cmd 81 report: stride-2 pair map ---

    @Test
    fun `cmd eighty one report decodes stride two pairs`() {
        val decoded = requireNotNull(TouchSettings.decode(byteArrayOf(1, 5, 2, 0, 3, 11)))
        assertEquals(mapOf(1 to 5, 2 to 0, 3 to 11), decoded.actions)
    }

    @Test
    fun `cmd eighty one report rejects empty and odd bodies`() {
        assertNull(TouchSettings.decode(ByteArray(0)))
        assertNull(TouchSettings.decode(byteArrayOf(1)))
        assertNull(TouchSettings.decode(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `cmd eighty one report keeps the later pair on a duplicate key`() {
        val decoded = requireNotNull(TouchSettings.decode(byteArrayOf(1, 5, 1, 6)))
        assertEquals(mapOf(1 to 6), decoded.actions)
    }

    // --- event catalog model ---

    @Test
    fun `fallback name is an honest gesture label`() {
        assertEquals("Gesture 0", HeadActionEvent.fallbackName(0))
        assertEquals("Gesture 7", HeadActionEvent.fallbackName(7))
    }

    @Test
    fun `fromReportedId builds a named event with the default function list`() {
        val event = HeadActionEvent.fromReportedId(4)
        assertEquals(4, event.eventId)
        assertEquals("Gesture 4", event.title)
        assertEquals(DEFAULT_FUNCTION_LIST, event.functions)
    }

    @Test
    fun `title prefers showTitle then name then the fallback`() {
        assertEquals(
            "Nod to answer",
            HeadActionEvent(eventId = 1, name = "Nod", showTitle = "Nod to answer").title,
        )
        assertEquals(
            "Nod",
            HeadActionEvent(eventId = 1, name = "Nod").title,
        )
        assertEquals(
            "Gesture 1",
            HeadActionEvent(eventId = 1).title,
        )
    }

    @Test
    fun `functions fall back to the default list when the panel list is empty`() {
        val event = HeadActionEvent(eventId = 1, list = emptyList())
        assertEquals(DEFAULT_FUNCTION_LIST, event.functions)

        val narrowed = listOf(HeadActionFun(name = "Play", cmd = 1))
        val custom = HeadActionEvent(eventId = 1, list = narrowed)
        assertEquals(narrowed, custom.functions)
    }

    @Test
    fun `resolvedFun prefers the reported map then the default then none`() {
        val event = HeadActionEvent(eventId = 2, defaultFun = 5)
        assertEquals(11, event.resolvedFun(mapOf(2 to 11)))
        assertEquals(5, event.resolvedFun(emptyMap()))

        val bare = HeadActionEvent(eventId = 2)
        assertEquals(TouchAction.NONE.wireId, bare.resolvedFun(emptyMap()))
    }

    // --- catalog helpers ---

    @Test
    fun `catalog lookup helpers fall back honestly for unknown ids`() {
        val catalog = HeadActionCatalog(
            groups = listOf(
                HeadActionGroup(
                    keyId = 1,
                    keyName = "Nod",
                    events = listOf(HeadActionEvent(eventId = 3, name = "Nod", list = listOf(HeadActionFun("Play", 1)))),
                ),
            ),
        )
        assertEquals("Nod", catalog.titleFor(3))
        assertEquals("Gesture 9", catalog.titleFor(9))
        assertEquals(listOf(HeadActionFun("Play", 1)), catalog.functionsFor(3))
        assertEquals(DEFAULT_FUNCTION_LIST, catalog.functionsFor(9))
        assertEquals(1, catalog.resolvedFun(3, mapOf(3 to 1)))
        assertEquals(2, catalog.resolvedFun(9, mapOf(9 to 2)))
        assertEquals(TouchAction.NONE.wireId, catalog.resolvedFun(9, emptyMap()))
    }

    @Test
    fun `covering merges known catalog entries with honest fallbacks`() {
        val known = HeadActionEvent(eventId = 1, name = "Nod", showTitle = "Nod to answer")
        val catalog = HeadActionCatalog(groups = listOf(HeadActionGroup(events = listOf(known))))

        val covered = catalog.covering(listOf(1, 2, 0))
        val ids = covered.events.map { it.eventId }
        assertEquals(listOf(0, 1, 2), ids)
        assertEquals("Nod to answer", covered.events.first { it.eventId == 1 }.title)
        assertEquals("Gesture 0", covered.events.first { it.eventId == 0 }.title)
        assertEquals("Gesture 2", covered.events.first { it.eventId == 2 }.title)
    }

    @Test
    fun `covering an empty report keeps the catalog itself`() {
        val catalog = HeadActionCatalog(
            groups = listOf(HeadActionGroup(events = listOf(HeadActionEvent(eventId = 1)))),
        )
        assertEquals(catalog, catalog.covering(emptyList()))
    }

    @Test
    fun `empty catalog covering a report synthesises fallback events`() {
        val covered = HeadActionCatalog.EMPTY.covering(listOf(5, 1))
        assertEquals(listOf(1, 5), covered.events.map { it.eventId })
        assertEquals("Gesture 5", covered.events.first { it.eventId == 5 }.title)
    }

    // --- FunCons function list ---

    @Test
    fun `default function list is exactly the official FunCons ids`() {
        val expected = listOf(0, 1, 2, 3, 4, 5, 6, 7, 10, 11, 12, 13)
        assertEquals(expected, DEFAULT_FUNCTION_LIST.map { it.cmd })
        assertTrue(DEFAULT_FUNCTION_LIST.all { it.touchAction?.official == true })
    }

    @Test
    fun `default function list never ships the unofficial extensions`() {
        val cmds = DEFAULT_FUNCTION_LIST.map { it.cmd }.toSet()
        assertTrue(8 !in cmds)
        assertTrue(9 !in cmds)
        assertTrue(14 !in cmds)
        assertTrue(15 !in cmds)
        assertEquals(TouchAction.OFFICIAL_WIRE_IDS, cmds)
    }

    @Test
    fun `head action fun maps to the shared touch action`() {
        assertEquals(TouchAction.ANC_MODE_CYCLE, HeadActionFun("Cycle", 11).touchAction)
        assertNull(HeadActionFun("Mystery", 200).touchAction)
    }

    @Test
    fun `head action fun accepts the full unsigned byte range`() {
        assertEquals(-1, HeadActionFun().cmd)
        assertEquals(0, HeadActionFun(cmd = 0).cmd)
        assertEquals(255, HeadActionFun(cmd = 255).cmd)
        assertFails { HeadActionFun(cmd = -2) }
        assertFails { HeadActionFun(cmd = 256) }
    }

    @Test
    fun `event ids accept the full unsigned byte range`() {
        assertEquals(-1, HeadActionEvent().eventId)
        assertEquals(255, HeadActionEvent(eventId = 255).eventId)
        assertFails { HeadActionEvent(eventId = 256) }
        assertFails { HeadActionEvent(defaultFun = 256) }
    }

    // --- request framing ---

    @Test
    fun `request frames both head gesture commands through request data`() {
        val forEnable = SettingsCommands.request(QcyCommandId.HEAD_ACTION)
        assertEquals(QcyCommandId.REQUEST_DATA, forEnable.id)
        assertArrayEquals(byteArrayOf(80), forEnable.payload)

        val forMap = SettingsCommands.request(QcyCommandId.SENSOR_CONFIG)
        assertEquals(QcyCommandId.REQUEST_DATA, forMap.id)
        assertArrayEquals(byteArrayOf(81), forMap.payload)
    }

    private inline fun assertFails(block: () -> Unit) {
        try {
            block()
            throw AssertionError("expected the block to fail")
        } catch (e: AssertionError) {
            throw e
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }
}
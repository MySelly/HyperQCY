package dev.hyperqcy.battery

import dev.hyperqcy.protocol.BatteryStatus
import java.io.File
import java.time.YearMonth
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class BatteryHistoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun sample(
        minute: Long,
        left: Int,
        right: Int = left,
        charging: Boolean = false,
        connected: Boolean = true,
    ) = BatterySample(minute, left, right, 0, charging, charging, connected)

    /** [minutes] of listening from [start], losing one percent every [perPercent] minutes. */
    private fun listening(start: Long, minutes: Int, from: Int, perPercent: Int) =
        (0..minutes step 10).map { sample(start + it, from - it / perPercent) }

    private fun insight(samples: List<BatterySample>) = batteryInsight(samples, ZoneOffset.UTC)

    @Test
    fun `a steady drain gives the time left`() {
        // 100 % in 500 minutes, 76 % left after two hours.
        val result = insight(listening(0, 120, from = 100, perPercent = 5))
        assertEquals(500, result.fullChargeMinutes)
        assertEquals(380, result.remainingMinutes)
    }

    @Test
    fun `too little listening is no estimate`() {
        assertNull(insight(emptyList()).remainingMinutes)
        assertNull(insight(listening(0, 20, from = 100, perPercent = 2)).fullChargeMinutes)
        assertNull(insight(listening(0, 60, from = 100, perPercent = 30)).fullChargeMinutes)
    }

    @Test
    fun `time away and time in the case do not count`() {
        val before = listening(0, 60, from = 100, perPercent = 5)
        val gone = sample(65, 87, connected = false)
        val charging = listOf(sample(70, 90, charging = true), sample(80, 95, charging = true))
        val after = listening(600, 60, from = 95, perPercent = 5)
        assertEquals(500, insight(before + gone + charging + after).fullChargeMinutes)
    }

    @Test
    fun `the drain of both earbuds is not added up`() {
        val samples = (0..120 step 10).map { sample(it.toLong(), 100 - it / 5, right = 90 - it / 10) }
        assertEquals(500, insight(samples).fullChargeMinutes)
    }

    @Test
    fun `nothing is left to tell once disconnected`() {
        val samples = listening(0, 120, from = 100, perPercent = 5) + sample(125, 75, connected = false)
        assertNull(insight(samples).remainingMinutes)
        assertEquals(500, insight(samples).fullChargeMinutes)
    }

    @Test
    fun `months are compared with the first one`() {
        val march = 31L * 24 * 60 + 28L * 24 * 60
        val samples = listening(0, 200, from = 100, perPercent = 5) +
            listening(march, 200, from = 100, perPercent = 4)
        val result = insight(samples)
        assertEquals(
            listOf(MonthlyRuntime(YearMonth.of(1970, 1), 500), MonthlyRuntime(YearMonth.of(1970, 3), 400)),
            result.months,
        )
        assertEquals(-20, result.changePercent)
        assertNull(insight(samples.take(21)).changePercent)
    }

    @Test
    fun `the chart leaves gaps open`() {
        val samples = listOf(
            sample(0, 99), sample(100, 90), sample(110, 89), sample(200, 80),
            sample(205, 80, connected = false), sample(210, 79), sample(215, 79, charging = true), sample(220, 85),
        )
        assertEquals(
            listOf(listOf(90, 89), listOf(80, 80), listOf(79), listOf(85)),
            levelLines(samples, since = 50).map { line -> line.map { it.level } },
        )
    }

    @Test
    fun `the store reads back what it wrote and skips damaged lines`() {
        val store = BatteryHistoryStore(folder.root)
        val first = sample(1, 80, right = 75, charging = true)
        val second = sample(2, 79, connected = false)
        store.append("aa:bb", store.append("aa:bb", emptyList(), first), second)
        File(folder.root, "AABB.csv").appendText("1,2,x\n")
        assertEquals(listOf(first, second), store.load("AA:BB"))
        assertTrue(store.load("CC:DD").isEmpty())
        store.clear("AA:BB")
        assertTrue(store.load("AA:BB").isEmpty())
    }

    @Test
    fun `a full store drops its oldest samples`() {
        val store = BatteryHistoryStore(folder.root)
        val history = List(8_000) { sample(it.toLong(), 50) }
        val kept = store.append("A", history, sample(8_000, 49))
        assertEquals(7_000, kept.size)
        assertEquals(kept, store.load("A"))
        assertEquals(49, kept.last().left)
    }

    private fun levels(left: Int) = BatteryStatus(left, left, 0, false, false, false)

    private fun TestScope.recorder() = BatteryRecorder(
        BatteryHistoryStore(folder.root), backgroundScope, StandardTestDispatcher(testScheduler),
    ) { testScheduler.currentTime / 60_000 }

    @Test
    fun `the recorder writes changes and a heartbeat`() = runTest {
        val recorder = recorder()
        recorder.onBattery("AA", levels(80))
        recorder.onBattery("AA", levels(80))
        runCurrent()
        assertEquals(1, recorder.samples.value.size)
        advanceTimeBy(15 * 60_000 + 1)
        assertEquals(listOf(0L, 15L), recorder.samples.value.map { it.minute })
        recorder.onBattery("AA", levels(79))
        recorder.onDisconnected()
        runCurrent()
        assertEquals(listOf(true, true, true, false), recorder.samples.value.map { it.connected })
        advanceTimeBy(60 * 60_000)
        assertEquals(4, recorder.samples.value.size)
        assertEquals(recorder.samples.value, BatteryHistoryStore(folder.root).load("AA"))
    }

    @Test
    fun `each headset has a history of its own`() = runTest {
        val recorder = recorder()
        recorder.onBattery("AA", levels(80))
        runCurrent()
        recorder.onDisconnected()
        runCurrent()
        recorder.onBattery("BB", levels(40))
        runCurrent()
        assertEquals(listOf(40), recorder.samples.value.map { it.left })
        recorder.clear()
        runCurrent()
        assertTrue(recorder.samples.value.isEmpty())
        assertEquals(2, BatteryHistoryStore(folder.root).load("AA").size)
    }
}

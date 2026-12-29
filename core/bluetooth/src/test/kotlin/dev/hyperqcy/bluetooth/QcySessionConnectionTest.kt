package dev.hyperqcy.bluetooth

import dev.hyperqcy.protocol.AncSetting
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.QcyCommandId
import dev.hyperqcy.protocol.QcyUuids
import dev.hyperqcy.protocol.RcspFrame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/** The connect, companion, reconnect and disconnect flow, against a scripted link. */
@OptIn(ExperimentalCoroutinesApi::class)
class QcySessionConnectionTest {

    private class FakeLink : GattLink {
        override val state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
        override val notifications = MutableSharedFlow<GattNotification>(extraBufferCapacity = 16)

        val opened = mutableListOf<String>()
        val written = mutableListOf<ByteArray>()

        /** Decides what each connect does; throwing means that the attempt failed. */
        var onConnect: suspend (String) -> Unit = {}
        var onSetup: () -> Unit = {}
        var service: UUID = QcyUuids.SERVICE

        override suspend fun connect(address: String) {
            opened += address
            state.value = ConnectionState.Connecting
            try {
                onConnect(address)
            } catch (e: CancellationException) {
                state.value = ConnectionState.Disconnected
                throw e
            } catch (e: Exception) {
                state.value = ConnectionState.Failed(address, e.message.orEmpty())
                throw e
            }
            state.value = ConnectionState.Connected(address)
        }

        override fun close() {
            if (state.value !is ConnectionState.Failed) state.value = ConnectionState.Disconnected
        }

        /** The headset ends the link by itself; call [runCurrent] first so the session saw it up. */
        fun drop() {
            state.value = ConnectionState.Disconnected
        }

        override fun hasCharacteristic(service: UUID, characteristic: UUID) =
            state.value is ConnectionState.Connected && service == this.service

        override suspend fun read(service: UUID, characteristic: UUID): ByteArray =
            if (characteristic == QcyUuids.BATTERY) byteArrayOf(80, 80, 0) else ByteArray(0)

        override suspend fun write(service: UUID, characteristic: UUID, data: ByteArray) {
            written += data
        }

        override suspend fun enableNotifications(service: UUID, characteristic: UUID) = onSetup()
    }

    private val link = FakeLink()

    private fun TestScope.session(companion: String? = null) = QcySession(
        client = link,
        companions = { name, _ -> companion?.let { device(it, name) } },
        scope = backgroundScope,
    ).also { runCurrent() }

    private fun device(address: String, name: String?) = DiscoveredDevice(
        address = address,
        name = name,
        rssi = -50,
        serviceUuids = emptyList(),
        manufacturerData = emptyMap(),
        lastSeenMillis = 0,
    )

    private fun silence() = GattTimeoutException("connecting", 15_000)

    @Test
    fun `a session is ready and active once the protocol is set up`() = runTest {
        val session = session()
        val setup = CompletableDeferred<Boolean>()
        link.onSetup = { setup.complete(session.ready.value) }

        session.connect(MAIN)

        assertFalse("ready before the setup was done", setup.await())
        assertTrue(session.ready.value)
        assertTrue(session.active.value)
        assertEquals(Transport.A001, session.transport.value)
    }

    @Test
    fun `a silent audio endpoint falls back to the companion`() = runTest {
        val session = session(companion = COMPANION)
        link.onConnect = { if (it == MAIN) throw silence() }

        session.connect(MAIN, name = "QCY H3")

        assertEquals(listOf(MAIN, COMPANION), link.opened)
        assertTrue(session.ready.value)
    }

    @Test
    fun `a silent headset without companion reports the timeout`() = runTest {
        val session = session()
        link.onConnect = { throw silence() }

        val error = runCatching { session.connect(MAIN) }.exceptionOrNull()

        assertTrue("was $error", error is GattTimeoutException)
        assertFalse(session.ready.value)
        assertFalse(session.active.value)
    }

    @Test
    fun `a dropped link is reopened and becomes ready again`() = runTest {
        val session = session()
        session.connect(MAIN)
        val ready = mutableListOf<Boolean>()
        backgroundScope.launch { session.ready.collect { ready += it } }
        runCurrent()

        link.drop()
        runCurrent()
        assertTrue("a short drop keeps the session active", session.active.value)
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf(MAIN, MAIN), link.opened)
        assertEquals(listOf(true, false, true), ready)
    }

    @Test
    fun `reconnecting survives a timeout and gives up after three attempts`() = runTest {
        val session = session()
        session.connect(MAIN)
        runCurrent()
        link.onConnect = { throw silence() }

        link.drop()
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(1 + 3, link.opened.size)
        assertFalse(session.active.value)
        assertFalse(session.ready.value)
    }

    @Test
    fun `a second drop after a reconnect is handled as well`() = runTest {
        val session = session()
        session.connect(MAIN)
        runCurrent()

        repeat(2) {
            link.drop()
            advanceTimeBy(5_000)
            runCurrent()
        }

        assertEquals(3, link.opened.size)
        assertTrue(session.ready.value)
    }

    @Test
    fun `disconnecting ends a connection attempt`() = runTest {
        val session = session(companion = COMPANION)
        link.onConnect = { awaitCancellation() }
        var error: Throwable? = null
        val job = launch { error = runCatching { session.connect(MAIN) }.exceptionOrNull() }
        runCurrent()

        session.disconnect()
        job.join()
        advanceTimeBy(60_000)

        assertTrue("was $error", error is CancellationException)
        assertEquals("no fallback may follow", listOf(MAIN), link.opened)
        assertEquals(ConnectionState.Disconnected, session.connectionState.value)
    }

    @Test
    fun `cancelling the caller leaves the session free`() = runTest {
        val session = session(companion = COMPANION)
        link.onConnect = { awaitCancellation() }
        val job = launch { session.connect(MAIN) }
        runCurrent()

        job.cancel()
        job.join()
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(listOf(MAIN), link.opened)
        assertFalse(session.active.value)
        assertEquals(ConnectionState.Disconnected, session.connectionState.value)
    }

    @Test
    fun `disconnecting ends the automatic reconnect`() = runTest {
        val session = session()
        session.connect(MAIN)
        runCurrent()
        link.drop()
        runCurrent()

        session.disconnect()
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(1, link.opened.size)
        assertFalse(session.active.value)
    }

    @Test
    fun `a link lost during setup is not a connection`() = runTest {
        val session = session()
        link.onSetup = { link.drop() }

        val error = runCatching { session.connect(MAIN) }.exceptionOrNull()

        assertTrue("was $error", error is IllegalStateException)
        assertFalse(session.ready.value)
    }

    @Test
    fun `waiting for an equaliser report ends when none arrives`() = runTest {
        val session = session()
        session.connect(MAIN)

        assertFalse(session.awaitEqualizerReport(1_000))
    }

    @Test
    fun `the strength of new JieLi firmware keeps the active mode and scene`() = runTest {
        link.service = QcyUuids.JIELI_SERVICE
        val session = session()
        session.connect(MAIN, name = "QCY H3", newJieLi = true)

        assertArrayEquals(bytes(1, 3, 60), noiseWrite(session, AncSetting(NoiseMode.ANC, 3, 40), 60))
        assertArrayEquals(
            bytes(3, 1, 60),
            noiseWrite(session, AncSetting(NoiseMode.TRANSPARENCY, 0, 40), 60),
        )
        assertArrayEquals(bytes(2, 0, 60), noiseWrite(session, AncSetting(NoiseMode.OFF, 0, 0), 60))
    }

    /** Selects [active], moves the strength to [level] and returns the noise triple written. */
    private suspend fun noiseWrite(session: QcySession, active: AncSetting, level: Int): ByteArray? {
        session.setAnc(active)
        link.written.clear()
        session.setAncLevel(level)
        val writes = link.written
            .flatMap { RcspFrame.decode(it).packets }
            .map { it.payload }
            .filter { it.firstOrNull() == QcyCommandId.ANC_SETTING.toByte() }
        assertEquals(1, writes.size)
        assertNull(writes.single().getOrNull(5))
        return writes.single().copyOfRange(2, 5)
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private companion object {
        const val MAIN = "00:11:22:33:44:55"
        const val COMPANION = "00:11:22:33:44:66"
    }
}

package dev.hyperqcy.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothManager
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import org.mockito.stubbing.Answer

/** What [QcyGattClient.connect] does when the headset refuses, stays silent or is given up on. */
@OptIn(ExperimentalCoroutinesApi::class)
class QcyGattClientConnectTest {

    private var opens = 0

    /** Returns null for a link that never answers, or the error `connectGatt` fails with. */
    private var refusal: Exception? = null

    private fun client(): QcyGattClient {
        val device = mock<BluetoothDevice> { method ->
            if (method == "connectGatt") {
                opens++
                refusal?.let { throw it }
                Mockito.mock(BluetoothGatt::class.java)
            } else {
                null
            }
        }
        val adapter = mock<BluetoothAdapter> { method ->
            device.takeIf { method == "getRemoteDevice" }
        }
        val manager = mock<BluetoothManager> { method -> adapter.takeIf { method == "getAdapter" } }
        lateinit var context: Context
        context = mock<Context> { method ->
            when (method) {
                "getSystemService" -> manager
                "getSystemServiceName" -> Context.BLUETOOTH_SERVICE
                "getApplicationContext" -> context
                else -> null
            }
        }
        return QcyGattClient(context)
    }

    /** A mock answering by method name; null falls back to Mockito's default value. */
    private inline fun <reified T> mock(crossinline answer: (String) -> Any?): T =
        Mockito.mock(
            T::class.java,
            Answer { call -> answer(call.method.name) ?: Mockito.RETURNS_DEFAULTS.answer(call) },
        )

    @Test
    fun `a refused connection tries every way of opening the link`() = runTest {
        refusal = IllegalStateException("GATT error 133")
        val client = client()

        val error = runCatching { client.connect(ADDRESS) }.exceptionOrNull()

        assertEquals("GATT error 133", error?.message)
        assertEquals(3, opens)
        assertEquals(ConnectionState.Failed(ADDRESS, "GATT error 133"), client.state.value)
    }

    @Test
    fun `a silent headset is retried and reported as a failure, not as a cancellation`() = runTest {
        val client = client()

        val error = runCatching { client.connect(ADDRESS) }.exceptionOrNull()

        assertTrue("was $error", error is GattTimeoutException)
        assertFalse(error is CancellationException)
        assertEquals(3, opens)
        assertTrue(client.state.value is ConnectionState.Failed)
    }

    @Test
    fun `the state stays connecting between two attempts`() = runTest {
        val client = client()
        val states = mutableListOf<ConnectionState>()
        backgroundScope.launch { client.state.collect { states += it } }
        runCurrent()

        runCatching { client.connect(ADDRESS) }
        runCurrent()

        assertEquals(
            listOf("Disconnected", "Connecting", "Failed"),
            states.map { it::class.simpleName },
        )
    }

    @Test
    fun `closing stops the attempt that is running and starts no other`() = runTest {
        val client = client()
        var error: Throwable? = null
        val job = launch { error = runCatching { client.connect(ADDRESS) }.exceptionOrNull() }
        advanceTimeBy(1_000)
        assertEquals(1, opens)

        client.close()
        job.join()

        assertTrue("was $error", error is CancellationException)
        assertEquals(1_000L, currentTime)
        assertEquals(1, opens)
        assertEquals(ConnectionState.Disconnected, client.state.value)
    }

    @Test
    fun `cancelling the caller closes the link`() = runTest {
        val client = client()
        val job = launch { client.connect(ADDRESS) }
        advanceTimeBy(1_000)

        job.cancel()
        job.join()

        assertEquals(1, opens)
        assertEquals(ConnectionState.Disconnected, client.state.value)
    }

    @Test
    fun `a newer connection replaces the running one`() = runTest {
        val client = client()
        var first: Throwable? = null
        launch { first = runCatching { client.connect(ADDRESS) }.exceptionOrNull() }
        advanceTimeBy(1_000)

        val second = launch { runCatching { client.connect(ADDRESS) } }
        runCurrent()

        assertTrue("was $first", first is CancellationException)
        assertEquals(2, opens)
        assertEquals(ConnectionState.Connecting, client.state.value)
        second.cancel()
    }

    private companion object {
        const val ADDRESS = "00:11:22:33:44:55"
    }
}

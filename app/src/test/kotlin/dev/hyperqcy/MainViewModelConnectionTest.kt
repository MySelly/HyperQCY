package dev.hyperqcy

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.lifecycle.ViewModelStore
import dev.hyperqcy.automation.DeviceAutomation
import dev.hyperqcy.automation.DeviceAutomationStore
import dev.hyperqcy.autoeq.AutoEqStore
import dev.hyperqcy.bluetooth.ConnectionState
import dev.hyperqcy.bluetooth.DiscoveredDevice
import dev.hyperqcy.bluetooth.GattTimeoutException
import dev.hyperqcy.bluetooth.QcySession
import dev.hyperqcy.bluetooth.Transport
import dev.hyperqcy.protocol.NoiseMode
import dev.hyperqcy.protocol.autoeq.QcyAutoEqProfiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.MockedConstruction
import org.mockito.Mockito
import org.mockito.invocation.Invocation
import org.mockito.invocation.InvocationOnMock
import org.mockito.stubbing.Answer
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn

/** What the app does around a session: automation, saved AutoEQ, keep-alive and auto-connect. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelConnectionTest {

    // --- a scripted session ---

    private val state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    private val ready = MutableStateFlow(false)
    private val active = MutableStateFlow(false)

    /** Writes and link calls in the order they reached the session. */
    private val calls = mutableListOf<String>()
    private var onConnect: suspend () -> Unit = { linkUp() }

    private val session: QcySession = run {
        val others = mutableMapOf<String, Any?>(
            "getConnectionState" to state,
            "getReady" to ready,
            "getActive" to active,
            "getTransport" to MutableStateFlow(Transport.JIELI),
        )
        Mockito.mock(
            QcySession::class.java,
            Answer { call ->
                val name = call.method.name
                when {
                    name == "connect" -> suspending(call) {
                        calls += name
                        onConnect()
                    }
                    name == "awaitEqualizerReport" -> suspending(call) {
                        delay(2_000)
                        true
                    }
                    name == "disconnect" -> {
                        calls += name
                        linkDown()
                        active.value = false
                        null
                    }
                    name.startsWith("set") -> {
                        calls += name
                        Unit
                    }
                    call.method.returnType == StateFlow::class.java ->
                        others.getOrPut(name) { MutableStateFlow(null) }
                    else -> Mockito.RETURNS_DEFAULTS.answer(call)
                }
            },
        )
    }

    /** Runs [block] as the body of a mocked suspend function. */
    private fun suspending(call: InvocationOnMock, block: suspend () -> Any): Any? {
        // Mockito leaves the continuation out of the plain argument list.
        @Suppress("UNCHECKED_CAST")
        val continuation = (call as Invocation).rawArguments.last() as Continuation<Any>
        return block.startCoroutineUninterceptedOrReturn(continuation)
    }

    private fun linkUp() {
        state.value = ConnectionState.Connected(ADDRESS)
        active.value = true
        ready.value = true
    }

    private fun linkDown() {
        ready.value = false
        state.value = ConnectionState.Disconnected
    }

    // --- a scripted application ---

    private val preferences = mutableMapOf<String, FakePreferences>()
    private val services = mutableListOf<String>()

    private val application: Application = run {
        val adapter = Mockito.mock(BluetoothAdapter::class.java)
        Mockito.`when`(adapter.isEnabled).thenReturn(true)
        val manager = Mockito.mock(BluetoothManager::class.java)
        Mockito.`when`(manager.adapter).thenReturn(adapter)
        val configuration = Mockito.mock(Configuration::class.java)
        val locales = Mockito.mock(LocaleList::class.java)
        Mockito.`when`(configuration.locales).thenReturn(locales)
        val resources = Mockito.mock(Resources::class.java)
        Mockito.`when`(resources.configuration).thenReturn(configuration)
        Mockito.mock(
            Application::class.java,
            Answer { call ->
                when (call.method.name) {
                    "getResources" -> resources
                    "getApplicationContext" -> call.mock
                    "getSharedPreferences" ->
                        preferences.getOrPut(call.getArgument(0)) { FakePreferences() }
                    "getSystemService" ->
                        manager.takeIf { call.arguments[0] == BluetoothManager::class.java }
                    // The stubbed SDK version is 0, for which AndroidX picks startService.
                    "startForegroundService", "startService" -> null.also { services += "start" }
                    "stopService" -> true.also { services += "stop" }
                    else -> Mockito.RETURNS_DEFAULTS.answer(call)
                }
            },
        )
    }

    private lateinit var intents: MockedConstruction<Intent>
    private val store = ViewModelStore()

    @Before
    fun setUp() {
        // The framework stubs return null from Intent's builder methods.
        intents = Mockito.mockConstruction(
            Intent::class.java,
            Mockito.withSettings().defaultAnswer(Mockito.RETURNS_SELF),
        )
    }

    @After
    fun tearDown() {
        intents.close()
        Dispatchers.resetMain()
    }

    private fun viewModelTest(body: suspend TestScope.(MainViewModel) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = MainViewModel(application, session)
        store.put("test", viewModel)
        try {
            runCurrent()
            services.clear()
            body(viewModel)
        } finally {
            store.clear()
        }
    }

    private fun remember() {
        application.getSharedPreferences("hyperqcy_last_device", 0).edit()
            .putString("control_address", ADDRESS)
            .putString("control_name", "QCY H3")
            .apply()
    }

    private fun saveProfile() = DeviceAutomationStore(application).save(
        ADDRESS,
        DeviceAutomation(
            applyProfileOnConnect = true,
            profileSummary = "ANC",
            profileAncMode = NoiseMode.TRANSPARENCY,
        ),
    )

    private val device = DiscoveredDevice(
        address = ADDRESS,
        name = "QCY H3",
        rssi = -50,
        serviceUuids = emptyList(),
        manufacturerData = emptyMap(),
        lastSeenMillis = 0,
    )

    // --- tests ---

    @Test
    fun `the saved profile is written after a connect and after an automatic reconnect`() =
        viewModelTest { viewModel ->
            saveProfile()
            viewModel.connect(device)
            advanceTimeBy(5_000)
            assertEquals(1, calls.count { it == "setNoiseMode" })
            assertTrue(viewModel.automationState.value.applyProfileOnConnect)

            // QcySession reopens the link by itself; the view model is not asked to connect.
            linkDown()
            advanceTimeBy(1_000)
            linkUp()
            advanceTimeBy(5_000)

            assertEquals(1, calls.count { it == "connect" })
            assertEquals(2, calls.count { it == "setNoiseMode" })
            assertTrue(viewModel.automationState.value.applyProfileOnConnect)
        }

    @Test
    fun `the saved curve waits for the equaliser report and goes before the profile`() =
        viewModelTest { viewModel ->
            saveProfile()
            AutoEqStore.setProfile(application, ADDRESS, QcyAutoEqProfiles.profiles.first().name)
            viewModel.connect(device)

            // The report takes 2 s here, longer than the profile's own start-up delay.
            advanceTimeBy(1_900)
            assertFalse("setClassicEqCurve" in calls)
            assertFalse("setNoiseMode" in calls)

            advanceTimeBy(3_000)
            assertEquals(
                listOf("connect", "setClassicEqCurve", "setNoiseMode"),
                calls.filter { it != "setTouchControls" },
            )
        }

    @Test
    fun `the keep-alive service stays up while a dropped link is reopened`() =
        viewModelTest { viewModel ->
            viewModel.connect(device)
            runCurrent()
            assertEquals(listOf("start"), services)

            linkDown()
            runCurrent()
            linkUp()
            runCurrent()
            assertEquals(listOf("start"), services)

            linkDown()
            active.value = false
            runCurrent()
            assertEquals(listOf("start", "stop"), services)
        }

    @Test
    fun `a failed attempt does not block the automatic connect`() {
        remember()
        state.value = ConnectionState.Failed(ADDRESS, "GATT error 133")
        viewModelTest { viewModel ->
            advanceTimeBy(1_000)

            assertEquals(listOf("connect"), calls)
            assertEquals(ADDRESS, viewModel.connectedDevice.value?.address)
        }
    }

    @Test
    fun `cancelling stops a manual connect and keeps the remembered headset`() {
        remember()
        state.value = ConnectionState.Connecting // keeps the launch-time connect out of the way
        viewModelTest { viewModel ->
            state.value = ConnectionState.Disconnected
            onConnect = {
                state.value = ConnectionState.Connecting
                awaitCancellation()
            }
            viewModel.connect(device)
            advanceTimeBy(1_000)
            assertTrue(viewModel.connecting.value)

            viewModel.cancelConnect()
            advanceTimeBy(1_000)

            assertFalse(viewModel.connecting.value)
            assertFalse(viewModel.busy.value)
            assertNull(viewModel.error.value)
            assertEquals(listOf("connect", "disconnect"), calls)
            assertNotNull(preferences["hyperqcy_last_device"]?.getString("control_address", null))
        }
    }

    @Test
    fun `cancelling stops the launch-time connect`() {
        remember()
        onConnect = {
            state.value = ConnectionState.Connecting
            awaitCancellation()
        }
        viewModelTest { viewModel ->
            advanceTimeBy(1_000)
            assertTrue(viewModel.reconnecting.value)
            assertTrue(viewModel.connecting.value)

            viewModel.cancelConnect()
            runCurrent()

            assertFalse(viewModel.reconnecting.value)
            assertFalse(viewModel.connecting.value)
        }
    }

    @Test
    fun `a silent headset is reported to the user`() = viewModelTest { viewModel ->
        onConnect = {
            val error = GattTimeoutException("connecting", 15_000)
            state.value = ConnectionState.Failed(ADDRESS, error.message.orEmpty())
            throw error
        }
        viewModel.connect(device)
        advanceTimeBy(1_000)

        assertEquals(
            "The headset did not answer. Move it closer and try again.",
            viewModel.error.value,
        )
        assertFalse(viewModel.connecting.value)
    }

    /** In-memory [SharedPreferences]; edits apply immediately. */
    private class FakePreferences : SharedPreferences, SharedPreferences.Editor {
        private val values = mutableMapOf<String, Any?>()

        override fun getAll(): Map<String, *> = values
        override fun getString(key: String, defValue: String?) = values[key] as String? ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: Set<String>?) =
            values[key] as Set<String>? ?: defValues
        override fun getInt(key: String, defValue: Int) = values[key] as Int? ?: defValue
        override fun getLong(key: String, defValue: Long) = values[key] as Long? ?: defValue
        override fun getFloat(key: String, defValue: Float) = values[key] as Float? ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) =
            values[key] as Boolean? ?: defValue
        override fun contains(key: String) = key in values
        override fun edit(): SharedPreferences.Editor = this
        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?,
        ) = Unit

        private fun put(key: String, value: Any?) = apply { values[key] = value }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, values: Set<String>?) = put(key, values)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = apply { values.remove(key) }
        override fun clear() = apply { values.clear() }
        override fun commit() = true
        override fun apply() = Unit
    }

    private companion object {
        const val ADDRESS = "00:11:22:33:44:55"
    }
}

package dev.hyperqcy.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadsetEndpointsTest {
    private fun device(address: String, name: String?, bonded: Boolean = false) = DiscoveredDevice(
        address = address,
        name = name,
        rssi = -50,
        serviceUuids = emptyList(),
        manufacturerData = emptyMap(),
        lastSeenMillis = 0L,
        isBonded = bonded,
    )

    private val audio = device("AA:00:00:00:00:01", "QCY H3")
    private val companion = device("AA:00:00:00:00:02", "QCY H3 app")
    private val other = device("BB:00:00:00:00:01", "QCY T13 ANC app")

    @Test
    fun `audio row resolves control to the companion endpoint`() {
        val endpoints = resolveHeadsetEndpoints(audio, listOf(audio, companion, other))

        assertEquals(companion.address, endpoints.control.address)
        assertEquals(audio.address, endpoints.media?.address)
        assertTrue(endpoints.splitsAudio)
        assertEquals(audio.address, endpoints.mediaAddress)
    }

    @Test
    fun `companion row resolves media to the audio endpoint`() {
        val endpoints = resolveHeadsetEndpoints(companion, listOf(audio, companion, other))

        assertEquals(companion.address, endpoints.control.address)
        assertEquals(audio.address, endpoints.media?.address)
        assertTrue(endpoints.splitsAudio)
        assertEquals(audio.address, endpoints.mediaAddress)
    }

    @Test
    fun `lone identity serves both roles`() {
        val endpoints = resolveHeadsetEndpoints(companion, listOf(companion, other))

        assertEquals(companion, endpoints.control)
        assertNull(endpoints.media)
        assertFalse(endpoints.splitsAudio)
        assertNull(endpoints.mediaAddress)
    }

    @Test
    fun `bonded audio endpoint without advertisement is still preferred for media`() {
        val bondedAudio = device("AA:00:00:00:00:01", "QCY H3", bonded = true)
        val endpoints = resolveHeadsetEndpoints(companion, listOf(companion, bondedAudio))

        assertEquals(bondedAudio.address, endpoints.media?.address)
        assertTrue(endpoints.media?.isBonded == true)
    }

    @Test
    fun `siblings include both identities but never the selection itself`() {
        val siblings = headsetSiblings(companion, listOf(audio, companion, other))

        assertEquals(listOf(audio.address), siblings.map { it.address })
    }

    @Test
    fun `unnamed headsets do not become siblings of each other`() {
        val first = device("AA:00:00:00:00:03", null)
        val second = device("AA:00:00:00:00:04", null)

        assertTrue(headsetSiblings(first, listOf(first, second)).isEmpty())
    }
}

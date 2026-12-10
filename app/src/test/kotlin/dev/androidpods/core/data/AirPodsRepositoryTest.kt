// SPDX-License-Identifier: GPL-3.0-or-later
package dev.androidpods.core.data

import dev.androidpods.core.airpods.AirPodsCapabilities
import dev.androidpods.core.airpods.BatteryChargeStatus
import dev.androidpods.core.airpods.BatteryComponentState
import dev.androidpods.core.airpods.EarDetectionState
import dev.androidpods.core.airpods.PressSpeed
import dev.androidpods.core.bluetooth.AirPodsTransport
import dev.androidpods.core.bluetooth.FakeAirPodsTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Fixture packets: app/src/test/resources/fixtures/aap/session-start-capture.txt -- the same
// sanitized AirPods 4 capture AapPacketDecoderTest verifies against (PROJECT.md §28).
private fun loadFixturePacket(index: Int): ByteArray {
    val line = object {}.javaClass.getResourceAsStream("/fixtures/aap/session-start-capture.txt")
        ?.bufferedReader()
        ?.readLines()
        ?.first { !it.startsWith("#") && it.startsWith("$index ") }
        ?: error("packet $index not found in fixture")
    val tokens = line.trim().split(Regex("\\s+"))
    return tokens.drop(3).map { it.toInt(16).toByte() }.toByteArray()
}

private fun hex(bytes: String) = bytes.split(" ").map { it.toInt(16).toByte() }.toByteArray()

// Captured on AirPods 4 (2026-12-10); the first earbud entry is the primary bud (04 left, 02 right).
private val LEFT_PRIMARY_BATTERY = hex("04 00 04 00 04 00 03 04 01 63 02 01 02 01 64 02 01 08 01 00 04 01")
private val RIGHT_PRIMARY_BATTERY = hex("04 00 04 00 04 00 03 02 01 64 02 01 04 01 62 02 01 08 01 00 04 01")

// 0 = in ear, 1 = out; the bytes are primary then secondary, not left then right.
private fun ear(primary: Int, secondary: Int) = hex("04 00 04 00 06 00 0$primary 0$secondary")

@OptIn(ExperimentalCoroutinesApi::class)
class AirPodsRepositoryTest {
    @Test
    fun `write operation fails instead of pretending success while disconnected`() = runTest {
        val repository = AirPodsRepository(FakeAirPodsTransport(), backgroundScope, FakeTierProbeCache())

        val failure = runCatching { repository.setPressSpeed(PressSpeed.SLOW) }.exceptionOrNull()

        assertTrue(failure is IOException)
    }

    @Test
    fun `transport write failure propagates through repository operations`() = runTest {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())
        repository.connect()
        transport.sendFailure = IOException("write failed")

        val failure = runCatching { repository.setPressSpeed(PressSpeed.SLOW) }.exceptionOrNull()

        assertTrue(failure is IOException)
    }

    @Test
    fun `initial state is disconnected with unknown capabilities`() = runTest {
        val repository = AirPodsRepository(FakeAirPodsTransport(), backgroundScope, FakeTierProbeCache())

        val state = repository.state.value

        assertEquals(AirPodsTransport.ConnectionState.Disconnected, state.connection)
        assertEquals(AirPodsCapabilities.UNKNOWN, state.capabilities)
    }

    @Test
    fun `device info event resolves capabilities from the model number`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())

        transport.emit(loadFixturePacket(3)) // INFORMATION, modelNumber A3050

        val capabilities = repository.state.value.capabilities
        assertTrue(capabilities.supportsEarDetection)
    }

    @Test
    fun `battery event updates battery state`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())

        transport.emit(loadFixturePacket(21)) // BATTERY_INFO

        val battery = repository.state.value.battery
        assertEquals(BatteryComponentState(95, BatteryChargeStatus.NOT_CHARGING), battery?.left)
        assertEquals(BatteryComponentState(96, BatteryChargeStatus.NOT_CHARGING), battery?.right)
    }

    @Test
    fun `battery state preserves last known case level when case disconnects or closes`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())

        // 1. Battery packet with active case at 80%
        val initialPacket = byteArrayOf(
            0x04, 0x00, 0x04, 0x00, 0x04, 0x00, 0x01,
            0x02, 0x01, 95.toByte(), 0x02, 0x00,
            0x04, 0x01, 95.toByte(), 0x02, 0x00,
            0x08, 0x01, 80.toByte(), 0x02, 0x00,
        )
        transport.emit(initialPacket)
        assertEquals(80, repository.state.value.battery?.case?.level)
        assertEquals(BatteryChargeStatus.NOT_CHARGING, repository.state.value.battery?.case?.status)

        // 2. Subsequent packet where case is closed/disconnected (level 0, status DISCONNECTED)
        val closedCasePacket = byteArrayOf(
            0x04, 0x00, 0x04, 0x00, 0x04, 0x00, 0x01,
            0x02, 0x01, 94.toByte(), 0x02, 0x00,
            0x04, 0x01, 94.toByte(), 0x02, 0x00,
            0x08, 0x01, 0.toByte(), 0x00, 0x00,
        )
        transport.emit(closedCasePacket)

        val updatedBattery = repository.state.value.battery
        assertEquals(94, updatedBattery?.left?.level)
        assertEquals(94, updatedBattery?.right?.level)
        assertEquals(80, updatedBattery?.case?.level)
        assertEquals(BatteryChargeStatus.DISCONNECTED, updatedBattery?.case?.status)
    }

    @Test
    fun `ear detection event updates ear detection state`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())

        transport.emit(loadFixturePacket(27)) // EAR_DETECTION

        assertEquals(EarDetectionState(leftInEar = false, rightInEar = false), repository.state.value.earDetection)
    }

    @Test
    fun `ear detection follows the primary bud through a role switch`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())
        suspend fun emitAndExpect(packet: ByteArray, left: Boolean, right: Boolean) {
            transport.emit(packet)
            assertEquals(EarDetectionState(leftInEar = left, rightInEar = right), repository.state.value.earDetection)
        }

        transport.emit(LEFT_PRIMARY_BATTERY)
        emitAndExpect(ear(0, 1), left = true, right = false) // only the left bud in
        emitAndExpect(ear(0, 0), left = true, right = true)
        emitAndExpect(ear(1, 0), left = false, right = true) // left, the primary, taken out
        emitAndExpect(ear(0, 1), left = false, right = true) // buds trade roles, battery not here yet
        emitAndExpect(RIGHT_PRIMARY_BATTERY, left = false, right = true)
        emitAndExpect(ear(0, 1), left = false, right = true) // AirPods repeat the packet
        emitAndExpect(ear(0, 0), left = true, right = true)
        emitAndExpect(ear(1, 0), left = true, right = false) // right, now primary, taken out
    }

    @Test
    fun `one-sided ear state waits until the primary bud is known, also after a reconnect`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())
        repository.connect()

        transport.emit(ear(0, 1))
        assertEquals(null, repository.state.value.earDetection)
        transport.emit(LEFT_PRIMARY_BATTERY)
        assertEquals(EarDetectionState(leftInEar = true, rightInEar = false), repository.state.value.earDetection)

        transport.disconnect()
        repository.connect()
        transport.emit(ear(0, 1))
        assertEquals(null, repository.state.value.earDetection)
    }

    @Test
    fun `connect drives the transport and starts the AAP handshake`() = runTest {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())

        repository.connect()

        assertEquals(AirPodsTransport.ConnectionState.Connected, transport.state.value)
        assertEquals(5, transport.sent.size)
    }

    @Test
    fun `connect leaves state Failed instead of throwing when the transport fails to connect`() = runTest {
        val failure = AirPodsTransport.ConnectionState.Failed("ACL connection failed")
        val transport = FakeAirPodsTransport(connectOutcome = failure)
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())

        repository.connect()

        assertEquals(failure, transport.state.value)
        assertTrue(transport.sent.isEmpty())
    }

    @Test
    fun `connect skips the transport when the tier probe cache already confirms unsupported`() = runTest {
        val transport = FakeAirPodsTransport()
        val cache = FakeTierProbeCache().apply {
            recordProbeResult(transport.deviceAddress, supported = false)
            recordProbeResult(transport.deviceAddress, supported = false)
        }
        val repository = AirPodsRepository(transport, backgroundScope, cache)

        repository.connect()

        assertEquals(0, transport.connectCallCount)
        assertTrue(repository.state.value.connection is AirPodsTransport.ConnectionState.Failed)
    }

    @Test
    fun `connect records a successful probe in the cache when none exists yet`() = runTest {
        val transport = FakeAirPodsTransport()
        val cache = FakeTierProbeCache()
        val repository = AirPodsRepository(transport, backgroundScope, cache)

        repository.connect()

        assertEquals(true, cache.tierBSupported(transport.deviceAddress))
    }

    @Test
    fun `a single failed probe does not yet skip the next connect attempt`() = runTest {
        val transport = FakeAirPodsTransport(connectOutcome = AirPodsTransport.ConnectionState.Failed("ACL connection failed"))
        val cache = FakeTierProbeCache()
        val repository = AirPodsRepository(transport, backgroundScope, cache)

        repository.connect()

        assertEquals(null, cache.tierBSupported(transport.deviceAddress))
        assertEquals(1, transport.connectCallCount)
    }

    @Test
    fun `only a second consecutive failed probe confirms unsupported and starts skipping`() = runTest {
        val transport = FakeAirPodsTransport(connectOutcome = AirPodsTransport.ConnectionState.Failed("ACL connection failed"))
        val cache = FakeTierProbeCache()
        val repository = AirPodsRepository(transport, backgroundScope, cache)

        repository.connect()
        repository.connect()
        repository.connect()

        assertEquals(false, cache.tierBSupported(transport.deviceAddress))
        assertEquals(2, transport.connectCallCount)
    }

    @Test
    fun `a successful probe resets a prior single failure`() = runTest {
        val cache = FakeTierProbeCache().apply { recordProbeResult("02:00:00:00:00:01", supported = false) }

        cache.recordProbeResult("02:00:00:00:00:01", supported = true)

        assertEquals(true, cache.tierBSupported("02:00:00:00:00:01"))
    }

    @Test
    fun `motion stream start updates state and stopMotionStream resets state`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())
        repository.connect()

        repository.startMotionStream()
        assertTrue(repository.state.value.motionStreamActive)

        repository.stopMotionStream()
        assertFalse(repository.state.value.motionStreamActive)
        assertEquals(null, repository.state.value.headOrientation)
    }

    @Test
    fun `disconnect automatically resets motionStreamActive and headOrientation`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())
        repository.connect()

        repository.startMotionStream()
        assertTrue(repository.state.value.motionStreamActive)

        transport.disconnect()
        assertFalse(repository.state.value.motionStreamActive)
        assertEquals(null, repository.state.value.headOrientation)
    }

    @Test
    fun `requestStopMotionStream stops stream via repository background scope`() = runTest(UnconfinedTestDispatcher()) {
        val transport = FakeAirPodsTransport()
        val repository = AirPodsRepository(transport, backgroundScope, FakeTierProbeCache())
        repository.connect()

        repository.startMotionStream()
        assertTrue(repository.state.value.motionStreamActive)

        repository.requestStopMotionStream()
        testScheduler.advanceTimeBy(200)
        testScheduler.runCurrent()
        assertFalse(repository.state.value.motionStreamActive)
    }
}

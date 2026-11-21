package com.nxd1frnt.clockdesk2.connect

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import androidx.preference.PreferenceManager
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectDevice
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectPacket
import com.nxd1frnt.clockdesk2.connect.transport.DeskConnectConnection
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DeskConnectBatteryReportingTest {
    private lateinit var context: Context
    private lateinit var manager: DeskConnectManager
    private lateinit var connection: DeskConnectConnection
    private lateinit var socket: TestSocket

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean("deskconnect_enabled", false).commit()
        manager = DeskConnectManager::class.java.getDeclaredConstructor(Context::class.java)
            .apply { isAccessible = true }.newInstance(context)
        socket = TestSocket()
        connection = DeskConnectConnection(socket, DeskConnectDevice("peer", "Peer", isPaired = true),
            manager.security, { _, _, _ -> }, {})
        manager.activeConnections["peer"] = connection
    }

    @After fun tearDown() { manager.stop() }

    @Test fun publishesPercentageAndChargingChangesWithoutDuplicates() {
        battery(126, 200, BatteryManager.BATTERY_STATUS_DISCHARGING)
        battery(126, 200, BatteryManager.BATTERY_STATUS_DISCHARGING)
        battery(128, 200, BatteryManager.BATTERY_STATUS_DISCHARGING)
        battery(128, 200, BatteryManager.BATTERY_STATUS_CHARGING)
        val packets = packets()
        assertEquals(listOf(63, 64, 64), packets.map { it.body.getInt("currentCharge") })
        assertEquals(listOf(false, false, true), packets.map { it.body.getBoolean("isCharging") })
        assertTrue(packets.all { it.type == DeskConnectPacket.TYPE_BATTERY })
    }

    @Test fun unpairedDevicesReceiveNoBatteryReports() {
        connection.device.isPaired = false
        battery(50, 100, BatteryManager.BATTERY_STATUS_CHARGING)
        assertTrue(packets().isEmpty())
    }

    @Test fun reportsMissingBatteryAsMinusOne() {
        battery(-1, 0, BatteryManager.BATTERY_STATUS_UNKNOWN)
        assertEquals(-1, packets().single().body.getInt("currentCharge"))
    }

    @Test fun advertisesBothBatteryDirections() {
        assertTrue(DeskConnectPacket.DEFAULT_INCOMING_CAPABILITIES.contains(DeskConnectPacket.TYPE_BATTERY_REQUEST))
        assertTrue(DeskConnectPacket.DEFAULT_OUTGOING_CAPABILITIES.contains(DeskConnectPacket.TYPE_BATTERY))
    }

    private fun battery(level: Int, scale: Int, status: Int) {
        val receiver = DeskConnectManager::class.java.getDeclaredField("batteryReceiver")
            .apply { isAccessible = true }.get(manager) as BroadcastReceiver
        receiver.onReceive(context, Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, level)
            .putExtra(BatteryManager.EXTRA_SCALE, scale)
            .putExtra(BatteryManager.EXTRA_STATUS, status))
    }

    private fun packets(): List<DeskConnectPacket> {
        val executor = DeskConnectConnection::class.java.getDeclaredField("sendExecutor")
            .apply { isAccessible = true }.get(connection) as ExecutorService
        executor.submit {}.get(5, TimeUnit.SECONDS)
        return socket.output.toString("UTF-8").lineSequence().filter { it.isNotBlank() }
            .map { DeskConnectPacket.fromJson(it)!! }.toList()
    }

    private class TestSocket : Socket() {
        private val closed = CountDownLatch(1)
        val output = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = object : InputStream() {
            override fun read(): Int { closed.await(); return -1 }
        }
        override fun getOutputStream() = output
        override fun isClosed() = closed.count == 0L
        override fun close() { closed.countDown() }
    }
}

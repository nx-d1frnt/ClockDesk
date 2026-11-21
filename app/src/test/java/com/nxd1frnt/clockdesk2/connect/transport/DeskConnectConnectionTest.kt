package com.nxd1frnt.clockdesk2.connect.transport

import android.content.Context
import androidx.preference.PreferenceManager
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectDevice
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectPacket
import com.nxd1frnt.clockdesk2.connect.security.DeskConnectSecurity
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DeskConnectConnectionTest {
    private lateinit var context: Context
    private lateinit var security: DeskConnectSecurity
    private val opened = mutableListOf<DeskConnectConnection>()

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        security = DeskConnectSecurity(context)
    }

    @After fun tearDown() {
        opened.forEach { it.close() }
        opened.clear()
    }

    private fun newConnection(
        socket: Socket,
        onPacket: (DeskConnectConnection, DeskConnectPacket, ByteArray?) -> Unit = { _, _, _ -> },
        onDisconnected: (DeskConnectConnection) -> Unit = {}
    ): DeskConnectConnection {
        val conn = DeskConnectConnection(
            socket,
            DeskConnectDevice("peer", "Peer", isPaired = true),
            security,
            onPacket,
            onDisconnected
        )
        opened.add(conn)
        return conn
    }

    @Test fun deliversPacketsSentAcrossPlainSocketPair() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { listener ->
            val serverAccepted = CountDownLatch(1)
            val serverSocketRef = arrayOfNulls<Socket>(1)
            Thread {
                serverSocketRef[0] = listener.accept()
                serverAccepted.countDown()
            }.apply { isDaemon = true }.start()

            val clientSocket = Socket(InetAddress.getLoopbackAddress(), listener.localPort)
            val received = CountDownLatch(1)
            val receivedType = arrayOfNulls<String>(1)
            val receivedBody = arrayOfNulls<JSONObject>(1)

            val client = newConnection(clientSocket)
            assertTrue(serverAccepted.await(10, TimeUnit.SECONDS))
            val server = newConnection(serverSocketRef[0]!!, onPacket = { _, packet, _ ->
                receivedType[0] = packet.type
                receivedBody[0] = packet.body
                received.countDown()
            })

            val sent = client.sendPacket(
                DeskConnectPacket(
                    type = DeskConnectPacket.TYPE_BATTERY,
                    body = JSONObject().put("currentCharge", 85).put("isCharging", false)
                )
            ) { ok -> assertTrue("sendPacket reported failure", ok) }

            assertTrue("packet was not delivered", received.await(10, TimeUnit.SECONDS))
            assertEquals(DeskConnectPacket.TYPE_BATTERY, receivedType[0])
            assertEquals(85, receivedBody[0]!!.optInt("currentCharge"))
            assertEquals(false, receivedBody[0]!!.optBoolean("isCharging"))
        }
    }

    @Test fun reportsDisconnectWhenRemoteSideCloses() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { listener ->
            val serverAccepted = CountDownLatch(1)
            val serverSocketRef = arrayOfNulls<Socket>(1)
            Thread {
                serverSocketRef[0] = listener.accept()
                serverAccepted.countDown()
            }.apply { isDaemon = true }.start()

            val clientSocket = Socket(InetAddress.getLoopbackAddress(), listener.localPort)
            val disconnected = CountDownLatch(1)

            assertTrue(serverAccepted.await(10, TimeUnit.SECONDS))
            val server = newConnection(serverSocketRef[0]!!, onDisconnected = { disconnected.countDown() })
            val client = newConnection(clientSocket)

            client.close()
            assertTrue("onDisconnected was not fired on EOF", disconnected.await(10, TimeUnit.SECONDS))
            assertFalseCompat(server.isAlive())
        }
    }

    private fun assertFalseCompat(value: Boolean) = assertTrue("expected false", !value)
}

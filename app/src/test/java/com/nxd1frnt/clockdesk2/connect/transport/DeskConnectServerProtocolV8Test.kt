package com.nxd1frnt.clockdesk2.connect.transport

import android.content.Context
import androidx.preference.PreferenceManager
import com.nxd1frnt.clockdesk2.connect.DeskConnectManager
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectDevice
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectPacket
import com.nxd1frnt.clockdesk2.connect.security.DeskConnectSecurity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DeskConnectServerProtocolV8Test {
    private lateinit var context: Context
    private val serversToStop = mutableListOf<DeskConnectServer>()
    private val socketsToClose = mutableListOf<Socket>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    @After
    fun tearDown() {
        socketsToClose.forEach { runCatching { it.close() } }
        socketsToClose.clear()
        serversToStop.forEach { runCatching { it.stop() } }
        serversToStop.clear()
    }

    private fun newDistinctSecurity(): DeskConnectSecurity {
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
        return DeskConnectSecurity(context)
    }

    @Test
    fun packetBuildersFollowProtocolV8Format() {
        assertEquals(8, DeskConnectPacket.PROTOCOL_VERSION)

        val connPacket = DeskConnectPacket.createConnectionPacket(
            deviceId = "a".repeat(32),
            deviceName = "ClockDesk",
            targetDeviceId = "b".repeat(32),
            targetProtocolVersion = 8
        )
        assertEquals(DeskConnectPacket.TYPE_IDENTITY, connPacket.type)
        assertEquals("a".repeat(32), connPacket.body.getString("deviceId"))
        assertEquals("ClockDesk", connPacket.body.getString("deviceName"))
        assertEquals(8, connPacket.body.getInt("protocolVersion"))
        assertEquals("b".repeat(32), connPacket.body.getString("targetDeviceId"))
        assertEquals(8, connPacket.body.getInt("targetProtocolVersion"))
        assertFalse(connPacket.body.has("tcpPort"))

        val encryptedIdentity = DeskConnectPacket.createFullIdentity(
            deviceId = "a".repeat(32),
            deviceName = "ClockDesk",
            deviceType = "tablet",
            tcpPort = null
        )
        assertEquals(8, encryptedIdentity.body.getInt("protocolVersion"))
        assertFalse(encryptedIdentity.body.has("tcpPort"))
        assertTrue(encryptedIdentity.body.has("incomingCapabilities"))
        assertTrue(encryptedIdentity.body.has("outgoingCapabilities"))

        val pairRequest = DeskConnectPacket.createPair(true)
        assertTrue(pairRequest.body.getBoolean("pair"))
        assertTrue(pairRequest.body.has("timestamp"))

        val pairAccept = DeskConnectPacket.createPair(true, includeTimestamp = false)
        assertTrue(pairAccept.body.getBoolean("pair"))
        assertFalse(pairAccept.body.has("timestamp"))

        val unpair = DeskConnectPacket.createPair(false)
        assertFalse(unpair.body.getBoolean("pair"))
        assertFalse(unpair.body.has("timestamp"))
    }

    @Test
    fun verificationKeyIncludesTimestampInProtocolV8() {
        val secA = newDistinctSecurity()
        val secB = newDistinctSecurity()
        val ts = 1735290000L

        val bytesA = secA.certificate.publicKey.encoded
        val bytesB = secB.certificate.publicKey.encoded
        val cmp = compareUnsigned(bytesA, bytesB)
        val first = if (cmp < 0) bytesB else bytesA
        val second = if (cmp < 0) bytesA else bytesB

        val expected = MessageDigest.getInstance("SHA-256").run {
            update(first)
            update(second)
            update(ts.toString().toByteArray(StandardCharsets.UTF_8))
            digest().joinToString("") { String.format("%02x", it) }.take(8).uppercase()
        }

        assertEquals(expected, DeskConnectManager.calculateVerificationKey(secA.certificate, secB.certificate, ts))
        assertEquals(expected, DeskConnectManager.calculateVerificationKey(secB.certificate, secA.certificate, ts))
    }

    @Test
    fun v8HandshakeExchangesEncryptedIdentityOverTls() {
        val serverSec = newDistinctSecurity()
        val clientSec = newDistinctSecurity()

        val incomingLatch = CountDownLatch(1)
        val incomingDeviceId = AtomicReference<String>()
        val incomingPacket = AtomicReference<DeskConnectPacket>()
        val incomingCert = AtomicReference<X509Certificate?>()

        val server = DeskConnectServer(serverSec, "ServerTablet") { sslSocket, cert, remoteId, packet ->
            socketsToClose.add(sslSocket)
            incomingCert.set(cert)
            incomingDeviceId.set(remoteId)
            incomingPacket.set(packet)
            incomingLatch.countDown()
        }.also {
            assertTrue(it.start())
            serversToStop.add(it)
        }

        val client = DeskConnectServer(clientSec, "ClientTablet") { sslSocket, _, _, _ ->
            socketsToClose.add(sslSocket)
        }.also {
            serversToStop.add(it)
        }

        val connectedLatch = CountDownLatch(1)
        val outgoingIdentity = AtomicReference<DeskConnectPacket?>()
        val outgoingError = AtomicReference<Exception?>()

        val target = DeskConnectDevice(
            deviceId = serverSec.deviceId,
            deviceName = "ServerTablet",
            ipAddress = InetAddress.getLoopbackAddress(),
            tcpPort = server.boundPort,
            protocolVersion = 8
        )

        client.connectToDevice(
            device = target,
            onConnected = { sslSocket, _, encryptedIdentity ->
                socketsToClose.add(sslSocket)
                outgoingIdentity.set(encryptedIdentity)
                connectedLatch.countDown()
            },
            onError = { err ->
                outgoingError.set(err)
                connectedLatch.countDown()
            }
        )

        assertTrue("Incoming v8 handshake timed out", incomingLatch.await(10, TimeUnit.SECONDS))
        assertTrue("Outgoing v8 handshake timed out", connectedLatch.await(10, TimeUnit.SECONDS))
        assertNull("Unexpected outgoing error: ${outgoingError.get()}", outgoingError.get())

        assertEquals(clientSec.deviceId, incomingDeviceId.get())
        assertEquals(clientSec.certificate, incomingCert.get())
        assertNotNull(incomingPacket.get())
        assertEquals("ClientTablet", incomingPacket.get()!!.body.getString("deviceName"))
        assertEquals("tablet", incomingPacket.get()!!.body.getString("deviceType"))
        assertTrue(incomingPacket.get()!!.body.has("incomingCapabilities"))
        assertFalse(incomingPacket.get()!!.body.has("tcpPort"))

        assertNotNull(outgoingIdentity.get())
        assertEquals(serverSec.deviceId, outgoingIdentity.get()!!.body.getString("deviceId"))
        assertEquals("ServerTablet", outgoingIdentity.get()!!.body.getString("deviceName"))
        assertEquals("tablet", outgoingIdentity.get()!!.body.getString("deviceType"))
        assertTrue(outgoingIdentity.get()!!.body.has("outgoingCapabilities"))
        assertFalse(outgoingIdentity.get()!!.body.has("tcpPort"))
    }

    @Test
    fun v8HandshakeRejectsMismatchedDeviceIdInEncryptedIdentity() {
        val peerSec = newDistinctSecurity()
        val clientSec = newDistinctSecurity()

        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { listener ->
            val serverDone = CountDownLatch(1)
            Thread {
                try {
                    val raw = listener.accept()
                    socketsToClose.add(raw)
                    val reader = BufferedReader(InputStreamReader(raw.getInputStream(), StandardCharsets.UTF_8))
                    reader.readLine() // pre-TLS connection packet

                    val ssl = peerSec.convertToSslSocket(raw, clientMode = true)
                    socketsToClose.add(ssl)
                    ssl.startHandshake()

                    // Send mismatched deviceId inside TLS
                    val spoofed = DeskConnectPacket.createFullIdentity(
                        deviceId = "f".repeat(32),
                        deviceName = "Spoofed",
                        deviceType = "desktop",
                        tcpPort = null
                    )
                    ssl.getOutputStream().write((spoofed.toJson() + "\n").toByteArray(StandardCharsets.UTF_8))
                    ssl.getOutputStream().flush()
                } catch (_: Exception) {
                } finally {
                    serverDone.countDown()
                }
            }.apply { isDaemon = true }.start()

            val client = DeskConnectServer(clientSec, "ClientTablet") { sslSocket, _, _, _ ->
                socketsToClose.add(sslSocket)
            }.also { serversToStop.add(it) }

            val resultLatch = CountDownLatch(1)
            val errorRef = AtomicReference<Exception?>()
            val connectedRef = AtomicReference<SSLSocket?>()

            client.connectToDevice(
                device = DeskConnectDevice(
                    deviceId = peerSec.deviceId,
                    deviceName = "Peer",
                    ipAddress = InetAddress.getLoopbackAddress(),
                    tcpPort = listener.localPort,
                    protocolVersion = 8
                ),
                onConnected = { sslSocket, _, _ ->
                    connectedRef.set(sslSocket)
                    socketsToClose.add(sslSocket)
                    resultLatch.countDown()
                },
                onError = { err ->
                    errorRef.set(err)
                    resultLatch.countDown()
                }
            )

            assertTrue(resultLatch.await(10, TimeUnit.SECONDS))
            assertTrue(serverDone.await(10, TimeUnit.SECONDS))
            assertNull(connectedRef.get())
            assertNotNull(errorRef.get())
            assertTrue(errorRef.get()!!.message!!.contains("Device ID mismatch"))
        }
    }

    @Test
    fun v7PeerStillConnectsWithoutPostTlsIdentity() {
        val serverSec = newDistinctSecurity()
        val v7PeerSec = newDistinctSecurity()

        val incomingLatch = CountDownLatch(1)
        val incomingName = AtomicReference<String>()
        val incomingVersion = AtomicReference<Int>()

        val server = DeskConnectServer(serverSec, "ServerTablet") { sslSocket, _, _, packet ->
            socketsToClose.add(sslSocket)
            incomingName.set(packet.body.optString("deviceName"))
            incomingVersion.set(packet.body.optInt("protocolVersion"))
            incomingLatch.countDown()
        }.also {
            assertTrue(it.start())
            serversToStop.add(it)
        }

        Socket(InetAddress.getLoopbackAddress(), server.boundPort).use { raw ->
            val v7PreTls = DeskConnectPacket.createFullIdentity(
                deviceId = v7PeerSec.deviceId,
                deviceName = "LegacyV7",
                deviceType = "phone",
                tcpPort = 1716
            ).apply {
                body.put("protocolVersion", 7)
            }
            raw.getOutputStream().write((v7PreTls.toJson() + "\n").toByteArray(StandardCharsets.UTF_8))
            raw.getOutputStream().flush()

            val ssl = v7PeerSec.convertToSslSocket(raw, clientMode = false)
            ssl.startHandshake()

            assertTrue("v7 peer handshake timed out", incomingLatch.await(10, TimeUnit.SECONDS))
            assertEquals("LegacyV7", incomingName.get())
            assertEquals(7, incomingVersion.get())
        }
    }

    private fun compareUnsigned(a: ByteArray, b: ByteArray): Int {
        val minLen = minOf(a.size, b.size)
        for (i in 0 until minLen) {
            val aByte = a[i].toInt() and 0xFF
            val bByte = b[i].toInt() and 0xFF
            if (aByte != bByte) return aByte - bByte
        }
        return a.size - b.size
    }
}

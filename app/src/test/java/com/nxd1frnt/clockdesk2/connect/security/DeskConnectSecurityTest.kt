package com.nxd1frnt.clockdesk2.connect.security

import android.content.Context
import androidx.preference.PreferenceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DeskConnectSecurityTest {
    private lateinit var context: Context

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        PreferenceManager.getDefaultSharedPreferences(context).edit().clear().commit()
    }

    private fun newSecurity(): DeskConnectSecurity = DeskConnectSecurity(context)

    @Test fun generatesValidDeviceIdAndPersistsIdentityAcrossInstances() {
        val first = newSecurity()

        assertTrue(first.deviceId.length >= 32)
        assertFalse(first.deviceId.startsWith("clockdesk_"))
        assertTrue(first.deviceId.all { it.isDigit() || it in 'a'..'f' })

        val second = newSecurity()
        assertEquals(first.deviceId, second.deviceId)
        assertEquals(first.keyPair.public, second.keyPair.public)
        assertEquals(first.keyPair.private, second.keyPair.private)
        assertEquals(first.certificate, second.certificate)
    }

    @Test fun regeneratesLegacyDeviceId() {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString("device_id", "clockdesk_legacy_device").commit()

        val security = newSecurity()
        assertFalse(security.deviceId.startsWith("clockdesk_"))
        assertTrue(security.deviceId.length >= 32)
    }

    @Test fun certificateIsSelfSignedCurrentlyValidAndBoundToDeviceId() {
        val security = newSecurity()
        val cert = security.certificate

        assertEquals(security.deviceId, cert.subjectX500Principal.name.let { name ->
            Regex("CN=([^,]+)").find(name)?.groupValues?.get(1)
        })
        cert.checkValidity() // throws if expired / not yet valid
        cert.verify(security.keyPair.public) // throws if not signed by own key
    }

    @Test fun fingerprintIsStableColonSeparatedSha256Hex() {
        val security = newSecurity()
        val fp = security.getCertificateFingerprint()

        assertTrue(fp.matches(Regex("([0-9a-f]{2}:){31}[0-9a-f]{2}")))
        assertEquals(fp, security.getCertificateFingerprint(security.certificate))
        assertEquals(fp, newSecurity().getCertificateFingerprint())
    }

    @Test fun regeneratesKeysWhenStoredCertificateIsCorrupt() {
        val security = newSecurity()
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        prefs.edit().putString("certificate", "%%%not-base64%%%").commit()

        val regenerated = newSecurity()
        // Identity is kept, but the certificate must be freshly issued and valid
        assertEquals(security.deviceId, regenerated.deviceId)
        assertNotEqualsCompat(security.certificate, regenerated.certificate)
        regenerated.certificate.checkValidity()
    }

    @Test fun pairingRoundTrip() {
        val security = newSecurity()
        val peer = newSecurity()

        assertFalse(security.isDevicePaired(peer.deviceId))
        assertTrue(security.getPairedDeviceIds().isEmpty())

        security.trustDevice(peer.deviceId, peer.certificate)
        assertTrue(security.isDevicePaired(peer.deviceId))
        assertEquals(setOf(peer.deviceId), security.getPairedDeviceIds())

        security.unpairDevice(peer.deviceId)
        assertFalse(security.isDevicePaired(peer.deviceId))
        assertTrue(security.getPairedDeviceIds().isEmpty())
    }

    /**
     * End-to-end TLS handshake between two DeskConnect identities over a real
     * loopback socket pair: each side must present its certificate to the peer,
     * and payload data must flow in both directions.
     */
    @Test fun tlsHandshakeExchangesPeerCertificatesAndCarriesData() {
        val alice = newSecurity()
        val bob = newSecurity()
        val executor: ExecutorService = Executors.newFixedThreadPool(2)
        try {
            ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress()).use { listener ->
                val serverReady = CountDownLatch(1)
                val serverFailure = AtomicReference<Exception>()
                val clientCertSeen = AtomicReference<X509Certificate>()
                val serverCertSeen = AtomicReference<X509Certificate>()

                executor.submit {
                    try {
                        val raw: Socket = listener.accept()
                        val ssl = alice.convertToSslSocket(raw, clientMode = false) {
                            clientCertSeen.set(it)
                        }
                        serverReady.countDown()
                        ssl.startHandshake()
                        // Echo one byte to prove server->client data flow
                        ssl.getOutputStream().write(ssl.getInputStream().read())
                        ssl.getInputStream().read() // wait for client's second write
                    } catch (e: Exception) {
                        serverFailure.set(e)
                        serverReady.countDown()
                    }
                }

                val clientRaw = Socket(java.net.InetAddress.getLoopbackAddress(), listener.localPort)
                clientRaw.use { raw ->
                    val clientSsl: SSLSocket = bob.convertToSslSocket(raw, clientMode = true) {
                        serverCertSeen.set(it)
                    }
                    clientSsl.soTimeout = 10000
                    clientSsl.startHandshake()

                    assertTrue("server thread failed: ${serverFailure.get()}",
                        serverReady.await(10, TimeUnit.SECONDS) && serverFailure.get() == null)

                    clientSsl.getOutputStream().write(42)
                    assertEquals(42, clientSsl.getInputStream().read()) // echoed back
                    clientSsl.getOutputStream().write(7)
                }

                // Each side must have received the other's actual certificate
                assertEquals(bob.certificate, clientCertSeen.get())
                assertEquals(alice.certificate, serverCertSeen.get())
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun assertNotEqualsCompat(a: Any, b: Any) {
        assertTrue("expected certificates to differ", a != b)
    }
}

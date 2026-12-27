package com.nxd1frnt.clockdesk2.connect.transport

import com.nxd1frnt.clockdesk2.connect.model.DeskConnectDevice
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectPacket
import com.nxd1frnt.clockdesk2.connect.security.DeskConnectSecurity
import com.nxd1frnt.clockdesk2.utils.Logger
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.cert.X509Certificate
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLSocket

class DeskConnectServer(
    private val security: DeskConnectSecurity,
    private val customDeviceName: String,
    private val onIncomingConnection: (SSLSocket, X509Certificate?, String, DeskConnectPacket) -> Unit
) {
    companion object {
        const val DEFAULT_PORT = 1716
        const val MAX_PORT = 1764
        private const val MAX_LINE_BYTES = 512 * 1024
    }

    private val isRunning = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var serverThread: Thread? = null
    private var incomingExecutor: ExecutorService? = null
    var boundPort: Int = DEFAULT_PORT
        private set

    fun start(): Boolean {
        if (isRunning.getAndSet(true)) return true

        var port = DEFAULT_PORT
        var bound = false
        while (port <= MAX_PORT && !bound) {
            try {
                serverSocket = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(port))
                }
                boundPort = port
                bound = true
                Logger.d("DeskConnectServer") { "TCP Server bound to port $boundPort" }
            } catch (e: Exception) {
                port++
            }
        }

        if (!bound) {
            Logger.e("DeskConnectServer") { "Failed to bind to any TCP port between $DEFAULT_PORT and $MAX_PORT" }
            isRunning.set(false)
            return false
        }

        incomingExecutor = Executors.newFixedThreadPool(4) { runnable ->
            Thread(runnable, "DeskConnect-Incoming")
        }
        serverThread = Thread {
            runServerLoop()
        }.apply {
            name = "DeskConnect-TCP-Server"
            start()
        }
        return true
    }

    fun stop() {
        if (!isRunning.getAndSet(false)) return
        try {
            serverSocket?.close()
        } catch (e: Exception) {
            // Ignored
        }
        serverSocket = null
        incomingExecutor?.shutdownNow()
        incomingExecutor = null
        serverThread?.interrupt()
        serverThread = null
        Logger.d("DeskConnectServer") { "TCP Server stopped" }
    }

    private fun runServerLoop() {
        val s = serverSocket ?: return
        while (isRunning.get() && !s.isClosed) {
            try {
                val clientSocket = s.accept()
                Logger.d("DeskConnectServer") { "Accepted incoming TCP socket from ${clientSocket.inetAddress}:${clientSocket.port}" }
                try {
                    incomingExecutor?.execute {
                        handleIncomingSocket(clientSocket)
                    } ?: run {
                        try { clientSocket.close() } catch (_: Exception) {}
                    }
                } catch (e: RejectedExecutionException) {
                    try { clientSocket.close() } catch (_: Exception) {}
                }
            } catch (e: Exception) {
                if (isRunning.get()) {
                    Logger.e("DeskConnectServer") { "Error accepting client: ${e.message}" }
                }
            }
        }
    }

    private fun readLineBounded(inputStream: InputStream): String {
        val baos = ByteArrayOutputStream()
        while (baos.size() < MAX_LINE_BYTES) {
            val b = inputStream.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) {
                baos.write(b)
            }
        }
        return baos.toString(StandardCharsets.UTF_8.name())
    }

    private fun exchangeEncryptedIdentity(
        sslSocket: SSLSocket,
        expectedDeviceId: String,
        expectedProtocolVersion: Int
    ): DeskConnectPacket {
        val myIdentity = DeskConnectPacket.createFullIdentity(
            deviceId = security.deviceId,
            deviceName = customDeviceName,
            deviceType = "tablet",
            tcpPort = null
        )
        val out = sslSocket.getOutputStream()
        out.write((myIdentity.toJson() + "\n").toByteArray(StandardCharsets.UTF_8))
        out.flush()

        val line = readLineBounded(sslSocket.getInputStream())
        if (line.isBlank()) {
            throw IllegalStateException("Received empty post-TLS identity line")
        }

        val encryptedIdentity = DeskConnectPacket.fromJson(line)
            ?: throw IllegalStateException("Invalid JSON in post-TLS identity packet: $line")
        if (encryptedIdentity.type != DeskConnectPacket.TYPE_IDENTITY) {
            throw IllegalStateException("Expected post-TLS identity packet, got ${encryptedIdentity.type}")
        }

        val actualDeviceId = encryptedIdentity.body.optString("deviceId", "")
        if (actualDeviceId != expectedDeviceId) {
            throw IllegalStateException(
                "Device ID mismatch in post-TLS identity: expected '$expectedDeviceId', got '$actualDeviceId'"
            )
        }

        val actualProtocolVersion = encryptedIdentity.body.optInt("protocolVersion", 0)
        if (actualProtocolVersion != expectedProtocolVersion) {
            throw IllegalStateException(
                "Protocol version mismatch in post-TLS identity: expected $expectedProtocolVersion, got $actualProtocolVersion"
            )
        }

        return encryptedIdentity
    }

    private fun handleIncomingSocket(plainSocket: Socket) {
        var sslSocket: SSLSocket? = null
        try {
            plainSocket.soTimeout = 10000

            // 1. Read unencrypted identity / connection packet
            val line = readLineBounded(plainSocket.getInputStream())
            if (line.isBlank()) {
                throw IllegalStateException("Received empty identity line")
            }

            val packet = DeskConnectPacket.fromJson(line) ?: throw IllegalStateException("Invalid JSON in identity packet: $line")
            if (packet.type != DeskConnectPacket.TYPE_IDENTITY) {
                throw IllegalStateException("Expected identity packet, got ${packet.type}")
            }

            val targetDeviceId = packet.body.optString("targetDeviceId", "")
            if (targetDeviceId.isNotEmpty() && targetDeviceId != security.deviceId) {
                throw IllegalStateException("Connection packet targetDeviceId '$targetDeviceId' does not match '${security.deviceId}'")
            }

            val remoteDeviceId = packet.body.optString("deviceId", "")
            if (remoteDeviceId.isEmpty() || remoteDeviceId == security.deviceId) {
                plainSocket.close()
                return
            }

            val remoteProtocolVersion = packet.body.optInt("protocolVersion", 7)
            Logger.d("DeskConnectServer") { "Received pre-TLS identity (v$remoteProtocolVersion) from '$remoteDeviceId', upgrading to SSL (as SSL Client)..." }

            SocketKeepAliveHelper.configureFastKeepAlive(plainSocket)

            // 2. Upgrade to SSL (In KDE Connect rules: TCP Server acts as SSL Client)
            var peerCert: X509Certificate? = null
            val upgradedSocket = security.convertToSslSocket(
                socket = plainSocket,
                clientMode = true,
                onPeerCertReceived = { cert -> peerCert = cert }
            )
            sslSocket = upgradedSocket

            upgradedSocket.startHandshake()

            val certs = upgradedSocket.session.peerCertificates
            if (!certs.isNullOrEmpty() && certs[0] is X509Certificate) {
                peerCert = certs[0] as X509Certificate
            }

            val identityPacket = if (remoteProtocolVersion >= DeskConnectPacket.PROTOCOL_VERSION) {
                exchangeEncryptedIdentity(upgradedSocket, remoteDeviceId, remoteProtocolVersion)
            } else {
                packet
            }

            upgradedSocket.soTimeout = 0 // Infinite timeout for active connection
            Logger.d("DeskConnectServer") { "SSL Handshake successful (as Client) with $remoteDeviceId" }

            onIncomingConnection(upgradedSocket, peerCert, remoteDeviceId, identityPacket)
        } catch (e: Exception) {
            Logger.e("DeskConnectServer") { "Failed incoming connection handshake from ${plainSocket.inetAddress}: ${e.message}" }
            try {
                sslSocket?.close()
            } catch (ignored: Exception) {}
            try {
                plainSocket.close()
            } catch (ignored: Exception) {}
        }
    }

    fun connectToDevice(
        device: DeskConnectDevice,
        onConnected: (SSLSocket, X509Certificate?, DeskConnectPacket?) -> Unit,
        onError: (Exception) -> Unit
    ) {
        Thread {
            var plainSocket: Socket? = null
            var sslSocket: SSLSocket? = null
            try {
                val targetAddress = device.ipAddress ?: throw IllegalArgumentException("Device IP address is null")
                val socket = Socket()
                plainSocket = socket
                socket.reuseAddress = true
                socket.connect(InetSocketAddress(targetAddress, device.tcpPort), 10000)
                socket.soTimeout = 10000

                val useProtocolV8 = device.protocolVersion >= DeskConnectPacket.PROTOCOL_VERSION

                // 1. Send unencrypted pre-TLS connection/identity line
                val preTlsPacket = if (useProtocolV8) {
                    DeskConnectPacket.createConnectionPacket(
                        deviceId = security.deviceId,
                        deviceName = customDeviceName,
                        targetDeviceId = device.deviceId,
                        targetProtocolVersion = device.protocolVersion
                    )
                } else {
                    DeskConnectPacket.createFullIdentity(
                        deviceId = security.deviceId,
                        deviceName = customDeviceName,
                        deviceType = "tablet",
                        tcpPort = boundPort
                    )
                }
                val json = preTlsPacket.toJson() + "\n"
                val out = socket.getOutputStream()
                out.write(json.toByteArray(StandardCharsets.UTF_8))
                out.flush()

                Logger.d("DeskConnectServer") { "Sent pre-TLS identity (v${device.protocolVersion}) to ${device.deviceId}, upgrading to SSL (as SSL Server)..." }

                SocketKeepAliveHelper.configureFastKeepAlive(socket)

                // 2. Upgrade to SSL (In KDE Connect rules: TCP Client acts as SSL Server)
                var peerCert: X509Certificate? = null
                val upgradedSocket = security.convertToSslSocket(
                    socket = socket,
                    clientMode = false,
                    onPeerCertReceived = { cert -> peerCert = cert }
                )
                sslSocket = upgradedSocket

                upgradedSocket.startHandshake()

                val certs = upgradedSocket.session.peerCertificates
                if (!certs.isNullOrEmpty() && certs[0] is X509Certificate) {
                    peerCert = certs[0] as X509Certificate
                }

                val encryptedIdentity = if (useProtocolV8) {
                    exchangeEncryptedIdentity(upgradedSocket, device.deviceId, device.protocolVersion)
                } else {
                    null
                }

                upgradedSocket.soTimeout = 0
                Logger.d("DeskConnectServer") { "SSL Handshake successful (as Server) with ${device.deviceId}" }

                onConnected(upgradedSocket, peerCert, encryptedIdentity)
            } catch (e: Exception) {
                Logger.e("DeskConnectServer") { "Failed outgoing connection to ${device.deviceId} at ${device.ipAddress}:${device.tcpPort}: ${e.message}" }
                try {
                    sslSocket?.close()
                } catch (ignored: Exception) {}
                try {
                    plainSocket?.close()
                } catch (ignored: Exception) {}
                onError(e)
            }
        }.start()
    }
}

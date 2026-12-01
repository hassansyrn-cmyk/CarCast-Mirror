package com.carcast.mirror.discovery

import android.content.Context
import com.carcast.mirror.core.CastDiscoveryProvider
import com.carcast.mirror.core.CastProtocol
import com.carcast.mirror.core.CastTarget
import com.carcast.mirror.core.ReceiverCapability
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

class SsdpDiscoveryProvider(private val context: Context) : CastDiscoveryProvider {
    override val protocol = CastProtocol.DLNA
    @Volatile private var running = false
    private var worker: Thread? = null

    override fun start(onTargets: (List<CastTarget>) -> Unit) {
        stop()
        running = true
        worker = Thread {
            val found = mutableListOf<CastTarget>()
            try {
                DatagramSocket().use { socket ->
                    socket.soTimeout = 1500
                    val request = (
                        "M-SEARCH * HTTP/1.1\r\n" +
                        "HOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\n" +
                        "MX: 1\r\n" +
                        "ST: urn:schemas-upnp-org:device:MediaRenderer:1\r\n\r\n"
                    ).toByteArray()
                    val targetAddr = InetAddress.getByName("239.255.255.250")
                    socket.send(DatagramPacket(request, request.size, targetAddr, 1900))
                    val deadline = System.currentTimeMillis() + 3500L
                    val buffer = ByteArray(8192)
                    while (running && System.currentTimeMillis() < deadline) {
                        val packet = DatagramPacket(buffer, buffer.size)
                        try {
                            socket.receive(packet)
                        } catch (_: SocketTimeoutException) {
                            continue
                        }
                        val text = packet.data.decodeToString(0, packet.length)
                        val location = text.lines().firstOrNull { it.startsWith("LOCATION:", true) }?.substringAfter(':')?.trim()
                        val serverName = text.lines().firstOrNull { it.startsWith("SERVER:", true) }?.substringAfter(':')?.trim()?.substringBefore('/')?.take(28)
                        if (location != null && found.none { it.details == location }) {
                            val label = if (!serverName.isNullOrBlank()) "$serverName (${packet.address.hostAddress})" else "${packet.address.hostAddress} media renderer"
                            found += CastTarget("dlna-${packet.address.hostAddress}", label, CastProtocol.DLNA, packet.address, 1900, setOf(ReceiverCapability.MEDIA_ONLY), details = location)
                            onTargets(found.toList())
                        }
                    }
                }
            } catch (_: Throwable) {
                // Multicast SSDP is best-effort and may be blocked on isolated networks.
            } finally {
                running = false
            }
        }.also { it.start() }
    }

    override fun stop() {
        running = false
        worker?.interrupt()
        worker = null
    }
}

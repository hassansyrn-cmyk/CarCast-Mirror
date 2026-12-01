package com.carcast.mirror.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.carcast.mirror.core.NativeReceiverRuntime
import java.net.Inet4Address
import java.net.InetAddress
import java.util.ArrayDeque

const val SERVICE_TYPE = "_carcast._tcp."

data class DiscoveredReceiver(
    val name: String,
    val host: InetAddress,
    val port: Int,
    val sessionId: String? = null,
    val capabilities: String = "",
    val protocol: String = "CarCast Native"
)

class DiscoveryManager(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val lock = Any()
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var listener: NsdManager.DiscoveryListener? = null

    fun start(onChanged: (List<DiscoveredReceiver>) -> Unit) {
        stop()
        val found = mutableListOf<DiscoveredReceiver>()
        onChanged(emptyList())

        fun resolveNext() {
            val next: NsdServiceInfo = synchronized(lock) {
                if (resolving || resolveQueue.isEmpty() || listener == null) return
                resolving = true
                resolveQueue.removeFirst()
            }
            @Suppress("DEPRECATION")
            runCatching {
                nsd.resolveService(next, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(service: NsdServiceInfo, errorCode: Int) {
                        synchronized(lock) { resolving = false }
                        resolveNext()
                    }
                    override fun onServiceResolved(service: NsdServiceInfo) {
                        try {
                            if (service.attributes["protocol"]?.toString(Charsets.UTF_8) == "native-webrtc-v1") {
                                val sessionId = service.attributes["session"]?.toString(Charsets.UTF_8)
                                if (sessionId == null || sessionId != NativeReceiverRuntime.currentSessionId) {
                                    val resolvedHost = extractHost(service)
                                    if (resolvedHost != null) {
                                        val capabilities = service.attributes["capabilities"]?.toString(Charsets.UTF_8).orEmpty()
                                        val item = DiscoveredReceiver(service.serviceName, resolvedHost, service.port, sessionId, capabilities)
                                        val snapshot = synchronized(found) {
                                            found.removeAll { it.name == item.name }
                                            found += item
                                            found.toList()
                                        }
                                        onChanged(snapshot)
                                    }
                                }
                            }
                        } finally {
                            synchronized(lock) { resolving = false }
                            resolveNext()
                        }
                    }
                })
            }.onFailure {
                synchronized(lock) { resolving = false }
                resolveNext()
            }
        }

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                synchronized(lock) { resolveQueue.addLast(info) }
                resolveNext()
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                val snapshot = synchronized(found) {
                    found.removeAll { it.name == info.serviceName }
                    found.toList()
                }
                onChanged(snapshot)
            }
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, errorCode: Int) {
                runCatching { nsd.stopServiceDiscovery(this) }
            }
            override fun onStopDiscoveryFailed(type: String, errorCode: Int) {}
        }

        synchronized(lock) {
            listener = discoveryListener
            resolveQueue.clear()
            resolving = false
        }
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener) }
    }

    fun stop() {
        val active = synchronized(lock) {
            val prev = listener
            listener = null
            resolveQueue.clear()
            resolving = false
            prev
        }
        active?.let { runCatching { nsd.stopServiceDiscovery(it) } }
    }

    private fun extractHost(service: NsdServiceInfo): InetAddress? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val addresses = service.hostAddresses
            return addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?: addresses.firstOrNull { !it.isLoopbackAddress }
        }
        @Suppress("DEPRECATION")
        return service.host?.takeIf { !it.isLoopbackAddress }
    }
}

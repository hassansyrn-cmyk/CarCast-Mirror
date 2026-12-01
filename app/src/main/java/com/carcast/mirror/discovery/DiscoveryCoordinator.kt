package com.carcast.mirror.discovery

import android.content.Context
import android.os.Handler
import android.os.Looper

class DiscoveryCoordinator(context: Context) {
    private val nsd = DiscoveryManager(context)
    private val ssdp = SsdpDiscoveryProvider(context)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var nativeItems: List<DiscoveredReceiver> = emptyList()
    private var dlnaItems: List<DiscoveredReceiver> = emptyList()

    fun start(onChanged: (List<DiscoveredReceiver>) -> Unit) {
        stop()
        synchronized(lock) {
            nativeItems = emptyList()
            dlnaItems = emptyList()
        }
        publish(onChanged)
        nsd.start { native ->
            synchronized(lock) {
                nativeItems = native.map { it.copy(protocol = "CarCast Native") }
            }
            publish(onChanged)
        }
        ssdp.start { media ->
            synchronized(lock) {
                dlnaItems = media.mapNotNull { target ->
                    target.host?.let { host ->
                        DiscoveredReceiver(
                            name = target.name,
                            host = host,
                            port = target.port ?: 1900,
                            sessionId = null,
                            capabilities = "media-only",
                            protocol = "DLNA"
                        )
                    }
                }.distinctBy { it.host.hostAddress }
            }
            publish(onChanged)
        }
    }

    private fun publish(onChanged: (List<DiscoveredReceiver>) -> Unit) {
        val merged = synchronized(lock) { nativeItems + dlnaItems }
        mainHandler.post { onChanged(merged) }
    }

    fun stop() {
        nsd.stop()
        ssdp.stop()
    }
}

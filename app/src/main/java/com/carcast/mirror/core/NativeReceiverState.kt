package com.carcast.mirror.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

/** Stable, user-facing identity; never derived from hardware identifiers. */
object ReceiverIdentityStore {
    private const val PREFS = "carcast_receiver_identity"
    private const val KEY_NAME = "friendly_name"

    fun name(context: Context): String = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(KEY_NAME, "CarCast Receiver") ?: "CarCast Receiver"

    fun setName(context: Context, value: String): String {
        val safe = value.trim().take(40).ifBlank { "CarCast Receiver" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_NAME, safe).apply()
        return safe
    }
}

/** Encodes and parses temporary local pairing links/QRs without cloud dependencies. */
object ReceiverPairingLink {
    data class ParsedTarget(
        val host: String,
        val port: Int,
        val sas: String,
        val name: String = "CarCast Receiver"
    )

    private val ipv4Regex = Regex("^(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")
    private val hostNameRegex = Regex("^[a-zA-Z0-9](?:[a-zA-Z0-9.-]{0,61}[a-zA-Z0-9])?$")

    fun isValidHost(host: String): Boolean {
        val trimmed = host.trim()
        return ipv4Regex.matches(trimmed) || hostNameRegex.matches(trimmed)
    }

    fun isValidPort(port: Int): Boolean = port in 1..65535

    fun encode(host: String, port: Int, sas: String, name: String = "CarCast Receiver"): String {
        val cleanHost = host.trim()
        val cleanSas = sas.filter(Char::isDigit).take(6)
        val encodedName = URLEncoder.encode(name.trim().ifBlank { "CarCast Receiver" }.take(40), "UTF-8")
        return "carcast://pair?host=$cleanHost&port=$port&sas=$cleanSas&name=$encodedName"
    }

    fun decode(raw: String): ParsedTarget? {
        val text = raw.trim()
        if (!text.startsWith("carcast://pair", ignoreCase = true)) return null
        val query = text.substringAfter('?', "")
        if (query.isBlank()) return null
        val params = query.split('&').mapNotNull { part ->
            val key = part.substringBefore('=', "").trim().lowercase()
            val value = runCatching { URLDecoder.decode(part.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
            if (key.isNotEmpty()) key to value else null
        }.toMap()
        val host = params["host"]?.trim().orEmpty()
        val port = params["port"]?.trim()?.toIntOrNull() ?: return null
        val sas = params["sas"].orEmpty().filter(Char::isDigit)
        val name = params["name"]?.trim()?.take(40)?.ifBlank { "CarCast Receiver" } ?: "CarCast Receiver"
        if (!isValidHost(host) || !isValidPort(port) || sas.length != 6) return null
        return ParsedTarget(host = host, port = port, sas = sas, name = name)
    }
}

/** Resolves a reachable LAN or mobile-hotspot IPv4 address on the local device. */
object LanNetworkAddress {
    fun resolveIpv4OrNull(context: Context): String? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let(cm::getNetworkCapabilities)
        if (caps != null && (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_USB)
            )
        ) {
            val linkIpv4 = cm.getLinkProperties(activeNetwork)?.linkAddresses
                ?.mapNotNull { link ->
                    val addr = link.address
                    addr.hostAddress?.takeIf { addr is Inet4Address && !addr.isLoopbackAddress }
                }
                ?.firstOrNull()
            if (linkIpv4 != null) return linkIpv4
        }
        // Fallback for phone Wi-Fi hotspot / USB tethering interfaces (ap0, wlan0, wlan1, swlan0, rndis0)
        val interfaces = runCatching { Collections.list(NetworkInterface.getNetworkInterfaces()) }.getOrDefault(emptyList())
        val candidates = interfaces
            .filter { runCatching { it.isUp && !it.isLoopback && !it.name.startsWith("rmnet") && !it.name.startsWith("tun") && !it.name.startsWith("dummy") }.getOrDefault(false) }
            .sortedBy { iface ->
                val n = iface.name.lowercase()
                when {
                    n.startsWith("ap") || n.startsWith("swlan") || n.contains("wlan") -> 0
                    n.startsWith("eth") || n.startsWith("rndis") || n.startsWith("usb") -> 1
                    else -> 2
                }
            }
        for (iface in candidates) {
            val addr = Collections.list(iface.inetAddresses).firstOrNull {
                it is Inet4Address && !it.isLoopbackAddress && (it.isSiteLocalAddress || it.hostAddress?.startsWith("192.168.") == true || it.hostAddress?.startsWith("10.") == true || it.hostAddress?.startsWith("172.") == true)
            }
            if (addr?.hostAddress != null) return addr.hostAddress
        }
        return null
    }
}

data class NativeReceiverMetrics(
    val discoveryState: String = "Stopped",
    val localAddress: String? = null,
    val signalingState: String = "Idle",
    val webRtcState: String = "Idle",
    val iceState: String = "Idle",
    val videoCodec: String? = null,
    val resolution: String? = null,
    val fps: Double? = null,
    val bitrateKbps: Int? = null,
    val audioTrackStatus: String = "Missing",
    val audioCodec: String? = null,
    val rttMs: Long? = null,
    val packetsLost: Long? = null,
    val jitterMs: Double? = null,
    val lastDisconnectReason: String? = null,
    val lastException: String? = null
)

object NativeReceiverRuntime {
    @Volatile var enabled = false
    @Volatile var friendlyName = "CarCast Receiver"
    @Volatile var currentSessionId: String? = null
    @Volatile var pendingSender: String? = null
    @Volatile var pendingSas: String? = null
    @Volatile var activeSender: String? = null
    @Volatile var approved = false
    private val decision = AtomicReference<Boolean?>(null)
    private var latch: CountDownLatch? = null

    @Synchronized fun beginApproval(sender: String, sas: String) {
        pendingSender = sender
        pendingSas = sas
        approved = false
        decision.set(null)
        latch = CountDownLatch(1)
    }

    @Synchronized fun decide(allow: Boolean) {
        decision.set(allow)
        approved = allow
        latch?.countDown()
    }

    fun awaitDecision(timeoutMs: Long): Boolean =
        latch?.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) == true && decision.get() == true

    @Synchronized fun clearApproval() {
        pendingSender = null
        pendingSas = null
        approved = false
        decision.set(null)
        latch = null
    }

    fun reset() {
        enabled = false
        friendlyName = "CarCast Receiver"
        currentSessionId = null
        activeSender = null
        clearApproval()
    }
}

fun defaultReceiverName(): String = if (Build.MODEL.isNullOrBlank()) "CarCast Receiver" else "CarCast Receiver"

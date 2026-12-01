package com.carcast.mirror.service

import android.app.Service
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.carcast.mirror.core.*
import com.carcast.mirror.discovery.SERVICE_TYPE
import org.json.JSONObject
import org.webrtc.*
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

/** Native receiver control plane. TLS/SAS handles signaling approval; WebRTC carries media. */
class NativeReceiverWebRtcService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)
    private val statsHandler = Handler(Looper.getMainLooper())
    private var server: SSLServerSocket? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var peer: PeerConnection? = null
    private var factory: PeerConnectionFactory? = null
    private var socket: SSLSocket? = null
    private var channel: TlsFramedChannel? = null
    private val queuedCandidates = mutableListOf<IceCandidate>()
    @Volatile private var remoteDescriptionSet = false
    private var previousVideoBytes = 0L
    private var previousStatsMs = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_APPROVE -> { approve(); return START_NOT_STICKY }
            ACTION_DECLINE -> { decline(); return START_NOT_STICKY }
            ACTION_SET_MUTE -> {
                val muted = intent.getBooleanExtra(EXTRA_MUTED, false)
                NativeReceiverRenderer.setAudioMuted(muted)
                AppState.receiver { it.copy(audioMuted = muted) }
                return START_NOT_STICKY
            }
            ACTION_SET_ASPECT_FILL -> {
                val fill = intent.getBooleanExtra(EXTRA_ASPECT_FILL, false)
                NativeReceiverRenderer.setAspectFill(fill)
                AppState.receiver { it.copy(aspectFill = fill) }
                return START_NOT_STICKY
            }
            ACTION_REFRESH_NAME -> {
                val updated = ReceiverIdentityStore.name(this)
                NativeReceiverRuntime.friendlyName = updated
                AppState.receiver { it.copy(friendlyName = updated) }
                return START_NOT_STICKY
            }
        }
        if (running.compareAndSet(false, true)) startReceiver()
        return START_NOT_STICKY
    }

    private fun startReceiver() {
        NativeReceiverRuntime.enabled = true
        NativeReceiverRuntime.friendlyName = ReceiverIdentityStore.name(this)
        val lanIp = LanNetworkAddress.resolveIpv4OrNull(this)
        AppState.receiver {
            it.copy(
                active = true,
                status = "Starting",
                pairingCode = null,
                expiresAtMs = 0,
                localAddress = lanIp,
                friendlyName = NativeReceiverRuntime.friendlyName,
                pendingSender = null,
                pendingSas = null,
                audioMuted = false,
                aspectFill = false
            )
        }
        AppState.nativeReceiver { it.copy(discoveryState = "Starting", localAddress = lanIp, signalingState = "Listening", lastException = null, lastDisconnectReason = null) }
        executor.execute {
            runCatching {
                val identity = TlsIdentity.serverIdentity()
                prepareWebRtcPeer()
                server = TlsIdentity.serverSocket(identity).apply { soTimeout = 1000 }
                val resolvedIp = LanNetworkAddress.resolveIpv4OrNull(this)
                publish(identity.sas, resolvedIp)
                AppState.nativeReceiver { it.copy(discoveryState = "Advertising", localAddress = resolvedIp, signalingState = "Listening") }
                while (running.get()) {
                    val accepted = try { server?.accept() as? SSLSocket } catch (_: SocketTimeoutException) { null } ?: continue
                    if (NativeReceiverRuntime.activeSender != null || NativeReceiverRuntime.pendingSender != null) {
                        runCatching { accepted.close() }
                        AppState.nativeReceiver { it.copy(lastDisconnectReason = "Receiver is currently in use") }
                        continue
                    }
                    handleConnection(accepted, identity.sas)
                }
            }.onFailure { error ->
                running.set(false)
                runCatching { server?.close() }
                server = null
                AppState.receiver { it.copy(active = false, status = "Failed", pairingCode = null, expiresAtMs = 0) }
                AppState.nativeReceiver { it.copy(signalingState = "Failed", lastException = "${error::class.java.simpleName}: ${error.message ?: "unknown receiver startup error"}") }
            }
        }
    }

    private fun publish(sas: String, localIp: String?) {
        val sessionId = UUID.randomUUID().toString()
        NativeReceiverRuntime.currentSessionId = sessionId
        val nsd = getSystemService(NSD_SERVICE) as NsdManager
        val boundPort = server!!.localPort
        val info = NsdServiceInfo().apply {
            serviceName = NativeReceiverRuntime.friendlyName
            serviceType = SERVICE_TYPE
            port = boundPort
            setAttribute("protocol", "native-webrtc-v1")
            setAttribute("capabilities", "webrtc,avc,opus")
            setAttribute("session", sessionId)
        }
        registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) { AppState.receiver { it.copy(port = boundPort) } }
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) { AppState.nativeReceiver { it.copy(discoveryState = "QR / IP only (mDNS unavailable)") } }
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
        }
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration) }
            .onFailure { AppState.nativeReceiver { it.copy(discoveryState = "QR / IP only (mDNS unavailable)") } }
        AppState.receiver {
            it.copy(
                status = "Ready to receive",
                pairingCode = sas,
                expiresAtMs = Long.MAX_VALUE,
                port = boundPort,
                localAddress = localIp ?: LanNetworkAddress.resolveIpv4OrNull(this)
            )
        }
    }

    private fun handleConnection(accepted: SSLSocket, sas: String) {
        socket = accepted
        try {
            accepted.soTimeout = 1_000
            accepted.startHandshake()
            val input = DataInputStream(BufferedInputStream(accepted.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(accepted.getOutputStream()))
            channel = TlsFramedChannel(input, output)
            val hello = readUntilFrame(FrameTypes.NATIVE_HELLO) ?: run {
                closeConnection("Connection closed before hello")
                return
            }
            val sender = JSONObject(hello.toString(Charsets.UTF_8)).optString("senderName", "CarCast phone").take(40)
            prepareWebRtcPeer()
            NativeReceiverRuntime.beginApproval(sender, sas)
            AppState.receiver { it.copy(status = "Approval required", pendingSender = sender, pendingSas = sas) }
            AppState.nativeReceiver { it.copy(signalingState = "Approval required") }
            if (!NativeReceiverRuntime.awaitDecision(60_000)) {
                val reason = if (NativeReceiverRuntime.approved) "Receiver cancelled" else "Receiver declined or approval timed out"
                runCatching { channel?.write(FrameTypes.NATIVE_DECLINED, JSONObject().put("reason", reason).toString().toByteArray()) }
                closeConnection(reason)
                if (running.get()) AppState.receiver { it.copy(status = "Ready to receive", pendingSender = null, pendingSas = null) }
                return
            }
            channel?.write(FrameTypes.NATIVE_APPROVED, JSONObject().put("receiverName", NativeReceiverRuntime.friendlyName).toString().toByteArray())
            NativeReceiverRuntime.activeSender = sender
            AppState.receiver { it.copy(status = "Connecting", pendingSender = null, pendingSas = null) }
            AppState.nativeReceiver { it.copy(signalingState = "Approved", webRtcState = "Connecting") }
            receiveWebRtc(sender)
        } catch (error: Throwable) {
            closeConnection(error.message ?: "Connection failed")
            if (running.get()) AppState.receiver { it.copy(status = "Ready to receive", pendingSender = null, pendingSas = null) }
        }
    }

    private fun prepareWebRtcPeer() {
        val sharedContext = NativeReceiverRenderer.sharedEglContext()
        if (factory == null) {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(this).setEnableInternalTracer(false).createInitializationOptions())
            factory = PeerConnectionFactory.builder()
                .setVideoDecoderFactory(DefaultVideoDecoderFactory(sharedContext))
                .setVideoEncoderFactory(DefaultVideoEncoderFactory(sharedContext, true, true))
                .createPeerConnectionFactory()
        }
        if (peer == null) {
            remoteDescriptionSet = false
            synchronized(queuedCandidates) { queuedCandidates.clear() }
            peer = factory!!.createPeerConnection(emptyList(), observer()) ?: error("Native receiver PeerConnection unavailable")
        }
    }

    private fun receiveWebRtc(sender: String) {
        try {
            previousVideoBytes = 0L
            previousStatsMs = 0L
            pollReceiverStats()
            while (running.get() && NativeReceiverRuntime.activeSender == sender) {
                val frame = readUntilFrame(FrameTypes.NATIVE_SIGNAL) ?: break
                handleSignal(JSONObject(frame.toString(Charsets.UTF_8)))
            }
        } catch (error: Throwable) {
            AppState.nativeReceiver { it.copy(lastException = error.message, lastDisconnectReason = "Signaling closed") }
        } finally {
            closePeer()
            runCatching { socket?.close() }
            socket = null
            channel = null
            NativeReceiverRuntime.activeSender = null
            NativeReceiverRuntime.clearApproval()
            if (running.get()) {
                val refreshedIp = LanNetworkAddress.resolveIpv4OrNull(this)
                AppState.receiver { it.copy(status = "Ready to receive", localAddress = refreshedIp ?: it.localAddress, pendingSender = null, pendingSas = null) }
                AppState.nativeReceiver { it.copy(signalingState = "Listening", webRtcState = "Idle", iceState = "Idle", resolution = null, fps = null, bitrateKbps = null, audioTrackStatus = "Missing") }
            }
        }
    }

    private fun handleSignal(json: JSONObject) {
        val activePeer = peer ?: return
        when (json.optString("type")) {
            "offer" -> {
                val description = SessionDescription(SessionDescription.Type.OFFER, json.getString("sdp"))
                activePeer.setRemoteDescription(object : SdpObserverAdapter() {
                    override fun onSetSuccess() {
                        remoteDescriptionSet = true
                        synchronized(queuedCandidates) {
                            queuedCandidates.forEach(activePeer::addIceCandidate)
                            queuedCandidates.clear()
                        }
                        activePeer.createAnswer(object : SdpObserverAdapter() {
                            override fun onCreateSuccess(desc: SessionDescription?) {
                                if (desc == null) return
                                activePeer.setLocalDescription(object : SdpObserverAdapter() {
                                    override fun onSetSuccess() {
                                        sendSignal(JSONObject().put("type", "answer").put("sdp", desc.description))
                                    }
                                }, desc)
                            }
                        }, MediaConstraints())
                    }
                }, description)
            }
            "candidate" -> {
                val candidate = IceCandidate(json.optString("sdpMid"), json.optInt("sdpMLineIndex"), json.getString("candidate"))
                if (remoteDescriptionSet) activePeer.addIceCandidate(candidate)
                else synchronized(queuedCandidates) { queuedCandidates += candidate }
            }
        }
    }

    private fun observer() = object : PeerConnection.Observer {
        override fun onIceCandidate(candidate: IceCandidate) {
            sendSignal(JSONObject().put("type", "candidate").put("candidate", candidate.sdp).put("sdpMid", candidate.sdpMid).put("sdpMLineIndex", candidate.sdpMLineIndex))
        }
        override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
            AppState.nativeReceiver { it.copy(webRtcState = state.name) }
            if (state == PeerConnection.PeerConnectionState.CONNECTED) {
                AppState.receiver { it.copy(status = "Connected") }
            } else if (state == PeerConnection.PeerConnectionState.FAILED) {
                AppState.nativeReceiver { it.copy(lastDisconnectReason = "WebRTC connection failed") }
                runCatching { socket?.close() }
            }
        }
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            AppState.nativeReceiver { it.copy(iceState = state.name) }
        }
        override fun onTrack(transceiver: RtpTransceiver) {
            when (val track = transceiver.receiver.track()) {
                is VideoTrack -> {
                    NativeReceiverRenderer.setTrack(track)
                    AppState.nativeReceiver { it.copy(videoCodec = it.videoCodec ?: "WebRTC video", signalingState = "Media received") }
                }
                is AudioTrack -> {
                    NativeReceiverRenderer.setAudioTrack(track)
                    AppState.nativeReceiver { it.copy(audioTrackStatus = "Connected", audioCodec = "Opus") }
                }
            }
        }
        override fun onSignalingChange(state: PeerConnection.SignalingState) { AppState.nativeReceiver { it.copy(signalingState = state.name) } }
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
        override fun onAddStream(stream: MediaStream) {}
        override fun onRemoveStream(stream: MediaStream) {}
        override fun onDataChannel(channel: DataChannel) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(receiver: RtpReceiver, mediaStreams: Array<out MediaStream>) {}
    }

    private fun pollReceiverStats() {
        val activePeer = peer ?: return
        if (!running.get() || NativeReceiverRuntime.activeSender == null) return
        activePeer.getStats { report ->
            var videoBytes = 0L
            var width: Int? = null
            var height: Int? = null
            var fps: Double? = null
            var packetsLost: Long? = null
            var jitterSeconds: Double? = null
            var rttSeconds: Double? = null
            var videoCodec: String? = null
            var audioCodec: String? = null

            report.statsMap.values.forEach { stat ->
                val m = stat.members
                when (stat.type) {
                    "inbound-rtp" -> {
                        if (m["kind"] == "video" || m["mediaType"] == "video") {
                            videoBytes += (m["bytesReceived"] as? Number)?.toLong() ?: 0L
                            width = (m["frameWidth"] as? Number)?.toInt() ?: width
                            height = (m["frameHeight"] as? Number)?.toInt() ?: height
                            fps = (m["framesPerSecond"] as? Number)?.toDouble() ?: fps
                            packetsLost = (m["packetsLost"] as? Number)?.toLong() ?: packetsLost
                            jitterSeconds = (m["jitter"] as? Number)?.toDouble() ?: jitterSeconds
                        }
                    }
                    "candidate-pair" -> {
                        if (m["state"] == "succeeded" && (m["nominated"] == true || m["selected"] == true)) {
                            rttSeconds = (m["currentRoundTripTime"] as? Number)?.toDouble() ?: rttSeconds
                        }
                    }
                    "codec" -> {
                        val mime = m["mimeType"]?.toString()
                        if (mime?.startsWith("video/", ignoreCase = true) == true) videoCodec = mime
                        else if (mime?.startsWith("audio/", ignoreCase = true) == true) audioCodec = mime
                    }
                }
            }
            val now = System.currentTimeMillis()
            val elapsed = (now - previousStatsMs).coerceAtLeast(1L)
            val bitrateKbps = if (previousStatsMs > 0L && videoBytes >= previousVideoBytes) {
                (((videoBytes - previousVideoBytes) * 8L) / elapsed).toInt()
            } else null
            previousVideoBytes = videoBytes
            previousStatsMs = now

            val w = width
            val h = height
            AppState.nativeReceiver {
                it.copy(
                    videoCodec = videoCodec ?: it.videoCodec,
                    audioCodec = audioCodec ?: it.audioCodec,
                    resolution = if (w != null && h != null && w > 0 && h > 0) "${w}×${h}" else it.resolution,
                    fps = fps ?: it.fps,
                    bitrateKbps = bitrateKbps ?: it.bitrateKbps,
                    rttMs = rttSeconds?.let { s -> (s * 1000).toLong() } ?: it.rttMs,
                    packetsLost = packetsLost ?: it.packetsLost,
                    jitterMs = jitterSeconds?.let { s -> s * 1000.0 } ?: it.jitterMs
                )
            }
            if (running.get() && NativeReceiverRuntime.activeSender != null) {
                statsHandler.postDelayed({ pollReceiverStats() }, 2000L)
            }
        }
    }

    private fun sendSignal(json: JSONObject) {
        runCatching { channel?.write(FrameTypes.NATIVE_SIGNAL, json.toString().toByteArray()) }
            .onFailure { error -> AppState.nativeReceiver { it.copy(lastException = error.message) } }
    }

    private fun readUntilFrame(expected: Int): ByteArray? {
        while (running.get()) {
            val frame = try { channel?.read() } catch (_: SocketTimeoutException) { continue } ?: return null
            if (frame.type == expected) return frame.payload
            if (frame.type == FrameTypes.CLOSE) return null
        }
        return null
    }

    fun approve() { NativeReceiverRuntime.decide(true) }
    fun decline() { NativeReceiverRuntime.decide(false) }

    private fun closeConnection(reason: String) {
        AppState.nativeReceiver { it.copy(lastDisconnectReason = reason) }
        runCatching { socket?.close() }
        socket = null
        channel = null
        closePeer()
        NativeReceiverRuntime.clearApproval()
    }

    private fun closePeer() {
        statsHandler.removeCallbacksAndMessages(null)
        remoteDescriptionSet = false
        synchronized(queuedCandidates) { queuedCandidates.clear() }
        NativeReceiverRenderer.clearTrack()
        runCatching { peer?.close() }
        runCatching { peer?.dispose() }
        peer = null
        runCatching { factory?.dispose() }
        factory = null
    }

    override fun onDestroy() {
        running.set(false)
        statsHandler.removeCallbacksAndMessages(null)
        NativeReceiverRuntime.reset()
        closeConnection("Receiver stopped")
        NativeReceiverRenderer.releaseAll()
        val nsd = getSystemService(NSD_SERVICE) as NsdManager
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
        runCatching { server?.close() }
        server = null
        executor.shutdownNow()
        AppState.receiver {
            it.copy(
                active = false,
                status = "Stopped",
                pairingCode = null,
                expiresAtMs = 0,
                localAddress = null,
                pendingSender = null,
                pendingSas = null,
                audioMuted = false,
                aspectFill = false
            )
        }
        AppState.nativeReceiver { NativeReceiverMetrics() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.carcast.mirror.native_receiver.STOP"
        const val ACTION_APPROVE = "com.carcast.mirror.native_receiver.APPROVE"
        const val ACTION_DECLINE = "com.carcast.mirror.native_receiver.DECLINE"
        const val ACTION_SET_MUTE = "com.carcast.mirror.native_receiver.SET_MUTE"
        const val ACTION_SET_ASPECT_FILL = "com.carcast.mirror.native_receiver.SET_ASPECT_FILL"
        const val ACTION_REFRESH_NAME = "com.carcast.mirror.native_receiver.REFRESH_NAME"
        const val EXTRA_MUTED = "muted"
        const val EXTRA_ASPECT_FILL = "aspectFill"
    }
}

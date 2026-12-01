package com.carcast.mirror.service

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.carcast.mirror.core.*
import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class BrowserReceiverService : Service() {
    private val executor = Executors.newCachedThreadPool()
    private val starting = AtomicBoolean(false)
    private val captureStartClaimed = AtomicBoolean(false)
    private var browserSessionId: String = ""
    private var intentionalStop = false
    private var http: ServerSocket? = null
    private var signal: SignalServer? = null
    private var session: BrowserWebRtcSession? = null
    private var token = ""
    private var policy: BrowserSessionPolicy? = null
    private var requestedQuality = BrowserQualityMode.AUTO
    private var requestedAudio = true
    private var lanAddress = ""
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        requestedAudio = AppState.audio.value.enabled
        AppState.resetBrowserReceiverState()
        DebugDiagnostics.beginSession()
        browserSessionId = java.util.UUID.randomUUID().toString()
        ProjectionLifecycle.begin(browserSessionId)
        AppState.browser { it.copy(sessionId = browserSessionId) }
        registerNetworkCallback()
        DebugDiagnostics.stage("BROWSER_SESSION_CREATED:$browserSessionId")
        DebugDiagnostics.stage(STAGE_FOREGROUND_SERVICE_CREATED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                intentionalStop = true
                captureStartClaimed.set(false)
                session?.stop()
                session = null
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REJECT -> { signal?.reject(); return START_NOT_STICKY }
            ACTION_SET_QUALITY -> {
                runCatching {
                    requestedQuality = BrowserQualityMode.valueOf(intent.getStringExtra(EXTRA_QUALITY) ?: BrowserQualityMode.AUTO.name)
                    session?.setQuality(requestedQuality)
                }
                return START_NOT_STICKY
            }
            ACTION_SET_AUDIO -> {
                requestedAudio = intent.getBooleanExtra(EXTRA_AUDIO, true)
                session?.setAudioEnabled(requestedAudio)
                return START_NOT_STICKY
            }
        }
        if (intent?.hasExtra("projectionResult") == true) {
            ProjectionLifecycle.approveCommand()
            val data = IntentCompat.getParcelableExtra(intent, "projectionData", Intent::class.java)
            if (data != null) signal?.approve(intent.getIntExtra("projectionResult", -1), data, intent.getStringExtra(EXTRA_SESSION_ID) ?: browserSessionId)
        }
        if (starting.compareAndSet(false, true)) {
            AppState.browser { it.copy(status = BrowserStatus.STARTING, error = null) }
            executor.execute { startServers() }
        }
        return START_NOT_STICKY
    }

    private fun reservePort(): Int = ServerSocket(0).use { it.localPort }

    private fun startServers() {
        runCatching {
            policy = BrowserSessionPolicy(ttlMs = 900_000L)
            token = policy!!.token
            http = ServerSocket(0)
            AppState.browser { it.copy(status = BrowserStatus.STARTING, error = null) }
            var lastFailure: Throwable? = null
            repeat(3) {
                if (signal != null) return@repeat
                val port = reservePort()
                val latch = CountDownLatch(1)
                val startupError = AtomicReference<Throwable?>(null)
                val candidate = SignalServer(port, latch, startupError)
                try {
                    candidate.start()
                    if (!latch.await(5, TimeUnit.SECONDS)) throw IllegalStateException("WebSocket signaling server startup timed out")
                    startupError.get()?.let { throw it }
                    require(candidate.getPort() > 0) { "WebSocket signaling server has no bound port" }
                    signal = candidate
                } catch (failure: Throwable) {
                    lastFailure = failure
                    runCatching { candidate.stop(1000) }
                }
            }
            if (signal == null) throw IllegalStateException("WebSocket signaling server failed to bind", lastFailure)
            val address = reachableLanAddress()
            lanAddress = address
            require(http!!.isBound && !http!!.isClosed) { "HTTP server failed to bind" }
            BrowserReceiverState.start(address, http!!.localPort, signal!!.getPort(), token)
            AppState.browser { it.copy(status = BrowserStatus.WAITING_FOR_BROWSER, address = address, httpPort = http!!.localPort, signalPort = signal!!.getPort(), error = null) }
            while (!Thread.currentThread().isInterrupted) {
                http!!.accept().use { client ->
                    client.soTimeout = 3000
                    val requestLine = runCatching { BufferedReader(InputStreamReader(client.getInputStream())).readLine() }.getOrNull().orEmpty()
                    val path = requestLine.split(' ').getOrNull(1)?.substringBefore('?') ?: "/"
                    when {
                        path.equals("/favicon.ico", ignoreCase = true) -> {
                            client.getOutputStream().bufferedWriter().use { out ->
                                out.write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n")
                                out.flush()
                            }
                        }
                        path.equals("/compat", ignoreCase = true) -> {
                            val body = compatPage()
                            val bytes = body.toByteArray()
                            client.getOutputStream().bufferedWriter().use { out ->
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n$body")
                                out.flush()
                            }
                        }
                        else -> {
                            policy?.renewIfWaiting()
                            val body = page()
                            val bytes = body.toByteArray()
                            client.getOutputStream().bufferedWriter().use { out ->
                                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n$body")
                                out.flush()
                            }
                        }
                    }
                }
            }
        }.onFailure { ex ->
            if (!intentionalStop) {
                AppState.failBrowserReceiver(ex.message ?: "Browser Receiver failed to start")
            }
            starting.set(false)
            stopSelf()
        }
    }

    private inner class SignalServer(port: Int, private val ready: CountDownLatch, private val startupError: AtomicReference<Throwable?>) : WebSocketServer(InetSocketAddress(port)) {
        private var approved = false
        private var browser: WebSocket? = null

        override fun onStart() { ready.countDown() }
        override fun onError(conn: WebSocket?, ex: Exception) {
            startupError.compareAndSet(null, ex)
            if (conn == null && !intentionalStop) {
                AppState.browser { it.copy(status = BrowserStatus.FAILED, error = ex.message ?: "WebSocket signaling server failed") }
            }
        }
        override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
            val query = handshake.resourceDescriptor.substringAfter("?", "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
            policy?.renewIfWaiting()
            val clientHost = conn.remoteSocketAddress?.address?.hostAddress ?: conn.remoteSocketAddress.toString()
            if (query["token"] != token || approved || policy?.authorize(clientHost) != true) {
                conn.close(1008, "invalid or expired session")
                return
            }
            browser?.takeIf { it != conn }?.let { runCatching { it.close(1000, "replaced by newer browser connection") } }
            browser = conn
            DebugDiagnostics.stage(STAGE_BROWSER_CONNECTED)
            DebugDiagnostics.stage(STAGE_BROWSER_APPROVAL_REQUIRED)
            AppState.browser { it.copy(status = BrowserStatus.APPROVAL_REQUIRED, remoteAddress = clientHost, sessionStartedAtMs = System.currentTimeMillis()) }
            conn.send(JSONObject().put("type", "approval-required").toString())
        }
        override fun onMessage(conn: WebSocket, message: String) {
            runCatching {
                val json = JSONObject(message)
                when (json.optString("type")) {
                    "browser-info" -> {
                        val ua = json.optString("userAgent")
                        AppState.browser { it.copy(browserUserAgent = ua) }
                        AppState.diagnostics { it.copy(browserUserAgent = ua) }
                    }
                    "answer", "candidate" -> session?.handle(json)
                }
            }.onFailure {
                DebugDiagnostics.error("SIGNALING_MESSAGE", it)
                runCatching { conn.close(1011, "bad signaling") }
            }
        }
        fun approve(resultCode: Int, data: Intent, sessionId: String) {
            if (ProjectionLifecycle.snapshot().contains("startCapture=1")) ProjectionLifecycle.duplicate("approval")
            val conn = browser ?: run { AppState.failBrowserReceiver("SIGNALING LOST DURING APPROVAL"); return }
            if (sessionId != browserSessionId || !captureStartClaimed.compareAndSet(false, true)) {
                DebugDiagnostics.error("DUPLICATE_MEDIA_PROJECTION_USE_PREVENTED", IllegalStateException("Duplicate approval ignored for session $browserSessionId"))
                conn.send(JSONObject().put("type", "approval-ignored").put("reason", "Duplicate MediaProjection use prevented").put("sessionId", browserSessionId).toString())
                return
            }
            if (policy?.approve(true) != true) {
                conn.close(1008, "expired session")
                AppState.failBrowserReceiver("SIGNALING SESSION EXPIRED")
                return
            }
            try {
                approved = true
                ServiceCompat.startForeground(this@BrowserReceiverService, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                DebugDiagnostics.stage(STAGE_START_FOREGROUND_OK)
                AppState.browser { it.copy(status = BrowserStatus.NEGOTIATING) }
                session?.stop()
                // ScreenCapturerAndroid is the sole consumer of the single-use consent Intent.
                session = BrowserWebRtcSession(
                    this@BrowserReceiverService,
                    { text -> if (conn.isOpen) conn.send(text) },
                    requestedAudio,
                    onFailure = { reason ->
                        session?.stop(); session = null; approved = false; starting.set(false)
                        runCatching { conn.close(1011, reason) }
                        stopSelf()
                    }
                )
                DebugDiagnostics.stage(STAGE_WEBRTC_SESSION_CREATED)
                ProjectionLifecycle.webRtcCreated()
                session!!.setQuality(requestedQuality)
                ProjectionLifecycle.captureStarted()
                session!!.startCapture(resultCode, data)
            } catch (t: Throwable) {
                DebugDiagnostics.error(STAGE_SCREEN_CAPTURE_STARTED, t)
                session?.stop(); session = null; approved = false; starting.set(false)
                AppState.failBrowserReceiver("UNABLE TO START SCREEN SHARING: ${t.message ?: t::class.java.simpleName}")
                runCatching { conn.close(1011, "screen sharing failed") }
                stopSelf()
            }
        }
        fun reject() {
            policy?.approve(false)
            captureStartClaimed.set(false)
            browser?.close(1008, "rejected by phone")
            intentionalStop = true
            stopSelf()
        }
        override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) {
            if (conn != browser) return
            browser = null
            if (approved || session != null) failAndStop("TV disconnected — tap Reconnect")
            else AppState.browser { it.copy(status = BrowserStatus.WAITING_FOR_BROWSER, remoteAddress = null, browserUserAgent = null, sessionStartedAtMs = null) }
        }
    }

    private fun page() = """<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta name="theme-color" content="#000000"><title>CarCast Mirror</title><style>:root{--ease:cubic-bezier(.23,1,.32,1)}*{box-sizing:border-box}html,body{width:100%;height:100%;margin:0;overflow:hidden;background:#000;color:#f3f7f7;font:18px/1.4 system-ui,-apple-system,sans-serif;user-select:none}main{position:fixed;inset:0;width:100vw;height:100dvh;background:#000;display:grid;place-items:center}video{display:block;width:100vw;height:100dvh;max-width:100%;max-height:100%;background:#000;object-fit:contain}#hud{position:fixed;inset:0;z-index:2;pointer-events:none;display:flex;flex-direction:column;justify-content:space-between;padding:max(1rem,env(safe-area-inset-top)) max(1rem,env(safe-area-inset-right)) max(1rem,env(safe-area-inset-bottom)) max(1rem,env(safe-area-inset-left));transition:opacity 200ms var(--ease)}#hud.hidden{opacity:0}.row{display:flex;align-items:center;justify-content:space-between;gap:.75rem;flex-wrap:wrap}.pill{pointer-events:auto;background:rgba(10,20,25,.86);backdrop-filter:blur(12px);border:1px solid #2b424a;border-radius:999px;padding:.55rem 1rem;box-shadow:0 8px 28px rgba(0,0,0,.55);display:inline-flex;align-items:center;gap:.55rem;font-size:.9rem}.dot{width:.55rem;height:.55rem;border-radius:50%;background:#35d7c4}.controls{display:flex;gap:.55rem;pointer-events:auto}button{appearance:none;border:1px solid #2b424a;background:rgba(16,28,34,.9);color:#f3f7f7;border-radius:999px;padding:.6rem 1rem;font:600 .88rem system-ui,sans-serif;cursor:pointer;transition:transform 150ms var(--ease),background 150ms ease}button:focus-visible{outline:2px solid #35d7c4;outline-offset:2px}button:active{transform:scale(.97)}button.primary{background:#35d7c4;color:#05251f;border-color:#35d7c4}#centerCard{pointer-events:auto;align-self:center;background:rgba(16,28,34,.92);border:1px solid #2b424a;border-radius:1.2rem;padding:1.25rem 1.5rem;text-align:center;max-width:26rem;box-shadow:0 16px 40px rgba(0,0,0,.6);transition:opacity 200ms var(--ease),transform 200ms var(--ease)}#centerCard.gone{opacity:0;transform:scale(.96);pointer-events:none}@media(prefers-reduced-motion:reduce){#hud,button,#centerCard{transition:opacity 150ms ease}}</style></head><body><main><video id="v" autoplay playsinline muted></video><div id="hud"><div class="row"><div class="pill"><span class="dot" id="dot"></span><span id="s">Checking WebRTC support…</span></div><div class="controls"><button id="fitBtn" type="button">Fit screen</button><button id="soundBtn" type="button" class="primary" style="display:none">Enable sound</button><button id="fsBtn" type="button">Full screen</button><button id="reloadBtn" type="button" style="display:none">Reconnect</button></div></div><div id="centerCard"><div style="font-weight:700;font-size:1.15rem;margin-bottom:.35rem" id="ct">Waiting for phone approval</div><div style="color:#aabcc1;font-size:.92rem" id="cs">Tap Approve & Start on your CarCast phone to begin mirroring.</div></div><div class="row" style="justify-content:center"><div class="pill" id="a" style="font-size:.8rem;color:#aabcc1">LAN Direct · Encrypted WebRTC</div></div></div></main><script>(async()=>{const s=document.getElementById('s'),v=document.getElementById('v'),a=document.getElementById('a'),hud=document.getElementById('hud'),card=document.getElementById('centerCard'),ct=document.getElementById('ct'),cs=document.getElementById('cs'),dot=document.getElementById('dot'),fitBtn=document.getElementById('fitBtn'),soundBtn=document.getElementById('soundBtn'),fsBtn=document.getElementById('fsBtn'),reloadBtn=document.getElementById('reloadBtn');let pc,remoteDescriptionSet=false,queued=[],playbackStarted=false,live=false,fill=false,hideTimer=null,expectAudio=false;const wakeHud=()=>{hud.classList.remove('hidden');clearTimeout(hideTimer);if(live&&soundBtn.style.display==='none')hideTimer=setTimeout(()=>hud.classList.add('hidden'),3200)};['mousemove','mousedown','touchstart','keydown'].forEach(ev=>window.addEventListener(ev,wakeHud,{passive:true}));if(!window.RTCPeerConnection){s.textContent='WebRTC not supported in this browser';ct.textContent='Incompatible browser';cs.textContent='Open /compat to inspect browser capabilities.';dot.style.background='#ff968b';return}const immersive=()=>{try{const r=document.documentElement.requestFullscreen?.();if(r?.catch)r.catch(()=>{})}catch(_){}};const status=(txt,ok=true)=>{s.textContent=txt;dot.style.background=ok?'#35d7c4':'#f0c16f'};const updateTrackSummary=stream=>{const vt=stream.getVideoTracks().length,at=stream.getAudioTracks().length;a.textContent=at>0?(v.muted?'Video live · Tap Enable sound':'Video + device audio live'):(expectAudio?'Video live · Audio unavailable':'Video-only live stream')};const startPlayback=async stream=>{if(playbackStarted){updateTrackSummary(stream);return}playbackStarted=true;try{if(stream.getAudioTracks().length>0){v.muted=false;await v.play();soundBtn.style.display='none'}else{v.muted=true;await v.play();soundBtn.style.display='none'}}catch(_){try{v.muted=true;await v.play();if(stream.getAudioTracks().length>0)soundBtn.style.display='inline-block'}catch(__){soundBtn.textContent='Start playback';soundBtn.style.display='inline-block'}}updateTrackSummary(stream);wakeHud()};fitBtn.onclick=()=>{fill=!fill;v.style.objectFit=fill?'cover':'contain';fitBtn.textContent=fill?'Fill screen':'Fit screen';wakeHud()};fsBtn.onclick=()=>{if(document.fullscreenElement)document.exitFullscreen?.().catch(()=>{});else immersive();wakeHud()};soundBtn.onclick=async()=>{try{v.muted=false;await v.play();soundBtn.style.display='none';if(v.srcObject)updateTrackSummary(v.srcObject);immersive();wakeHud()}catch(_){}};reloadBtn.onclick=()=>location.reload();const token='$token',ws=new WebSocket('ws://${BrowserReceiverState.address}:${BrowserReceiverState.signalPort}/signal?token='+encodeURIComponent(token));ws.onopen=()=>{status('Waiting for phone approval');ws.send(JSON.stringify({type:'browser-info',userAgent:navigator.userAgent}))};ws.onclose=ev=>{if(!live){status('Session closed — tap Reconnect',false);ct.textContent='Session ended';cs.textContent=ev.reason||'Start Browser Receiver on your phone and tap Reconnect.';card.classList.remove('gone')}else{status('Phone stopped casting',false);hud.classList.remove('hidden')}reloadBtn.style.display='inline-block'};ws.onmessage=async e=>{const m=JSON.parse(e.data);if(m.type==='approval-required'){status('Approve this screen on your phone');ct.textContent='Approve on your phone';cs.textContent='Confirm the connection in CarCast Mirror to share your screen.'}if(m.type==='approval-ignored'){status('Session already active',false)}if(m.type==='candidate'){if(!pc||!remoteDescriptionSet)queued.push(m);else await pc.addIceCandidate({candidate:m.candidate,sdpMid:m.sdpMid,sdpMLineIndex:m.sdpMLineIndex})}if(m.type==='offer'){expectAudio=!!m.hasAudio;pc=new RTCPeerConnection({iceServers:[]});pc.ontrack=ev=>{const stream=ev.streams[0];if(v.srcObject!==stream)v.srcObject=stream;live=true;card.classList.add('gone');status('Connected · Live');startPlayback(stream)};pc.onicecandidate=ev=>{if(ev.candidate)ws.send(JSON.stringify({type:'candidate',candidate:ev.candidate.candidate,sdpMid:ev.candidate.sdpMid,sdpMLineIndex:ev.candidate.sdpMLineIndex}))};pc.onconnectionstatechange=()=>{if(pc.connectionState==='connected'){live=true;card.classList.add('gone');status('Connected · Live');wakeHud()}else if(['failed','disconnected','closed'].includes(pc.connectionState)){live=false;hud.classList.remove('hidden');reloadBtn.style.display='inline-block';status('Connection '+pc.connectionState,false)}};await pc.setRemoteDescription({type:'offer',sdp:m.sdp});remoteDescriptionSet=true;for(const c of queued)await pc.addIceCandidate({candidate:c.candidate,sdpMid:c.sdpMid,sdpMLineIndex:c.sdpMLineIndex});queued=[];const answer=await pc.createAnswer();await pc.setLocalDescription(answer);ws.send(JSON.stringify({type:'answer',sdp:answer.sdp}))}}})()</script></body></html>"""

    private fun compatPage() = """<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>CarCast Browser Compatibility</title><style>body{margin:0;background:#071014;color:#f3f7f7;font:16px/1.5 system-ui,sans-serif;padding:24px}main{max-width:640px;margin:0 auto;background:#101c22;border:1px solid #2b424a;border-radius:18px;padding:20px}h1{margin:0 0 12px;font-size:1.35rem;color:#35d7c4}.row{display:flex;justify-content:space-between;padding:10px 0;border-bottom:1px solid #223840}a{display:inline-block;margin-top:16px;color:#05251f;background:#35d7c4;padding:10px 16px;border-radius:12px;text-decoration:none;font-weight:600}</style></head><body><main><h1>CarCast Browser Receiver Check</h1><div id="r"></div><a href="/">Back to Live Receiver</a></main><script>(()=>{const r=document.getElementById('r'),vc=window.RTCRtpReceiver?.getCapabilities?.('video')?.codecs?.map(c=>c.mimeType)||[],ac=window.RTCRtpReceiver?.getCapabilities?.('audio')?.codecs?.map(c=>c.mimeType)||[],items=[['WebRTC PeerConnection',!!window.RTCPeerConnection],['WebSocket',!!window.WebSocket],['H.264 Decode',vc.some(x=>/h264/i.test(x))||'Check in live session'],['VP8 Decode',vc.some(x=>/vp8/i.test(x))||'Check in live session'],['Opus Audio',ac.some(x=>/opus/i.test(x))||'Check in live session'],['Fullscreen API',!!document.documentElement.requestFullscreen],['Viewport',window.innerWidth+'×'+window.innerHeight]];r.innerHTML=items.map(([k,v])=>'<div class="row"><span>'+k+'</span><strong>'+v+'</strong></div>').join('')})()</script></body></html>"""

    private fun reachableLanAddress(): String =
        LanNetworkAddress.resolveIpv4OrNull(this) ?: throw IllegalStateException("No reachable Wi-Fi, Ethernet, or hotspot IPv4 network")

    private fun registerNetworkCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLost(network: Network) {
                if (!intentionalStop && starting.get() && LanNetworkAddress.resolveIpv4OrNull(this@BrowserReceiverService) == null) {
                    failAndStop("Wi-Fi connection changed — tap Reconnect")
                }
            }
            override fun onAvailable(network: Network) {
                if (intentionalStop || !starting.get()) return
                val current = LanNetworkAddress.resolveIpv4OrNull(this@BrowserReceiverService) ?: return
                if (lanAddress.isNotBlank() && current != lanAddress) failAndStop("Wi-Fi connection changed — tap Reconnect")
            }
        }
        networkCallback = callback
        runCatching { cm.registerNetworkCallback(request, callback) }.onFailure { DebugDiagnostics.error("NETWORK_MONITOR", it) }
    }

    private fun failAndStop(message: String) {
        if (intentionalStop) return
        DebugDiagnostics.error("RECOVERY_STOP", IllegalStateException(message))
        AppState.failBrowserReceiver(message)
        starting.set(false)
        session?.stop(); session = null
        runCatching { signal?.stop(1000) }; signal = null
        runCatching { http?.close() }; http = null
        stopSelf()
    }

    override fun onDestroy() {
        session?.stop(); session = null
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        networkCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        networkCallback = null
        captureStartClaimed.set(false)
        runCatching { signal?.stop(1000) }; signal = null
        runCatching { http?.close() }; http = null
        token = ""; policy = null; BrowserReceiverState.stop()
        executor.shutdownNow(); executor.awaitTermination(2, TimeUnit.SECONDS)
        if (intentionalStop) AppState.resetBrowserReceiverState()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(): Notification {
        val channel = NotificationChannel("browser-mirror", "Browser mirroring", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val stop = PendingIntent.getService(this, 91, Intent(this, BrowserReceiverService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, "browser-mirror")
            .setContentTitle(getString(com.carcast.mirror.R.string.app_name))
            .setContentText("Sharing screen with TV browser")
            .setSmallIcon(com.carcast.mirror.R.drawable.carcast_icon_monochrome)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.carcast.mirror.BROWSER_STOP"
        const val ACTION_REJECT = "com.carcast.mirror.BROWSER_REJECT"
        const val ACTION_SET_QUALITY = "com.carcast.mirror.BROWSER_SET_QUALITY"
        const val EXTRA_QUALITY = "quality"
        const val ACTION_SET_AUDIO = "com.carcast.mirror.BROWSER_SET_AUDIO"
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_SESSION_ID = "sessionId"
        const val NOTIFICATION_ID = 91
    }
}

object BrowserReceiverState {
    @Volatile var active = false
    @Volatile var address = ""
    @Volatile var port = 0
    @Volatile var signalPort = 0
    @Volatile var token = ""
    fun start(host: String, p: Int, signal: Int, sessionToken: String) { active = true; address = host; port = p; signalPort = signal; token = sessionToken }
    fun stop() { active = false; address = ""; port = 0; signalPort = 0; token = "" }
}

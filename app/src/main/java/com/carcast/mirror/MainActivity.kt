package com.carcast.mirror

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carcast.mirror.core.*
import com.carcast.mirror.discovery.*
import com.carcast.mirror.monetization.*
import com.carcast.mirror.service.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.webrtc.SurfaceViewRenderer
import java.net.InetAddress

private const val PREF_NATIVE_LOW_LATENCY = "native_low_latency"
private const val PREF_AUTO_FULLSCREEN = "receiver_auto_fullscreen"
private const val PRIVACY_POLICY_URL = "https://hassansyrn-cmyk.github.io/CarCast-Mirror/privacy-policy.html"

private object CarCastPalette {
    val background = Color(0xFF060E12)
    val backgroundGlow = Color(0xFF0C2229)
    val surface = Color(0xFF0F1B21)
    val surfaceRaised = Color(0xFF162730)
    val navBar = Color(0xFF0A1419)
    val accent = Color(0xFF35D7C4)
    val accentInk = Color(0xFF04231D)
    val text = Color(0xFFF3F8F8)
    val muted = Color(0xFFA7BAC0)
    val outline = Color(0xFF29414A)
    val outlineSubtle = Color(0xFF1E323A)
    val accentSoft = Color(0xFF143838)
    val warning = Color(0xFFF2C46D)
    val warningSurface = Color(0xFF332919)
    val error = Color(0xFFFF9488)
    val errorSurface = Color(0xFF382022)
}

private fun carCastColorScheme() = darkColorScheme(
    primary = CarCastPalette.accent,
    onPrimary = CarCastPalette.accentInk,
    primaryContainer = CarCastPalette.accentSoft,
    onPrimaryContainer = Color(0xFFA6F7EB),
    secondary = Color(0xFF6CC4CC),
    onSecondary = Color(0xFF062328),
    tertiary = CarCastPalette.warning,
    onTertiary = Color(0xFF30240C),
    background = CarCastPalette.background,
    onBackground = CarCastPalette.text,
    surface = CarCastPalette.surface,
    onSurface = CarCastPalette.text,
    surfaceVariant = CarCastPalette.surfaceRaised,
    onSurfaceVariant = CarCastPalette.muted,
    outline = CarCastPalette.outline,
    outlineVariant = CarCastPalette.outlineSubtle,
    error = CarCastPalette.error,
    onError = Color(0xFF35100D),
    errorContainer = CarCastPalette.errorSurface,
    onErrorContainer = Color(0xFFFFDAD5)
)

class MainActivity : ComponentActivity() {
    private var selected: DiscoveredReceiver? = null
    private var selectedPin = ""
    private var audioPermissionRequested = false
    private var nativeAudioPermissionRequested = false
    private var notificationPermissionRequested = false
    private var pendingAfterNotification: (() -> Unit)? = null
    private val incomingPairingLink = MutableStateFlow<ReceiverPairingLink.ParsedTarget?>(null)

    private fun selectedNativeQualityMode() =
        if (getSharedPreferences("carcast_preferences", MODE_PRIVATE).getBoolean(PREF_NATIVE_LOW_LATENCY, true))
            BrowserQualityMode.LOW_LATENCY
        else BrowserQualityMode.AUTO

    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        val next = pendingAfterNotification
        pendingAfterNotification = null
        next?.invoke()
    }

    private val browserAudioPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) AppState.audio { it.copy(status = "Initializing") }
        else AppState.audio { it.copy(status = "Unavailable — permission denied; video only") }
        launchBrowserProjection()
    }

    private val nativeAudioPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) AppState.audio { it.copy(status = "Initializing") }
        else AppState.audio { it.copy(status = "Unavailable — permission denied; video only") }
        launchNativeProjection()
    }

    private val projection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null && selected != null) {
            val target = selected!!
            AppState.nativeCast { it.copy(phase = NativeCastPhase.CONNECTING, receiverName = target.name, message = "Connecting securely to ${target.name}…") }
            try {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, NativeWebRtcSenderService::class.java)
                        .putExtra(NativeWebRtcSenderService.EXTRA_PROJECTION_RESULT, result.resultCode)
                        .putExtra(NativeWebRtcSenderService.EXTRA_PROJECTION_DATA, result.data)
                        .putExtra(NativeWebRtcSenderService.EXTRA_HOST, target.host.hostAddress)
                        .putExtra(NativeWebRtcSenderService.EXTRA_PORT, target.port)
                        .putExtra(NativeWebRtcSenderService.EXTRA_SAS, selectedPin)
                        .putExtra(NativeWebRtcSenderService.EXTRA_SENDER_NAME, ReceiverIdentityStore.name(this).takeIf { it != "CarCast Receiver" } ?: "CarCast phone")
                        .putExtra(NativeWebRtcSenderService.EXTRA_QUALITY_MODE, selectedNativeQualityMode().name)
                )
            } catch (t: Throwable) {
                AppState.nativeCast { it.copy(phase = NativeCastPhase.FAILED, message = t.message ?: "Could not start the casting service.") }
            }
        } else {
            AppState.nativeCast { it.copy(phase = NativeCastPhase.FAILED, message = "Screen sharing was cancelled.") }
        }
    }

    private val browserProjection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            ProjectionLifecycle.consentResult()
            DebugDiagnostics.stage(STAGE_PROJECTION_RESULT_OK)
            try {
                DebugDiagnostics.stage(STAGE_FOREGROUND_SERVICE_START_REQUESTED)
                ProjectionLifecycle.approveIntent()
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, BrowserReceiverService::class.java)
                        .putExtra("projectionResult", result.resultCode)
                        .putExtra("projectionData", result.data)
                        .putExtra(BrowserReceiverService.EXTRA_SESSION_ID, AppState.browser.value.sessionId)
                )
            } catch (t: Throwable) {
                DebugDiagnostics.error(STAGE_FOREGROUND_SERVICE_START_REQUESTED, t)
                AppState.failBrowserReceiver("FOREGROUND SERVICE START FAILED: ${t.message ?: t::class.java.simpleName}")
            }
        } else {
            DebugDiagnostics.stage(STAGE_PROJECTION_RESULT_CANCELLED)
            AppState.failBrowserReceiver("UNABLE TO START MEDIAPROJECTION: consent was cancelled")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        DebugDiagnostics.init(this)
        MonetizationManager.initialize(this)
        AppState.receiver { it.copy(friendlyName = ReceiverIdentityStore.name(this)) }
        handleIncomingIntent(intent)
        val prior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            DebugDiagnostics.uncaught(throwable)
            prior?.uncaughtException(thread, throwable)
        }
        setContent { CarCastApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val raw = intent?.dataString ?: return
        ReceiverPairingLink.decode(raw)?.let { parsed ->
            incomingPairingLink.value = parsed
        }
    }

    private fun ensureNotificationPermissionThen(block: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !notificationPermissionRequested &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionRequested = true
            pendingAfterNotification = block
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        block()
    }

    private fun launchBrowserProjection() {
        ensureNotificationPermissionThen {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    AppState.audio.value.enabled &&
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED &&
                    !audioPermissionRequested
                ) {
                    audioPermissionRequested = true
                    AppState.audio { it.copy(status = "Waiting for permission") }
                    browserAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    return@ensureNotificationPermissionThen
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    AppState.audio.value.enabled &&
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                ) {
                    AppState.audio { it.copy(status = "Unavailable — permission denied; video only") }
                }
                DebugDiagnostics.stage(STAGE_BROWSER_APPROVE_CLICKED)
                DebugDiagnostics.stage(STAGE_PROJECTION_CONSENT_LAUNCHED)
                browserProjection.launch((getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent())
            } catch (t: Throwable) {
                DebugDiagnostics.error(STAGE_PROJECTION_CONSENT_LAUNCHED, t)
                AppState.failBrowserReceiver("UNABLE TO START MEDIAPROJECTION: ${t.message ?: t::class.java.simpleName}")
            }
        }
    }

    private fun launchNativeProjection() {
        ensureNotificationPermissionThen {
            try {
                AppState.nativeCast { it.copy(phase = NativeCastPhase.PREPARING, message = "Approve screen sharing to continue.") }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    AppState.audio.value.enabled &&
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED &&
                    !nativeAudioPermissionRequested
                ) {
                    nativeAudioPermissionRequested = true
                    AppState.audio { it.copy(status = "Waiting for permission") }
                    AppState.nativeCast { it.copy(message = "Allow optional audio access, then approve screen sharing.") }
                    nativeAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    return@ensureNotificationPermissionThen
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    AppState.audio.value.enabled &&
                    checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                ) {
                    AppState.audio { it.copy(status = "Unavailable — permission denied; video only") }
                }
                projection.launch((getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent())
            } catch (t: Throwable) {
                AppState.nativeCast { it.copy(phase = NativeCastPhase.FAILED, message = t.message ?: "Could not start screen sharing.") }
            }
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    @Composable
    private fun CarCastApp() {
        val prefs = remember { getSharedPreferences("carcast_preferences", MODE_PRIVATE) }
        var arabic by rememberSaveable { mutableStateOf(prefs.getBoolean("arabic_ui", false)) }
        var mode by rememberSaveable { mutableStateOf("cast") }
        LaunchedEffect(Unit) {
            if (mode !in setOf("cast", "browser", "receive", "settings")) mode = "cast"
        }

        var scanning by remember { mutableStateOf(false) }
        var receivers by remember { mutableStateOf(listOf<DiscoveredReceiver>()) }
        var showPin by remember { mutableStateOf<DiscoveredReceiver?>(null) }
        var pin by remember { mutableStateOf("") }
        var manualOpen by remember { mutableStateOf(false) }
        var renameOpen by remember { mutableStateOf(false) }
        var receiverFullscreen by rememberSaveable { mutableStateOf(false) }
        var autoFullscreen by rememberSaveable { mutableStateOf(prefs.getBoolean(PREF_AUTO_FULLSCREEN, true)) }
        var nativeLowLatency by rememberSaveable { mutableStateOf(prefs.getBoolean(PREF_NATIVE_LOW_LATENCY, true)) }

        val browserState by AppState.browser.collectAsStateWithLifecycle()
        val receiverState by AppState.receiver.collectAsStateWithLifecycle()
        val nativeReceiver by AppState.nativeReceiver.collectAsStateWithLifecycle()
        val nativeCast by AppState.nativeCast.collectAsStateWithLifecycle()
        val diagnostics by AppState.diagnostics.collectAsStateWithLifecycle()
        val debug by AppState.debug.collectAsStateWithLifecycle()
        val audio by AppState.audio.collectAsStateWithLifecycle()
        val monetization by MonetizationManager.ui.collectAsStateWithLifecycle()
        val deepLinkTarget by incomingPairingLink.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        // Keep receiver display awake while waiting or playing so car/TV screens never dim mid-cast
        val keepAwake = (mode == "receive" && receiverState.active) || receiverFullscreen
        SideEffect {
            if (keepAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

            val insetsController = WindowInsetsControllerCompat(window, window.decorView)
            insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (mode == "receive" && receiverFullscreen) insetsController.hide(WindowInsetsCompat.Type.systemBars())
            else insetsController.show(WindowInsetsCompat.Type.systemBars())
        }

        // Auto-enter fullscreen HUD when a sender connects in Receive mode
        var previousReceiverStatus by remember { mutableStateOf(receiverState.status) }
        LaunchedEffect(receiverState.status, autoFullscreen, mode) {
            if (mode == "receive" && autoFullscreen && previousReceiverStatus != "Connected" && receiverState.status == "Connected") {
                receiverFullscreen = true
            }
            if (receiverState.status != "Connected" && receiverFullscreen && !receiverState.active) {
                receiverFullscreen = false
            }
            previousReceiverStatus = receiverState.status
        }

        // Handle deep-link QR pairing
        LaunchedEffect(deepLinkTarget) {
            if (deepLinkTarget != null) {
                mode = "cast"
                manualOpen = true
            }
        }

        LaunchedEffect(browserState.status, receiverState.active, nativeCast.phase) {
            MonetizationManager.setCastingActive(
                browserState.status in setOf(BrowserStatus.STARTING, BrowserStatus.WAITING_FOR_BROWSER, BrowserStatus.APPROVAL_REQUIRED, BrowserStatus.NEGOTIATING, BrowserStatus.CONNECTED) ||
                    receiverState.active ||
                    nativeCast.phase in setOf(NativeCastPhase.PREPARING, NativeCastPhase.CONNECTING, NativeCastPhase.WAITING_FOR_APPROVAL, NativeCastPhase.STARTING_STREAM, NativeCastPhase.NEGOTIATING, NativeCastPhase.CONNECTED)
            )
        }

        val discovery = remember { DiscoveryCoordinator(this) }
        DisposableEffect(mode) {
            if (mode == "cast") {
                scanning = true
                discovery.start { receivers = it }
            }
            onDispose { discovery.stop() }
        }

        CompositionLocalProvider(
            LocalArabic provides arabic,
            LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            MaterialTheme(colorScheme = carCastColorScheme()) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (mode == "receive" && receiverFullscreen) {
                        FullscreenReceiverScreen(
                            receiverState = receiverState,
                            nativeReceiver = nativeReceiver,
                            onToggleAspect = {
                                val nextFill = !receiverState.aspectFill
                                startService(Intent(this@MainActivity, NativeReceiverWebRtcService::class.java).setAction(NativeReceiverWebRtcService.ACTION_SET_ASPECT_FILL).putExtra(NativeReceiverWebRtcService.EXTRA_ASPECT_FILL, nextFill))
                            },
                            onToggleMute = {
                                val nextMute = !receiverState.audioMuted
                                startService(Intent(this@MainActivity, NativeReceiverWebRtcService::class.java).setAction(NativeReceiverWebRtcService.ACTION_SET_MUTE).putExtra(NativeReceiverWebRtcService.EXTRA_MUTED, nextMute))
                            },
                            onDisconnect = {
                                receiverFullscreen = false
                                startService(Intent(this@MainActivity, NativeReceiverWebRtcService::class.java).setAction(NativeReceiverWebRtcService.ACTION_STOP))
                            },
                            onExit = { receiverFullscreen = false }
                        )
                    } else {
                        Scaffold(
                            containerColor = Color.Transparent,
                            bottomBar = {
                                CarCastBottomBar(
                                    mode = mode,
                                    browserActive = browserState.status != BrowserStatus.STOPPED && browserState.status != BrowserStatus.FAILED,
                                    receiverActive = receiverState.active,
                                    onModeSelected = { mode = it }
                                )
                            }
                        ) { innerPadding ->
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(CarCastPalette.backgroundGlow, CarCastPalette.background, CarCastPalette.background),
                                            startY = 0f,
                                            endY = 720f
                                        )
                                    )
                                    .padding(innerPadding)
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 20.dp, vertical = 12.dp)
                                ) {
                                    BrandHeader(
                                        arabic = arabic,
                                        onToggleLanguage = {
                                            val next = !arabic
                                            arabic = next
                                            prefs.edit().putBoolean("arabic_ui", next).apply()
                                        }
                                    )
                                    Spacer(Modifier.height(16.dp))

                                    AnimatedContent(
                                        targetState = mode,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        transitionSpec = {
                                            (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                                                scaleIn(initialScale = 0.985f, animationSpec = tween(180, easing = FastOutSlowInEasing)))
                                                .togetherWith(fadeOut(tween(120)))
                                        },
                                        label = "TabContent"
                                    ) { currentMode ->
                                        when (currentMode) {
                                            "cast" -> CastScreen(
                                                scanning = scanning,
                                                receivers = receivers,
                                                nativeCast = nativeCast,
                                                lowLatency = nativeLowLatency,
                                                onLowLatencyChange = { enabled ->
                                                    nativeLowLatency = enabled
                                                    prefs.edit().putBoolean(PREF_NATIVE_LOW_LATENCY, enabled).apply()
                                                },
                                                onScan = {
                                                    scanning = true
                                                    discovery.start { receivers = it }
                                                },
                                                onSelectReceiver = {
                                                    pin = ""
                                                    showPin = it
                                                },
                                                onStopNativeCast = {
                                                    startService(Intent(this@MainActivity, NativeWebRtcSenderService::class.java).setAction(NativeWebRtcSenderService.ACTION_STOP))
                                                },
                                                onDismissNativeCast = { AppState.resetNativeCast() },
                                                onManualConnect = { manualOpen = true },
                                                onSwitchToBrowser = { mode = "browser" },
                                                onSystemCast = { runCatching { startActivity(Intent(Settings.ACTION_CAST_SETTINGS)) } },
                                                showIdleAd = monetization.adsReady && !monetization.castingActive
                                            )
                                            "browser" -> BrowserScreen(
                                                browserState = browserState,
                                                diagnostics = diagnostics,
                                                audio = audio,
                                                onLaunchProjection = { launchBrowserProjection() },
                                                onCopyUrl = { url -> copyToClipboard("CarCast TV URL", url) }
                                            )
                                            "receive" -> ReceiveScreen(
                                                receiverState = receiverState,
                                                nativeReceiver = nativeReceiver,
                                                autoFullscreen = autoFullscreen,
                                                onAutoFullscreenChange = { enabled ->
                                                    autoFullscreen = enabled
                                                    prefs.edit().putBoolean(PREF_AUTO_FULLSCREEN, enabled).apply()
                                                },
                                                onRename = { renameOpen = true },
                                                onToggleFullscreen = { receiverFullscreen = true },
                                                onStart = { startService(Intent(this@MainActivity, NativeReceiverWebRtcService::class.java)) },
                                                onApprove = { startService(Intent(this@MainActivity, NativeReceiverWebRtcService::class.java).setAction(NativeReceiverWebRtcService.ACTION_APPROVE)) },
                                                onDecline = { startService(Intent(this@MainActivity, NativeReceiverWebRtcService::class.java).setAction(NativeReceiverWebRtcService.ACTION_DECLINE)) },
                                                onStop = { startService(Intent(this@MainActivity, NativeReceiverWebRtcService::class.java).setAction(NativeReceiverWebRtcService.ACTION_STOP)) }
                                            )
                                            else -> SettingsScreen(
                                                receiverName = receiverState.friendlyName,
                                                onRename = { renameOpen = true },
                                                monetization = monetization,
                                                arabic = arabic,
                                                onArabicChanged = { value ->
                                                    arabic = value
                                                    prefs.edit().putBoolean("arabic_ui", value).apply()
                                                },
                                                diagnostics = diagnostics,
                                                nativeReceiver = nativeReceiver,
                                                debug = debug,
                                                onOpenPrivacyPolicy = {
                                                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL))) }
                                                },
                                                onCopyDebugReport = {
                                                    copyToClipboard("CarCast Debug Report", DebugDiagnostics.report())
                                                },
                                                onClearDebugReport = {
                                                    DebugDiagnostics.clear()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (showPin != null) {
                        val target = showPin!!
                        AlertDialog(
                            onDismissRequest = { showPin = null },
                            shape = RoundedCornerShape(24.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            title = { Text(A("Confirm pairing code"), fontWeight = FontWeight.SemiBold) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(target.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    Text(A("Enter the temporary six-digit code shown on the receiver."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    OutlinedTextField(
                                        value = pin,
                                        onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                                        label = { Text(A("Pairing code")) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            },
                            confirmButton = {
                                Button(
                                    enabled = pin.length == 6,
                                    shape = RoundedCornerShape(12.dp),
                                    onClick = {
                                        selected = target
                                        selectedPin = pin
                                        AppState.nativeCast { NativeCastUiState(phase = NativeCastPhase.PREPARING, receiverName = target.name, message = "Preparing secure connection…") }
                                        showPin = null
                                        launchNativeProjection()
                                    }
                                ) { Text(A("Start casting")) }
                            },
                            dismissButton = {
                                TextButton(onClick = { showPin = null }) { Text(A("Cancel")) }
                            }
                        )
                    }

                    if (manualOpen) {
                        ManualConnectDialog(
                            prefilled = deepLinkTarget,
                            onDismiss = {
                                manualOpen = false
                                incomingPairingLink.value = null
                            },
                            onConnect = { host, port, code, displayName, onInvalid ->
                                scope.launch {
                                    val resolved = withContext(Dispatchers.IO) {
                                        runCatching { InetAddress.getByName(host.trim()) }.getOrNull()
                                    }
                                    if (resolved == null || !ReceiverPairingLink.isValidPort(port)) {
                                        onInvalid()
                                    } else {
                                        selected = DiscoveredReceiver(displayName, resolved, port)
                                        selectedPin = code
                                        AppState.nativeCast { NativeCastUiState(phase = NativeCastPhase.PREPARING, receiverName = displayName, message = "Preparing secure connection…") }
                                        manualOpen = false
                                        incomingPairingLink.value = null
                                        launchNativeProjection()
                                    }
                                }
                            }
                        )
                    }

                    if (renameOpen) {
                        RenameReceiverDialog(
                            currentName = receiverState.friendlyName,
                            onDismiss = { renameOpen = false },
                            onSave = { newName ->
                                val saved = ReceiverIdentityStore.setName(this@MainActivity, newName)
                                AppState.receiver { it.copy(friendlyName = saved) }
                                if (receiverState.active) {
                                    startService(Intent(this@MainActivity, NativeReceiverWebRtcService::class.java).setAction(NativeReceiverWebRtcService.ACTION_REFRESH_NAME))
                                }
                                renameOpen = false
                            }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun CarCastBottomBar(
        mode: String,
        browserActive: Boolean,
        receiverActive: Boolean,
        onModeSelected: (String) -> Unit
    ) {
        val tabs = listOf(
            Triple("cast", "Cast", CarCastIcons.Cast),
            Triple("browser", "TV Browser", CarCastIcons.TvBrowser),
            Triple("receive", "Receive", CarCastIcons.ReceiveDisplay),
            Triple("settings", "Settings", CarCastIcons.Settings)
        )
        Surface(
            color = CarCastPalette.navBar,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            NavigationBar(
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
                modifier = Modifier.navigationBarsPadding()
            ) {
                tabs.forEach { (id, label, icon) ->
                    val isSelected = mode == id
                    val showLiveDot = (id == "browser" && browserActive) || (id == "receive" && receiverActive)
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = { onModeSelected(id) },
                        icon = {
                            Box {
                                Icon(icon, contentDescription = A(label), modifier = Modifier.size(22.dp))
                                if (showLiveDot) {
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .align(Alignment.TopEnd)
                                            .offset(x = 3.dp, y = (-2).dp)
                                            .clip(CircleShape)
                                            .background(CarCastPalette.accent)
                                    )
                                }
                            }
                        },
                        label = {
                            Text(
                                A(label),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    }

    @Composable
    private fun CastScreen(
        scanning: Boolean,
        receivers: List<DiscoveredReceiver>,
        nativeCast: NativeCastUiState,
        lowLatency: Boolean,
        onLowLatencyChange: (Boolean) -> Unit,
        onScan: () -> Unit,
        onSelectReceiver: (DiscoveredReceiver) -> Unit,
        onStopNativeCast: () -> Unit,
        onDismissNativeCast: () -> Unit,
        onManualConnect: () -> Unit,
        onSwitchToBrowser: () -> Unit,
        onSystemCast: () -> Unit,
        showIdleAd: Boolean
    ) {
        Column(Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                item {
                    PageHeading(
                        title = A("Mirror your screen"),
                        subtitle = A("Connect directly to a nearby CarCast device, Smart TV browser, or car display over Wi-Fi or hotspot.")
                    )
                }

                if (nativeCast.phase != NativeCastPhase.IDLE) {
                    item {
                        val failed = nativeCast.phase == NativeCastPhase.FAILED
                        val connected = nativeCast.phase == NativeCastPhase.CONNECTED
                        val cancelled = nativeCast.message?.contains("cancelled", ignoreCase = true) == true
                        SurfaceCard(highlighted = connected, isError = failed) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                StatusBadge(
                                    A(when { failed -> "NEEDS ATTENTION"; connected -> "CASTING"; else -> "CONNECTING" }),
                                    if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    if (failed) CarCastPalette.errorSurface else CarCastPalette.accentSoft
                                )
                                Icon(CarCastIcons.ShieldCheck, contentDescription = null, tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                            Text(
                                formatNativeCastTitle(nativeCast.phase, nativeCast.receiverName, cancelled),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                A(nativeCast.message ?: "Preparing the connection…"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (failed) {
                                OutlinedButton(
                                    onClick = onDismissNativeCast,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) { Text(A("Dismiss")) }
                            } else {
                                OutlinedButton(
                                    onClick = onStopNativeCast,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                ) { Text(A(if (connected) "Stop casting" else "Cancel")) }
                            }
                        }
                    }
                }

                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(CarCastIcons.Radar, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(A("Nearby displays"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        StatusBadge(
                            if (receivers.isEmpty()) A("SCANNING") else formatFoundBadge(receivers.size),
                            MaterialTheme.colorScheme.primary,
                            CarCastPalette.accentSoft
                        )
                    }
                }

                if (receivers.isEmpty()) {
                    item {
                        SurfaceCard {
                            Text(A("No CarCast receivers found yet"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                A("Open Receive on the target Android screen, or use Pair by Code / IP if you're on a mobile hotspot."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = onScan,
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) { Text(A(if (scanning) "Scan again" else "Scan for displays"), fontWeight = FontWeight.SemiBold) }
                                FilledTonalButton(
                                    onClick = onManualConnect,
                                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(CarCastIcons.QrCode, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(A("Pair by Code / IP"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                } else {
                    items(receivers.size) { i ->
                        val target = receivers[i]
                        ReceiverCard(target = target, onClick = { onSelectReceiver(target) })
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onScan,
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text(A("Scan again"), fontWeight = FontWeight.SemiBold) }
                            FilledTonalButton(
                                onClick = onManualConnect,
                                modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(CarCastIcons.QrCode, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(A("Pair by Code / IP"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // Quick-switch card for Smart TV / Head-unit Browser mode
                item {
                    PressableSurfaceCard(onClick = onSwitchToBrowser) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Surface(
                                modifier = Modifier.size(46.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = CarCastPalette.accentSoft
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(CarCastIcons.TvBrowser, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(A("Smart TV or Car Browser?"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    A("No app needed on the TV — stream directly to any WebRTC browser."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item {
                    SurfaceCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(A("Smooth low-latency mode"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    A("Prioritizes 30 FPS responsiveness over maximum sharpness on busy Wi-Fi or car hotspots."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(checked = lowLatency, onCheckedChange = onLowLatencyChange)
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = onSystemCast,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(CarCastIcons.ExternalLink, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(A("System Cast (Miracast / Chromecast)"), textAlign = TextAlign.Center)
                    }
                }
            }

            if (showIdleAd) {
                Spacer(Modifier.height(4.dp))
                SafeIdleBanner(AdSurface.IDLE_DEVICES)
            }
        }
    }

    @Composable
    private fun ReceiverCard(target: DiscoveredReceiver, onClick: () -> Unit) {
        val isNative = target.protocol == "CarCast Native"
        PressableSurfaceCard(
            enabled = isNative,
            highlighted = isNative,
            onClick = onClick
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = if (isNative) CarCastPalette.accentSoft else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (isNative) CarCastIcons.ReceiveDisplay else CarCastIcons.TvBrowser,
                            contentDescription = null,
                            tint = if (isNative) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(target.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (isNative) A("CarCast Receiver · Available on local network") else "${target.protocol} · ${A("MEDIA ONLY — not full-screen mirroring")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        A(if (isNative) "Secure approval required on receiver" else "MEDIA ONLY — not full-screen mirroring"),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isNative) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                    )
                }
                if (isNative) {
                    StatusBadge(A("Tap to pair"))
                }
            }
        }
    }

    @Composable
    private fun BrowserScreen(
        browserState: BrowserUiState,
        diagnostics: LiveDiagnostics,
        audio: AudioUiState,
        onLaunchProjection: () -> Unit,
        onCopyUrl: (String) -> Unit
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PageHeading(
                A("Browser receiver"),
                A("Stream to any Smart TV, laptop, or head-unit browser on the same Wi-Fi or hotspot.")
            )

            when {
                browserState.status == BrowserStatus.STARTING -> {
                    SurfaceCard {
                        StatusBadge(A("STARTING"), MaterialTheme.colorScheme.primary, CarCastPalette.accentSoft)
                        Text(A("Starting Browser Receiver…"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(16.dp)) {
                            Text(A("Starting…"))
                        }
                    }
                }
                browserState.status == BrowserStatus.FAILED -> {
                    SurfaceCard(isError = true) {
                        StatusBadge(A("NEEDS ATTENTION"), MaterialTheme.colorScheme.error, CarCastPalette.errorSurface)
                        Text(
                            A(if (browserState.error?.contains("disconnected", true) == true || browserState.error?.contains("Wi-Fi", true) == true) "Connection lost" else "Couldn’t connect"),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(A(browserState.error ?: "Try reconnecting to the TV browser."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { startService(Intent(this@MainActivity, BrowserReceiverService::class.java)) },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text(A("Reconnect")) }
                            OutlinedButton(
                                onClick = { startService(Intent(this@MainActivity, BrowserReceiverService::class.java).setAction(BrowserReceiverService.ACTION_STOP)) },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) { Text(A("Stop Casting")) }
                        }
                    }
                }
                browserState.status in setOf(BrowserStatus.WAITING_FOR_BROWSER, BrowserStatus.APPROVAL_REQUIRED, BrowserStatus.NEGOTIATING, BrowserStatus.CONNECTED) -> {
                    ActiveBrowserReceiver(browserState, diagnostics, audio, onLaunchProjection, onCopyUrl)
                }
                else -> {
                    SurfaceCard {
                        Text(A("How it works"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        SupportedPath("01", "Start the local browser receiver below.")
                        SupportedPath("02", "Scan the QR code or type the short http:// address on your TV.")
                        SupportedPath("03", "Tap Approve & Start on this phone to share your screen.")
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { startService(Intent(this@MainActivity, BrowserReceiverService::class.java)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(CarCastIcons.TvBrowser, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(A("Start Browser Receiver"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    @Composable
    private fun ActiveBrowserReceiver(
        browserState: BrowserUiState,
        diagnostics: LiveDiagnostics,
        audio: AudioUiState,
        onLaunchProjection: () -> Unit,
        onCopyUrl: (String) -> Unit
    ) {
        var urlCopied by remember { mutableStateOf(false) }
        LaunchedEffect(urlCopied) {
            if (urlCopied) { delay(2000); urlCopied = false }
        }

        if (browserState.status == BrowserStatus.APPROVAL_REQUIRED) {
            SurfaceCard(highlighted = true) {
                StatusBadge(A("ACTION REQUIRED"), CarCastPalette.warning, CarCastPalette.warningSurface)
                Text(A("Approve this TV connection"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    A("The TV browser is ready. Approve now to start screen sharing immediately."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                browserState.remoteAddress?.let { ip ->
                    Text("${A("LAN address")}: $ip", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onLaunchProjection,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) { Text(A("Approve & Start"), fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = { startService(Intent(this@MainActivity, BrowserReceiverService::class.java).setAction(BrowserReceiverService.ACTION_REJECT)) },
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) { Text(A("Reject")) }
                }
            }
        }

        val url = "http://${browserState.address}:${browserState.httpPort}"
        SurfaceCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(A("Browser session"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                StatusBadge(A(browserState.status.name.replace('_', ' ')))
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(A("Open on your TV"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            url,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        FilledTonalButton(
                            onClick = { onCopyUrl(url); urlCopied = true },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(if (urlCopied) CarCastIcons.Check else CarCastIcons.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(A(if (urlCopied) "Copied" else "Copy URL"), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            if (browserState.status in setOf(BrowserStatus.WAITING_FOR_BROWSER, BrowserStatus.APPROVAL_REQUIRED)) {
                val qr = remember(url) { qrBitmap(url) }
                Surface(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    shape = RoundedCornerShape(18.dp),
                    color = Color.White
                ) {
                    Image(
                        qr.asImageBitmap(),
                        contentDescription = A("Browser receiver QR"),
                        modifier = Modifier.padding(10.dp).size(176.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(A("Stream quality"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        BrowserQualityMode.AUTO to "Auto",
                        BrowserQualityMode.LOW_LATENCY to "Smooth",
                        BrowserQualityMode.HD to "HD",
                        BrowserQualityMode.FULL_HD to "Full HD"
                    ).forEach { (qMode, qLabel) ->
                        FilterChip(
                            selected = browserState.qualityMode == qMode,
                            onClick = {
                                startService(
                                    Intent(this@MainActivity, BrowserReceiverService::class.java)
                                        .setAction(BrowserReceiverService.ACTION_SET_QUALITY)
                                        .putExtra(BrowserReceiverService.EXTRA_QUALITY, qMode.name)
                                )
                                AppState.browser { it.copy(qualityMode = qMode) }
                            },
                            label = { Text(A(qLabel)) }
                        )
                    }
                }
            }

            DiagnosticRow(A("Browser"), browserState.browserUserAgent ?: A("Waiting for browser"))
            DiagnosticRow(A("LAN address"), browserState.remoteAddress ?: A("Waiting for browser"))
        }

        SurfaceCard {
            Text(A("Actual stream"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StreamMetric(A("Resolution"), if (diagnostics.resolution == "Unavailable") A("Unavailable") else diagnostics.resolution, Modifier.weight(1f))
                StreamMetric(A("Frame rate"), diagnostics.fps?.let { "%.1f FPS".format(it) } ?: A("Unavailable"), Modifier.weight(1f))
                StreamMetric(A("Bitrate"), diagnostics.bitrateKbps?.let { "$it kbps" } ?: A("Unavailable"), Modifier.weight(1f))
            }
            diagnostics.qualityNote?.let {
                StatusNotice(A(it), CarCastPalette.warning, CarCastPalette.warningSurface)
            }
        }

        SurfaceCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(A("Share device audio"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(A("Send supported phone playback audio over WebRTC."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = audio.enabled,
                    onCheckedChange = { value ->
                        AppState.audio { it.copy(enabled = value, status = if (value) "Waiting for permission" else "Disabled — video only") }
                        if (browserState.status != BrowserStatus.STOPPED) {
                            startService(
                                Intent(this@MainActivity, BrowserReceiverService::class.java)
                                    .setAction(BrowserReceiverService.ACTION_SET_AUDIO)
                                    .putExtra(BrowserReceiverService.EXTRA_AUDIO, value)
                            )
                        }
                    },
                    enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                )
            }
            Text(
                "${A("Audio")}: ${translateAudioStatus(audio.status)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }

        SurfaceCard {
            Text(A("What will be shared"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                A("When you approve, CarCast captures your device screen and, if enabled, supported playback audio. It sends the stream only over the encrypted local connection to the receiver you approve; it is not uploaded or stored by CarCast."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        OutlinedButton(
            onClick = { startService(Intent(this@MainActivity, BrowserReceiverService::class.java).setAction(BrowserReceiverService.ACTION_STOP)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
        ) { Text(A("Stop Receiver")) }
    }

    @Composable
    private fun ReceiveScreen(
        receiverState: ReceiverUiState,
        nativeReceiver: NativeReceiverMetrics,
        autoFullscreen: Boolean,
        onAutoFullscreenChange: (Boolean) -> Unit,
        onRename: () -> Unit,
        onToggleFullscreen: () -> Unit,
        onStart: () -> Unit,
        onApprove: () -> Unit,
        onDecline: () -> Unit,
        onStop: () -> Unit
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(receiverState.friendlyName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Text(A("Turn this screen into a wireless display for another Android phone."), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(
                    onClick = onRename,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Icon(CarCastIcons.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(A("Rename"), style = MaterialTheme.typography.labelMedium)
                }
            }

            if (receiverState.pendingSender != null) {
                SurfaceCard(highlighted = true) {
                    StatusBadge(A("APPROVAL REQUIRED"), MaterialTheme.colorScheme.tertiary, CarCastPalette.warningSurface)
                    Text(formatWantsToCast(receiverState.pendingSender), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(A("Confirm that both screens show the same verification code:"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        receiverState.pendingSas?.chunked(3)?.joinToString(" ") ?: "------",
                        style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Monospace),
                        letterSpacing = 4.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onApprove,
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) { Text(A("CONNECT"), fontWeight = FontWeight.Bold) }
                        OutlinedButton(
                            onClick = onDecline,
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) { Text(A("DECLINE")) }
                    }
                }
            }

            SurfaceCard(isError = receiverState.status == "Failed") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(A("CarCast Receiver"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    StatusBadge(translateReceiverStatus(receiverState.status).uppercase())
                }
                if (receiverState.status == "Failed") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = CarCastPalette.errorSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(A("Could not start receiver"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                            Text(nativeReceiver.lastException ?: A("Tap Start receiver to try again."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text(
                    A("Keep this screen open — screen sleep is disabled automatically while active."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(A("Same Wi-Fi or mobile hotspot"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }

            if (receiverState.showsStandalonePairingCode()) {
                val pairingUri = receiverState.pairingUri()
                SurfaceCard(highlighted = true) {
                    Text(A("Pairing code"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                receiverState.pairingCode!!.chunked(3).joinToString(" "),
                                style = MaterialTheme.typography.headlineLarge.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.primary,
                                letterSpacing = 3.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                A("Enter this 6-digit code on the sender phone, or scan the QR code to pair on a hotspot."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!receiverState.localAddress.isNullOrBlank() && receiverState.port > 0) {
                                Text(
                                    "${A("Direct IP & port")}: ${receiverState.localAddress}:${receiverState.port}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (pairingUri != null) {
                            val qr = remember(pairingUri) { qrBitmap(pairingUri, 220) }
                            Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                                Image(
                                    qr.asImageBitmap(),
                                    contentDescription = A("Pairing code"),
                                    modifier = Modifier.padding(8.dp).size(112.dp),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                    }
                }
            }

            // Live 16:9 video stage
            Box(Modifier.fillMaxWidth().height(250.dp)) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Box(Modifier.fillMaxSize()) {
                        AndroidView(
                            factory = { context -> SurfaceViewRenderer(context).also { NativeReceiverRenderer.attach(it) } },
                            modifier = Modifier.fillMaxSize(),
                            onRelease = { NativeReceiverRenderer.detach(it) }
                        )
                        if (receiverState.status != "Connected") {
                            Text(
                                A("Waiting for incoming video…"),
                                modifier = Modifier.align(Alignment.Center),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0x88FFFFFF)
                            )
                        }
                    }
                }
                if (receiverState.status == "Connected") {
                    FilledTonalButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(CarCastIcons.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(A("Full screen"))
                    }
                    val statsSummary = listOfNotNull(
                        nativeReceiver.resolution,
                        nativeReceiver.fps?.let { "%.0f FPS".format(it) },
                        nativeReceiver.bitrateKbps?.let { "$it kbps" }
                    ).joinToString(" · ")
                    if (statsSummary.isNotBlank()) {
                        Surface(
                            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                            shape = CircleShape,
                            color = Color(0xCC060E12)
                        ) {
                            Text(
                                statsSummary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = CarCastPalette.accent
                            )
                        }
                    }
                }
            }

            SurfaceCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(CarCastIcons.Car, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(A("Auto full screen on connect"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(A("Ideal for car head units, tablets, and Android TV."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = autoFullscreen, onCheckedChange = onAutoFullscreenChange)
                }
            }

            if (!receiverState.active || receiverState.status in setOf("Stopped", "Failed")) {
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(CarCastIcons.ReceiveDisplay, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(A("Start receiver"), fontWeight = FontWeight.SemiBold)
                }
            } else if (receiverState.pendingSender == null) {
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(A("Stop receiver"), fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    @Composable
    private fun FullscreenReceiverScreen(
        receiverState: ReceiverUiState,
        nativeReceiver: NativeReceiverMetrics,
        onToggleAspect: () -> Unit,
        onToggleMute: () -> Unit,
        onDisconnect: () -> Unit,
        onExit: () -> Unit
    ) {
        BackHandler(onBack = onExit)
        var hudVisible by remember { mutableStateOf(true) }
        var hudWakeTick by remember { mutableIntStateOf(0) }

        LaunchedEffect(hudWakeTick, receiverState.status) {
            if (receiverState.status == "Connected") {
                hudVisible = true
                delay(3500)
                hudVisible = false
            } else {
                hudVisible = true
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    hudVisible = !hudVisible
                    if (hudVisible) hudWakeTick++
                }
        ) {
            AndroidView(
                factory = { context -> SurfaceViewRenderer(context).also { NativeReceiverRenderer.attach(it) } },
                modifier = Modifier.fillMaxSize(),
                onRelease = { NativeReceiverRenderer.detach(it) }
            )

            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                    // Top HUD bar
                    Row(
                        Modifier.fillMaxWidth().align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xD909151A),
                            border = BorderStroke(1.dp, CarCastPalette.outline)
                        ) {
                            val telemetry = listOfNotNull(
                                translateReceiverStatus(receiverState.status),
                                nativeReceiver.resolution,
                                nativeReceiver.fps?.let { "%.0f FPS".format(it) }
                            ).joinToString(" · ")
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(if (receiverState.status == "Connected") CarCastPalette.accent else CarCastPalette.warning))
                                Text(telemetry, color = Color.White, style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xD909151A),
                            border = BorderStroke(1.dp, CarCastPalette.outline)
                        ) {
                            TextButton(onClick = onExit, modifier = Modifier.heightIn(min = 46.dp)) {
                                Icon(CarCastIcons.ExitFullscreen, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(A("Exit full screen"), color = Color.White)
                            }
                        }
                    }

                    // Bottom Car / TV control dock
                    Surface(
                        modifier = Modifier.align(Alignment.BottomCenter),
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xE009151A),
                        border = BorderStroke(1.dp, CarCastPalette.outline)
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { hudWakeTick++; onToggleAspect() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(CarCastIcons.AspectToggle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(A(if (receiverState.aspectFill) "Fill screen" else "Fit screen"))
                            }

                            FilledTonalButton(
                                onClick = { hudWakeTick++; onToggleMute() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(if (receiverState.audioMuted) CarCastIcons.VolumeOff else CarCastIcons.VolumeOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(A(if (receiverState.audioMuted) "Unmute" else "Mute"))
                            }

                            OutlinedButton(
                                onClick = onDisconnect,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 48.dp),
                                border = BorderStroke(1.dp, CarCastPalette.error),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = CarCastPalette.error)
                            ) {
                                Text(A("Disconnect"), fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingsScreen(
        receiverName: String,
        onRename: () -> Unit,
        monetization: MonetizationUiState,
        arabic: Boolean,
        onArabicChanged: (Boolean) -> Unit,
        diagnostics: LiveDiagnostics,
        nativeReceiver: NativeReceiverMetrics,
        debug: BrowserDebugReport,
        onOpenPrivacyPolicy: () -> Unit,
        onCopyDebugReport: () -> Unit,
        onClearDebugReport: () -> Unit
    ) {
        var carGuideOpen by rememberSaveable { mutableStateOf(false) }
        var faqOpen by rememberSaveable { mutableStateOf(false) }
        var diagOpen by rememberSaveable { mutableStateOf(false) }
        var reportCopied by remember { mutableStateOf(false) }
        var reportCleared by remember { mutableStateOf(false) }

        LaunchedEffect(reportCopied) { if (reportCopied) { delay(2000); reportCopied = false } }
        LaunchedEffect(reportCleared) { if (reportCleared) { delay(2000); reportCleared = false } }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PageHeading(A("Settings"), A("Customize receiver name, language, privacy, and diagnostics."))

            // Receiver Identity
            SurfaceCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(A("Receiver identity"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(receiverName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        Text(A("Shown to nearby phones when discovering displays."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = onRename, shape = RoundedCornerShape(12.dp)) {
                        Icon(CarCastIcons.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(A("Rename"))
                    }
                }
            }

            // Language
            SurfaceCard {
                Text(A("Language"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(A("Choose app interface language"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = !arabic,
                        onClick = { onArabicChanged(false) },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        label = { Text("English", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                    )
                    FilterChip(
                        selected = arabic,
                        onClick = { onArabicChanged(true) },
                        modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        label = { Text("العربية", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                    )
                }
            }

            // Car & Display Compatibility Accordion
            ExpandableCard(
                title = A("Car & display compatibility"),
                subtitle = A("Understand which in-vehicle paths CarCast supports."),
                icon = CarCastIcons.Car,
                expanded = carGuideOpen,
                onToggle = { carGuideOpen = !carGuideOpen }
            ) {
                StatusBadge(A("COMPATIBILITY NOTE"), CarCastPalette.warning, CarCastPalette.warningSurface)
                Text(
                    A("Factory Android Auto displays are not generic screen receivers. CarCast cannot bypass Android Auto or inject arbitrary phone pixels into a vehicle factory display."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(A("Supported paths"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                SupportedPath("01", "Android-powered head unit or AI Box with CarCast Mirror installed in Receive mode.")
                SupportedPath("02", "Smart TV or infotainment browser using zero-install TV Browser Mode.")
                SupportedPath("03", "External Miracast or Google Cast hardware via System Cast handoff.")
            }

            // Help & FAQ Accordion
            ExpandableCard(
                title = A("Help & FAQ"),
                subtitle = A("Private, local casting with clear recovery steps."),
                icon = CarCastIcons.ShieldCheck,
                expanded = faqOpen,
                onToggle = { faqOpen = !faqOpen }
            ) {
                FaqItem(
                    A("Why can’t I see a receiver?"),
                    A("Keep the phone and receiver on the same Wi-Fi or mobile hotspot. If Wi-Fi isolation blocks discovery, scan the QR code on the Receive screen or tap Pair by Code / IP.")
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FaqItem(
                    A("Why is audio unavailable?"),
                    A("Android playback capture supports eligible media and game audio on Android 10+. DRM-protected apps, calls, and microphone input are never captured. Turn off Share device audio for video-only.")
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FaqItem(
                    A("How do I recover a failed session?"),
                    A("Tap Stop or Reconnect, refresh the TV browser if needed, and approve the new session. Android requires a fresh screen-share approval for each session.")
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FaqItem(
                    A("What data does CarCast handle?"),
                    A("CarCast requires no account and operates no cloud media relay. Screen and audio streams stay encrypted on your local network. Idle device screens may show a Google Mobile Ads banner governed by regional consent; technical diagnostics stay in app-private storage until you tap Clear.")
                )
            }

            // Privacy & Consent
            SurfaceCard {
                Text(A("Privacy & advertising"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    A(if (monetization.adsReady) "Limited banner ads may appear only on idle device screens. Ads are disabled during casting, receiver mode, approvals, and permission flows." else "Ads are unavailable or not configured. Casting does not depend on advertising."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    A(if (monetization.privacyOptionsRequired) "Review or change the advertising privacy choices provided by Google's consent platform." else "Advertising privacy options are not currently required for this device or region."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onOpenPrivacyPolicy,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(CarCastIcons.ExternalLink, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(A("Open privacy policy"))
                    }
                    if (monetization.privacyOptionsRequired) {
                        FilledTonalButton(
                            onClick = { MonetizationManager.showPrivacyOptions(this@MainActivity) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text(A("Privacy options")) }
                    }
                }
            }

            // Advanced Diagnostics Accordion (with Copy & Clear fulfilling Privacy Policy)
            ExpandableCard(
                title = A("Advanced diagnostics"),
                subtitle = A("Session health, receiver stats, and local debug report."),
                icon = CarCastIcons.Settings,
                expanded = diagOpen,
                onToggle = { diagOpen = !diagOpen }
            ) {
                if (debug.previousCrash) {
                    StatusNotice(A("Previous CarCast session crashed."), MaterialTheme.colorScheme.error, CarCastPalette.errorSurface)
                }
                Text(A("Connection"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                DiagnosticRow(A("Protocol"), diagnostics.protocol)
                DiagnosticRow(A("State"), diagnostics.state)
                DiagnosticRow(A("Codec"), diagnostics.codec)
                DiagnosticRow(A("Capture resolution"), diagnostics.captureResolution)
                DiagnosticRow(A("Sent resolution"), diagnostics.resolution)
                DiagnosticRow(A("FPS"), diagnostics.fps?.let { "%.1f".format(it) } ?: A("Unavailable"))
                DiagnosticRow(A("Bitrate"), diagnostics.bitrateKbps?.let { "$it kbps" } ?: A("Unavailable"))
                DiagnosticRow(A("RTT"), diagnostics.rttMs?.let { "$it ms" } ?: A("Unavailable"))
                DiagnosticRow(A("Packets lost"), diagnostics.packetsLost?.toString() ?: A("Unavailable"))
                DiagnosticRow(A("Audio track"), diagnostics.audioTrackState ?: A("Missing"))

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(A("Native receiver"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                DiagnosticRow(A("Discovery state"), nativeReceiver.discoveryState)
                DiagnosticRow(A("Signaling state"), nativeReceiver.signalingState)
                DiagnosticRow(A("WebRTC state"), nativeReceiver.webRtcState)
                DiagnosticRow(A("Resolution"), nativeReceiver.resolution ?: A("Unavailable"))
                DiagnosticRow(A("FPS"), nativeReceiver.fps?.let { "%.1f".format(it) } ?: A("Unavailable"))
                DiagnosticRow(A("Bitrate"), nativeReceiver.bitrateKbps?.let { "$it kbps" } ?: A("Unavailable"))
                DiagnosticRow(A("Last disconnect"), nativeReceiver.lastDisconnectReason ?: A("None"))

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(A("Browser receiver debug"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                DiagnosticRow(A("Last successful stage"), debug.lastSuccessfulStage ?: A("Unavailable"))
                DiagnosticRow(A("Last error stage"), debug.lastErrorStage ?: A("None"))
                DiagnosticRow(A("Exception"), debug.exceptionClass ?: A("None"))
                DiagnosticRow(A("Message"), debug.message ?: A("None"))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onCopyDebugReport(); reportCopied = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text(A(if (reportCopied) "REPORT COPIED" else "COPY DEBUG REPORT")) }
                    OutlinedButton(
                        onClick = { onClearDebugReport(); reportCleared = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text(A(if (reportCleared) "CLEARED" else "CLEAR")) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    @Composable
    private fun ManualConnectDialog(
        prefilled: ReceiverPairingLink.ParsedTarget?,
        onDismiss: () -> Unit,
        onConnect: (host: String, port: Int, code: String, name: String, onInvalid: () -> Unit) -> Unit
    ) {
        var linkText by remember(prefilled) { mutableStateOf("") }
        var host by remember(prefilled) { mutableStateOf(prefilled?.host.orEmpty()) }
        var port by remember(prefilled) { mutableStateOf(prefilled?.port?.toString() ?: "49152") }
        var code by remember(prefilled) { mutableStateOf(prefilled?.sas.orEmpty()) }
        var receiverName by remember(prefilled) { mutableStateOf(prefilled?.name ?: "Manual receiver") }
        var invalidInput by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text(A("Pair by Code, Link, or IP"), fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        A("Paste a carcast://pair link from a QR scan, or enter the receiver IP, port, and 6-digit code shown on the Receive screen."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = linkText,
                        onValueChange = { raw ->
                            linkText = raw
                            invalidInput = false
                            ReceiverPairingLink.decode(raw)?.let { parsed ->
                                host = parsed.host
                                port = parsed.port.toString()
                                code = parsed.sas
                                receiverName = parsed.name
                            }
                        },
                        label = { Text(A("Pairing link (optional)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it.trim(); invalidInput = false },
                            label = { Text(A("IP address")) },
                            singleLine = true,
                            modifier = Modifier.weight(1.6f)
                        )
                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it.filter(Char::isDigit).take(5); invalidInput = false },
                            label = { Text(A("Port")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.filter(Char::isDigit).take(6); invalidInput = false },
                        label = { Text(A("Pairing code")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (invalidInput) {
                        Text(A("Invalid IP address or port"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                val parsedPort = port.toIntOrNull() ?: -1
                Button(
                    enabled = ReceiverPairingLink.isValidHost(host) && ReceiverPairingLink.isValidPort(parsedPort) && code.length == 6,
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        onConnect(host, parsedPort, code, receiverName) { invalidInput = true }
                    }
                ) { Text(A("Start casting")) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(A("Cancel")) } }
        )
    }

    @Composable
    private fun RenameReceiverDialog(
        currentName: String,
        onDismiss: () -> Unit,
        onSave: (String) -> Unit
    ) {
        var value by remember(currentName) { mutableStateOf(currentName) }
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text(A("Rename receiver"), fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(A("Shown to nearby phones when discovering displays."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it.take(40) },
                        label = { Text(A("Receiver name")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(shape = RoundedCornerShape(12.dp), onClick = { onSave(value) }) { Text(A("Save")) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(A("Cancel")) }
            }
        )
    }

    @Composable
    private fun BrandHeader(arabic: Boolean, onToggleLanguage: () -> Unit) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF153B40), Color(0xFF0E232B))))
            ) {
                Image(
                    painterResource(R.drawable.carcast_icon_foreground),
                    contentDescription = stringResource(R.string.app_name),
                    modifier = Modifier.fillMaxSize().padding(5.dp),
                    contentScale = ContentScale.Fit
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    if (arabic) "كاركاست ميرور" else stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (arabic) "البث المحلي الآمن" else stringResource(R.string.brand_tagline),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            StatusBadge(A("LOCAL"), MaterialTheme.colorScheme.primary, CarCastPalette.accentSoft)
            OutlinedButton(
                onClick = onToggleLanguage,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.heightIn(min = 38.dp)
            ) {
                Text(if (arabic) "EN" else "العربية", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun PageHeading(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SurfaceCard(
    highlighted: Boolean = false,
    isError: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderColor = when {
        isError -> MaterialTheme.colorScheme.error
        highlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun PressableSurfaceCard(
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.975f else 1f,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = "CardPressScale"
    )
    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale },
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun ExpandableCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(modifier = Modifier.size(40.dp), shape = RoundedCornerShape(12.dp), color = CarCastPalette.accentSoft) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    if (expanded) CarCastIcons.ChevronUp else CarCastIcons.ChevronDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
private fun FaqItem(question: String, answer: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(question, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(answer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatusBadge(label: String, foreground: Color = MaterialTheme.colorScheme.primary, background: Color = CarCastPalette.accentSoft) {
    Surface(shape = CircleShape, color = background) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp, letterSpacing = 0.45.sp),
            color = foreground,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun StatusNotice(message: String, foreground: Color, background: Color) {
    Surface(shape = RoundedCornerShape(14.dp), color = background) {
        Text(message, modifier = Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = foreground)
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(value, modifier = Modifier.weight(1.2f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End)
    }
}

@Composable
private fun StreamMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SupportedPath(number: String, description: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        StatusBadge(number)
        Text(A(description), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun qrBitmap(value: String, sizePx: Int = 256): Bitmap {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(sizePx * sizePx)
    for (y in 0 until sizePx) {
        val offset = y * sizePx
        for (x in 0 until sizePx) {
            pixels[offset + x] = if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE
        }
    }
    bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
    return bitmap
}

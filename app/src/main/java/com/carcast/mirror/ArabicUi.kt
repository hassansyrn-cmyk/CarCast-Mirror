package com.carcast.mirror

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import com.carcast.mirror.core.NativeCastPhase

val LocalArabic = compositionLocalOf { false }

private val arabicTranslations = mapOf(
    // Navigation & branding
    "Cast" to "البث",
    "Cast screen" to "شاشة البث",
    "TV Browser" to "المتصفح",
    "Browser" to "المتصفح",
    "Receive" to "الاستقبال",
    "Settings" to "الإعدادات",
    "Car mode" to "وضع السيارة",
    "Help" to "المساعدة",
    "Help & FAQ" to "المساعدة والأسئلة الشائعة",
    "Diagnostics" to "التشخيص",
    "Advanced diagnostics" to "التشخيص المتقدم",
    "LOCAL" to "محلي",
    "SECURE LOCAL CASTING" to "البث المحلي الآمن",
    "Advertisement" to "إعلان",

    // Cast screen
    "Mirror your screen" to "اعكس شاشة هاتفك",
    "Find your display" to "ابحث عن شاشتك",
    "Connect directly to a nearby CarCast device, Smart TV browser, or car display over Wi-Fi or hotspot." to "اتصل مباشرةً بجهاز CarCast قريب أو متصفح تلفاز ذكي أو شاشة سيارة عبر Wi-Fi أو نقطة الاتصال.",
    "Securely mirror to a nearby screen on your local network." to "اعكس الشاشة بأمان إلى شاشة قريبة على شبكتك المحلية.",
    "Nearby displays" to "الشاشات القريبة",
    "SCANNING" to "جارٍ الفحص",
    "CASTING" to "جارٍ البث",
    "CONNECTING" to "جارٍ الاتصال",
    "NEEDS ATTENTION" to "يتطلب الانتباه",
    "No CarCast receivers found yet" to "لم يتم العثور على مستقبلات CarCast بعد",
    "No displays found yet" to "لم يتم العثور على شاشات بعد",
    "Open Receive on the target Android screen, or use Pair by Code / IP if you're on a mobile hotspot." to "افتح تبويب الاستقبال على شاشة Android المستهدفة، أو استخدم الاقتران بالرمز / IP عند استخدام نقطة اتصال الهاتف.",
    "Scan again" to "إعادة الفحص",
    "Scan for displays" to "البحث عن الشاشات",
    "Pair by Code / IP" to "اقتران بالرمز / IP",
    "Connect by IP or pairing link" to "اتصال بعنوان IP أو رابط الاقتران",
    "Smart TV or Car Browser?" to "تلفاز ذكي أو متصفح سيارة؟",
    "No app needed on the TV — stream directly to any WebRTC browser." to "لا حاجة لتثبيت تطبيق على التلفاز — ابث مباشرةً إلى أي متصفح يدعم WebRTC.",
    "Open TV Browser Mode" to "فتح وضع متصفح التلفاز",
    "Use Android System Cast" to "استخدام بث نظام Android",
    "System Cast (Miracast / Chromecast)" to "بث النظام (Miracast / Chromecast)",
    "Smooth low-latency mode" to "وضع السلاسة وتقليل التأخير",
    "Reduce lag" to "تقليل التأخير",
    "Prioritizes 30 FPS responsiveness over maximum sharpness on busy Wi-Fi or car hotspots." to "يمنح الأولوية لسلاسة 30 إطاراً/ثانية وتقليل التأخير على شبكات Wi-Fi المزدحمة أو نقطة الاتصال.",
    "CarCast Receiver · Available on local network" to "مستقبل كاركاست · متاح على الشبكة المحلية",
    "MEDIA ONLY — not full-screen mirroring" to "وسائط فقط — لا يدعم عكس الشاشة بالكامل",
    "Secure approval required on receiver" to "يتطلب موافقة آمنة على المستقبل",
    "Tap to pair" to "اضغط للاقتران",
    "Stop casting" to "إيقاف البث",
    "Dismiss" to "إغلاق",
    "Cancel" to "إلغاء",
    "Continue" to "متابعة",
    "Start casting" to "بدء البث",

    // Pairing & Manual Connect dialogs
    "Confirm pairing code" to "تأكيد رمز الاقتران",
    "Enter the temporary six-digit code shown on the receiver." to "أدخل الرمز المؤقت المكوّن من ستة أرقام الظاهر على المستقبل.",
    "Pairing code" to "رمز الاقتران",
    "Pair by Code, Link, or IP" to "اقتران بالرمز أو الرابط أو IP",
    "Manual receiver" to "مستقبل يدوي",
    "Paste a carcast://pair link from a QR scan, or enter the receiver IP, port, and 6-digit code shown on the Receive screen." to "الصق رابط carcast://pair من مسح رمز QR، أو أدخل عنوان IP والمنفذ والرمز المكوّن من 6 أرقام الظاهر في شاشة الاستقبال.",
    "Pairing link (optional)" to "رابط الاقتران (اختياري)",
    "IP address" to "عنوان IP",
    "Port" to "المنفذ",
    "Invalid IP address or port" to "عنوان IP أو المنفذ غير صالح",

    // TV Browser screen
    "Browser receiver" to "مستقبل المتصفح",
    "Stream to any Smart TV, laptop, or head-unit browser on the same Wi-Fi or hotspot." to "ابث إلى أي تلفاز ذكي أو كمبيوتر أو متصفح شاشة سيارة على شبكة Wi-Fi أو نقطة الاتصال نفسها.",
    "How it works" to "طريقة العمل",
    "Start the local browser receiver below." to "ابدأ مستقبل المتصفح المحلي أدناه.",
    "Scan the QR code or type the short http:// address on your TV." to "امسح رمز QR أو اكتب عنوان http:// القصير على التلفاز.",
    "Tap Approve & Start on this phone to share your screen." to "اضغط موافقة وبدء على هذا الهاتف لمشاركة شاشتك.",
    "Ready when you are" to "جاهز عندما تكون مستعداً",
    "Start Browser Receiver" to "بدء مستقبل المتصفح",
    "STARTING" to "جارٍ البدء",
    "Starting Browser Receiver…" to "جارٍ بدء مستقبل المتصفح…",
    "Starting…" to "جارٍ البدء…",
    "Couldn’t connect" to "تعذر الاتصال",
    "Connection lost" to "انقطع الاتصال",
    "Try reconnecting to the TV browser." to "حاول إعادة الاتصال بمتصفح التلفاز.",
    "Reconnect" to "إعادة الاتصال",
    "Stop Casting" to "إيقاف البث",
    "Stop Receiver" to "إيقاف المستقبل",
    "ACTION REQUIRED" to "إجراء مطلوب",
    "Approve this TV connection" to "الموافقة على اتصال التلفاز",
    "The TV browser is ready. Approve now to start screen sharing immediately." to "متصفح التلفاز جاهز. وافق الآن لبدء مشاركة الشاشة فوراً.",
    "Approve & Start" to "موافقة وبدء",
    "Reject" to "رفض",
    "Browser session" to "جلسة المتصفح",
    "WAITING FOR BROWSER" to "بانتظار المتصفح",
    "APPROVAL REQUIRED" to "الموافقة مطلوبة",
    "NEGOTIATING" to "جارٍ التفاوض",
    "CONNECTED" to "متصل",
    "Open on your TV" to "افتح على التلفاز",
    "Copy URL" to "نسخ الرابط",
    "Copied" to "تم النسخ",
    "Browser receiver QR" to "رمز QR لمستقبل المتصفح",
    "Stream quality" to "جودة البث",
    "Auto" to "تلقائي",
    "Smooth" to "سلس",
    "HD" to "عالي الدقة",
    "Full HD" to "دقة كاملة",
    "High Quality" to "جودة عالية",
    "Browser" to "المتصفح",
    "LAN address" to "عنوان الشبكة المحلية",
    "Waiting for browser" to "بانتظار المتصفح",
    "Actual stream" to "البث الفعلي",
    "Resolution" to "الدقة",
    "Frame rate" to "معدل الإطارات",
    "Bitrate" to "معدل البت",
    "Share device audio" to "مشاركة صوت الجهاز",
    "Send supported phone playback audio over WebRTC." to "إرسال صوت تشغيل الهاتف المدعوم عبر WebRTC.",
    "Send supported phone audio to the receiver." to "إرسال صوت الهاتف المدعوم إلى المستقبل.",
    "What will be shared" to "ما سيتم مشاركته",
    "When you approve, CarCast captures your device screen and, if enabled, supported playback audio. It sends the stream only over the encrypted local connection to the receiver you approve; it is not uploaded or stored by CarCast." to "عند الموافقة، يلتقط كاركاست شاشة جهازك، وإذا فعّلت ذلك يلتقط صوت التشغيل المدعوم. يرسل البث عبر الاتصال المحلي المشفّر فقط إلى المستقبل الذي وافقت عليه، ولا يتم رفعه أو تخزينه بواسطة كاركاست.",

    // Receive screen & Car HUD
    "Ready to receive from a nearby CarCast phone." to "جاهز للاستقبال من هاتف CarCast قريب.",
    "Turn this screen into a wireless display for another Android phone." to "حوّل هذه الشاشة إلى شاشة عرض لاسلكية لهاتف Android آخر.",
    "Rename" to "تسمية",
    "Rename receiver" to "تغيير اسم المستقبل",
    "Receiver name" to "اسم المستقبل",
    "Shown to nearby phones when discovering displays." to "يظهر للهواتف القريبة عند البحث عن الشاشات.",
    "Save" to "حفظ",
    "Confirm that both screens show the same verification code:" to "تأكد من ظهور رمز التحقق نفسه على الشاشتين:",
    "CONNECT" to "اتصال",
    "DECLINE" to "رفض",
    "CarCast Receiver" to "مستقبل CarCast",
    "Could not start receiver" to "تعذر بدء المستقبل",
    "Tap Start receiver to try again." to "حاول الضغط على بدء المستقبل مرة أخرى.",
    "Keep this screen open — screen sleep is disabled automatically while active." to "أبقِ هذه الشاشة مفتوحة — يتم منع انطفاء الشاشة تلقائياً أثناء التشغيل.",
    "Same Wi-Fi or mobile hotspot" to "نفس شبكة Wi-Fi أو نقطة الاتصال",
    "Enter this 6-digit code on the sender phone, or scan the QR code to pair on a hotspot." to "أدخل هذا الرمز المكوّن من 6 أرقام على هاتف الإرسال، أو امسح رمز QR للاقتران عبر نقطة الاتصال.",
    "Direct IP & port" to "عنوان IP والمنفذ المباشر",
    "Auto full screen on connect" to "ملء الشاشة تلقائياً عند الاتصال",
    "Ideal for car head units, tablets, and Android TV." to "مثالي لشاشات السيارات والأجهزة اللوحية وAndroid TV.",
    "Start receiver" to "بدء المستقبل",
    "Stop receiver" to "إيقاف المستقبل",
    "Full screen" to "ملء الشاشة",
    "Exit full screen" to "إنهاء ملء الشاشة",
    "Fit screen" to "ملاءمة الشاشة",
    "Fill screen" to "ملء الحواف",
    "Mute" to "كتم الصوت",
    "Unmute" to "تشغيل الصوت",
    "Disconnect" to "قطع الاتصال",
    "Waiting for incoming video…" to "بانتظار إشارة الفيديو…",

    // Settings, Car compatibility, Help & Privacy
    "Customize receiver name, language, privacy, and diagnostics." to "خصّص اسم المستقبل واللغة والخصوصية والتشخيص.",
    "Receiver identity" to "هوية المستقبل",
    "Language" to "اللغة",
    "Choose app interface language" to "اختر لغة واجهة التطبيق",
    "English" to "الإنجليزية",
    "Arabic" to "العربية",
    "Car & display compatibility" to "توافق السيارة والشاشات",
    "Understand which in-vehicle paths CarCast supports." to "تعرّف على طرق الاستخدام التي يدعمها CarCast داخل المركبة.",
    "COMPATIBILITY NOTE" to "ملاحظة التوافق",
    "Factory Android Auto displays are not generic screen receivers. CarCast cannot bypass Android Auto or inject arbitrary phone pixels into a vehicle factory display." to "شاشات Android Auto المثبتة من المصنع ليست مستقبلات عامة للشاشة. لا يستطيع كاركاست تجاوز Android Auto أو إدخال محتوى شاشة الهاتف إلى شاشة المركبة الأصلية.",
    "Supported paths" to "المسارات المدعومة",
    "Android-powered head unit or AI Box with CarCast Mirror installed in Receive mode." to "شاشة سيارة بنظام Android أو جهاز AI Box مثبت عليه CarCast Mirror في وضع الاستقبال.",
    "Smart TV or infotainment browser using zero-install TV Browser Mode." to "تلفاز ذكي أو متصفح شاشة سيارة باستخدام وضع متصفح التلفاز بدون تثبيت.",
    "External Miracast or Google Cast hardware via System Cast handoff." to "جهاز Miracast أو Google Cast خارجي عبر أداة بث النظام في Android.",
    "Why can’t I see a receiver?" to "لماذا لا أرى مستقبلاً؟",
    "Keep the phone and receiver on the same Wi-Fi or mobile hotspot. If Wi-Fi isolation blocks discovery, scan the QR code on the Receive screen or tap Pair by Code / IP." to "أبقِ الهاتف والمستقبل على شبكة Wi-Fi أو نقطة الاتصال نفسها. إذا منع عزل الشبكة الاكتشاف التلقائي، امسح رمز QR في شاشة الاستقبال أو اضغط اقتران بالرمز / IP.",
    "Why is audio unavailable?" to "لماذا الصوت غير متاح؟",
    "Android playback capture supports eligible media and game audio on Android 10+. DRM-protected apps, calls, and microphone input are never captured. Turn off Share device audio for video-only." to "يدعم التقاط التشغيل في Android 10+ صوت الوسائط والألعاب المؤهلة فقط. لا يتم التقاط المحتوى المحمي بـ DRM أو المكالمات أو الميكروفون. عطّل مشاركة الصوت للبث بالفيديو فقط.",
    "How do I recover a failed session?" to "كيف أستعيد جلسة فاشلة؟",
    "Tap Stop or Reconnect, refresh the TV browser if needed, and approve the new session. Android requires a fresh screen-share approval for each session." to "اضغط إيقاف أو إعادة الاتصال، وحدّث متصفح التلفاز عند الحاجة، ثم وافق على الجلسة الجديدة. يتطلب Android موافقة جديدة لكل جلسة مشاركة شاشة.",
    "What data does CarCast handle?" to "ما البيانات التي يتعامل معها CarCast؟",
    "CarCast requires no account and operates no cloud media relay. Screen and audio streams stay encrypted on your local network. Idle device screens may show a Google Mobile Ads banner governed by regional consent; technical diagnostics stay in app-private storage until you tap Clear." to "لا يتطلب كاركاست حساباً ولا يشغّل مرحّلاً سحابياً للوسائط. يبقى بث الشاشة والصوت مشفّراً على شبكتك المحلية. قد تعرض الشاشات غير النشطة إعلاناً شريطياً من Google Mobile Ads وفق خيارات الموافقة الإقليمية، وتبقى بيانات التشخيص محلياً حتى تضغط مسح.",
    "Privacy & advertising" to "الخصوصية والإعلانات",
    "Privacy" to "الخصوصية",
    "Privacy policy" to "سياسة الخصوصية",
    "Open privacy policy" to "فتح سياسة الخصوصية",
    "Privacy options" to "خيارات الخصوصية",
    "Review or change the advertising privacy choices provided by Google's consent platform." to "راجع أو غيّر خيارات خصوصية الإعلانات التي توفرها منصة موافقة Google.",
    "Advertising privacy options are not currently required for this device or region." to "خيارات خصوصية الإعلانات غير مطلوبة حالياً لهذا الجهاز أو المنطقة.",
    "Limited banner ads may appear only on idle device screens. Ads are disabled during casting, receiver mode, approvals, and permission flows." to "قد تظهر إعلانات شريطية محدودة على شاشات الجهاز غير النشطة فقط. تُعطّل الإعلانات أثناء البث ووضع الاستقبال والموافقات وطلبات الأذونات.",
    "Ads are unavailable or not configured. Casting does not depend on advertising." to "الإعلانات غير متاحة أو غير مهيأة. لا يعتمد البث على الإعلانات.",

    // Diagnostics
    "Session health, receiver stats, and local debug report." to "حالة الجلسة وإحصاءات الاستقبال وتقرير التشخيص المحلي.",
    "Connection" to "الاتصال",
    "Video" to "الفيديو",
    "Network" to "الشبكة",
    "Audio" to "الصوت",
    "Native receiver" to "المستقبل المباشر",
    "Protocol" to "البروتوكول",
    "State" to "الحالة",
    "Receiver" to "المستقبل",
    "Codec" to "الترميز",
    "Capture resolution" to "دقة الالتقاط",
    "Sent resolution" to "الدقة المرسلة",
    "FPS" to "الإطارات/ثانية",
    "Encoded FPS" to "الإطارات المشفّرة/ثانية",
    "Quality limitation" to "قيد الجودة",
    "Bytes/sec" to "بايت/ثانية",
    "Frames sent" to "الإطارات المرسلة",
    "ICE state" to "حالة ICE",
    "Selected candidate pair" to "زوج المرشحين المحدد",
    "Local candidate type" to "نوع المرشح المحلي",
    "Remote candidate type" to "نوع المرشح البعيد",
    "RTT" to "زمن الاستجابة",
    "Packets lost" to "الحزم المفقودة",
    "Available outgoing bitrate" to "معدل البت الصادر المتاح",
    "Audio track" to "مسار الصوت",
    "Audio source" to "مصدر الصوت",
    "Audio codec" to "ترميز الصوت",
    "Audio sample rate" to "معدل عينات الصوت",
    "Audio channels" to "قنوات الصوت",
    "Audio bytes sent" to "بايتات الصوت المرسلة",
    "Audio packets sent" to "حزم الصوت المرسلة",
    "Discovery state" to "حالة الاكتشاف",
    "Signaling state" to "حالة الإشارات",
    "WebRTC state" to "حالة WebRTC",
    "Last disconnect" to "آخر سبب انقطاع",
    "Browser receiver debug" to "تشخيص مستقبل المتصفح",
    "Last successful stage" to "آخر مرحلة ناجحة",
    "Last error stage" to "آخر مرحلة بها خطأ",
    "Exception" to "الاستثناء",
    "Message" to "الرسالة",
    "Previous CarCast session crashed." to "تعطلت جلسة كاركاست السابقة.",
    "COPY DEBUG REPORT" to "نسخ تقرير التشخيص",
    "REPORT COPIED" to "تم نسخ التقرير",
    "CLEAR" to "مسح",
    "CLEARED" to "تم المسح",
    "Missing" to "مفقود",
    "None reported" to "لم يتم الإبلاغ عن شيء",
    "None" to "لا يوجد",
    "Unavailable" to "غير متاح"
)

@Composable
fun A(text: String): String = if (LocalArabic.current) arabicTranslations[text] ?: text else text

@Composable
fun formatFoundBadge(count: Int): String =
    if (LocalArabic.current) "$count متاح" else "$count READY"

@Composable
fun formatWantsToCast(sender: String): String =
    if (LocalArabic.current) "يريد $sender بدء البث" else "$sender wants to cast"

@Composable
fun formatNativeCastTitle(phase: NativeCastPhase, receiverName: String?, cancelled: Boolean): String {
    val target = receiverName ?: if (LocalArabic.current) "المستقبل" else "receiver"
    return if (LocalArabic.current) {
        when {
            cancelled -> "تم إلغاء مشاركة الشاشة"
            phase == NativeCastPhase.FAILED -> "تعذر بدء البث"
            phase == NativeCastPhase.CONNECTED -> "جارٍ البث إلى $target"
            else -> "جارٍ الاتصال بـ $target"
        }
    } else {
        when {
            cancelled -> "Screen sharing cancelled"
            phase == NativeCastPhase.FAILED -> "Couldn’t start casting"
            phase == NativeCastPhase.CONNECTED -> "Casting to $target"
            else -> "Connecting to $target"
        }
    }
}

@Composable
fun translateReceiverStatus(status: String): String {
    if (!LocalArabic.current) return status
    return when (status) {
        "Stopped" -> "متوقف"
        "Starting" -> "جارٍ البدء"
        "Ready to receive" -> "جاهز للاستقبال"
        "Approval required" -> "بانتظار الموافقة"
        "Connecting" -> "جارٍ الاتصال"
        "Connected" -> "متصل"
        "Failed" -> "فشل"
        else -> arabicTranslations[status] ?: status
    }
}

@Composable
fun translateAudioStatus(rawStatus: String): String {
    val cleaned = rawStatus.removePrefix("Audio:").trim()
    if (!LocalArabic.current) return cleaned
    return when {
        cleaned.equals("Waiting for permission", true) -> "بانتظار الإذن"
        cleaned.equals("Initializing", true) -> "جارٍ التهيئة"
        cleaned.equals("Capturing device playback", true) || cleaned.contains("WebRTC track connected", true) -> "يلتقط صوت تشغيل الجهاز"
        cleaned.contains("Disabled", true) -> "معطّل — فيديو فقط"
        cleaned.contains("Restart session", true) -> "أعد بدء الجلسة لتفعيل الصوت"
        cleaned.contains("permission denied", true) -> "غير متاح — تم رفض الإذن (فيديو فقط)"
        cleaned.contains("Android 10", true) -> "غير متاح — يتطلب Android 10 أو أحدث"
        cleaned.startsWith("Unavailable", true) -> "غير متاح — فيديو فقط"
        else -> cleaned
    }
}

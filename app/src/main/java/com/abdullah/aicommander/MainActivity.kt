package com.abdullah.aicommander

import android.content.Intent
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Night = Color(0xFF050A18)
private val Panel = Color(0xFF101A32)
private val Cyan = Color(0xFF35D9FF)
private val Violet = Color(0xFF9B6BFF)
private val Muted = Color(0xFF9EACC8)

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("جاهز لاستقبال أوامرك")
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) handleCommand(spoken) { status = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("commander", MODE_PRIVATE)
        window.statusBarColor = android.graphics.Color.rgb(5, 10, 24)
        window.navigationBarColor = android.graphics.Color.rgb(5, 10, 24)
        setContent {
            CommanderTheme {
                var showIntro by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) {
                    delay(1900)
                    showIntro = false
                }
                if (showIntro) {
                    IntroScreen()
                } else {
                    var input by remember { mutableStateOf("") }
                    var autoAccept by remember { mutableStateOf(prefs.getBoolean("auto_accept_baly", false)) }
                    CommanderHome(
                        status = status,
                        input = input,
                        onInputChange = { input = it },
                        autoAccept = autoAccept,
                        onAutoAcceptChange = {
                            autoAccept = it
                            prefs.edit().putBoolean("auto_accept_baly", it).apply()
                            status = if (it) "تم تشغيل مراقبة بَلي" else "تم إيقاف القبول التلقائي"
                        },
                        onSend = {
                            if (input.isNotBlank()) handleCommand(input) { status = it }
                            input = ""
                        },
                        onListen = { listen() },
                        onAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        onStartDots = {
                            if (!Settings.canDrawOverlays(this@MainActivity)) {
                                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                                status = "اسمح بالظهور فوق التطبيقات، ثم ارجع واضغط تشغيل النقطتين"
                            } else if (CommanderAccessibilityService.active == null) {
                                status = "فعّل خدمة إمكانية الوصول أولاً حتى تتمكن النقطتان من قراءة الشاشة"
                            } else {
                                startService(Intent(this@MainActivity, FloatingDotsService::class.java))
                                status = "بدأت مراقبة الشاشة بالنقطتين"
                            }
                        },
                        onStopDots = {
                            stopService(Intent(this@MainActivity, FloatingDotsService::class.java))
                            status = "تم إيقاف النقطتين"
                        },
                        onCommand = { command -> handleCommand(command) { status = it } }
                    )
                }
            }
        }
    }

    private fun listen() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-IQ")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "احچي أمرك")
        }
        try { speech.launch(intent) } catch (_: Exception) { status = "خدمة الإملاء الصوتي غير متاحة" }
    }

    private fun handleCommand(raw: String, report: (String) -> Unit) {
        val c = raw.trim().lowercase()
        when {
            c.contains("رجوع") || c == "back" ->
                report(if (CommanderAccessibilityService.active?.performGlobalAction(AccessibilityServiceCompat.BACK) == true) "تم تنفيذ الرجوع" else "فعّل صلاحية إمكانية الوصول أولاً")
            c.contains("الرئيسية") || c.contains("هوم") ->
                report(if (CommanderAccessibilityService.active?.performGlobalAction(AccessibilityServiceCompat.HOME) == true) "تم فتح الرئيسية" else "فعّل صلاحية إمكانية الوصول أولاً")
            c.contains("انزل") || c.contains("اسفل") || c.contains("scroll") ->
                report(if (CommanderAccessibilityService.active?.scrollDown() == true) "تم التمرير" else "تعذر التمرير في الشاشة الحالية")
            c.contains("افتح") -> {
                val pkg = when {
                    c.contains("إعداد") -> "com.android.settings"
                    c.contains("كاميرا") -> "com.google.android.GoogleCamera"
                    c.contains("واتساب") -> "com.whatsapp"
                    c.contains("يوتيوب") -> "com.google.android.youtube"
                    c.contains("خرائط") || c.contains("ويز") -> "com.google.android.apps.maps"
                    else -> null
                }
                if (pkg == null) report("حالياً الأوامر المدعومة: الإعدادات والكاميرا وواتساب ويوتيوب والخرائط.")
                else try {
                    val launch = packageManager.getLaunchIntentForPackage(pkg)
                    if (launch == null) report("التطبيق غير مثبت أو غير متاح.")
                    else { startActivity(launch); report("تم فتح التطبيق.") }
                } catch (_: Exception) { report("تعذر فتح التطبيق.") }
            }
            else -> report("استلمت أمرك: $raw. هذا الأمر غير مدعوم في النسخة الأولية.")
        }
    }
}

@Composable
private fun CommanderTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Cyan,
        secondary = Violet,
        background = Night,
        surface = Panel,
        onPrimary = Night,
        onBackground = Color.White,
        onSurface = Color.White
    )
    MaterialTheme(colorScheme = colors, typography = Typography(), content = content)
}

@Composable
private fun IntroScreen() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF020611), Color(0xFF0B1530), Color(0xFF09051B)))
        ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(
                Modifier.size(142.dp).shadow(28.dp, CircleShape)
                    .background(Brush.linearGradient(listOf(Cyan, Violet)), CircleShape)
                    .padding(3.dp).background(Night, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text("A", fontSize = 92.sp, fontWeight = FontWeight.Black,
                    color = Cyan, letterSpacing = (-7).sp)
            }
            Text("AI COMMANDER", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold,
                color = Color.White, letterSpacing = 2.sp)
            Text("قائدك الذكي", fontSize = 20.sp, color = Cyan, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(color = Violet, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
            Text("جاري تحضير مساعدك...", color = Muted, fontSize = 13.sp)
        }
        Text("الإصدار الذكي", color = Color(0xFF647493), modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 34.dp))
    }
}

@Composable
private fun CommanderHome(
    status: String,
    input: String,
    onInputChange: (String) -> Unit,
    autoAccept: Boolean,
    onAutoAcceptChange: (Boolean) -> Unit,
    onSend: () -> Unit,
    onListen: () -> Unit,
    onAccessibility: () -> Unit,
    onStartDots: () -> Unit,
    onStopDots: () -> Unit,
    onCommand: (String) -> Unit
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = Color(0xFF0B1429),
                drawerContentColor = Color.White
            ) {
                Spacer(Modifier.height(28.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(Modifier.size(48.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("AI COMMANDER", fontWeight = FontWeight.Bold, color = Cyan)
                        Text("قائدك الذكي", color = Muted, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(26.dp))
                listOf(
                    Triple("الرئيسية", Icons.Default.Home, true),
                    Triple("الأوامر الجاهزة", Icons.Default.Bolt, false),
                    Triple("الأتمتة والمهام", Icons.Default.AutoAwesome, false),
                    Triple("الأدوات المساعدة", Icons.Default.Build, false),
                    Triple("إدارة التطبيقات", Icons.Default.Apps, false),
                    Triple("الملفات", Icons.Default.Folder, false),
                    Triple("الإعدادات", Icons.Default.Settings, false),
                    Triple("حول التطبيق", Icons.Default.Info, false)
                ).forEach { item ->
                    NavigationDrawerItem(
                        label = { Text(item.first) },
                        icon = { Icon(item.second, null) },
                        selected = item.third,
                        onClick = { scope.launch { drawerState.close() } },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = Color(0xFF142B50),
                            selectedTextColor = Cyan,
                            selectedIconColor = Cyan,
                            unselectedTextColor = Color.White,
                            unselectedIconColor = Muted
                        )
                    )
                }
                Spacer(Modifier.weight(1f))
                Text("AI Commander • محلي وآمن", color = Muted, fontSize = 11.sp,
                    modifier = Modifier.padding(20.dp))
            }
        }
    ) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Night, Color(0xFF0A1530), Color(0xFF080D1D)))
            )
        ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(Icons.Default.Menu, contentDescription = "القائمة", tint = Color.White)
                    }
                    BrandMark(Modifier.size(42.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("AI COMMANDER", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                        Text("قائدك الذكي", color = Cyan, fontSize = 11.sp)
                    }
                    Surface(shape = CircleShape, color = Color(0xFF10362F), border = BorderStroke(1.dp, Color(0xFF00D69A))) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).background(Color(0xFF00D69A), CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text("نشط", color = Color(0xFF75EBC7), fontSize = 11.sp)
                        }
                    }
                }

                Column(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("مرحباً بك 👋", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("كيف يمكنني مساعدتك اليوم؟", color = Muted, fontSize = 14.sp)
                }

                Surface(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    color = Color(0xFF0C1830),
                    border = BorderStroke(1.dp, Color(0xFF234A78))
                ) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(132.dp).shadow(18.dp, CircleShape)
                                .background(Brush.linearGradient(listOf(Cyan, Violet)), CircleShape)
                                .padding(3.dp).background(Color(0xFF10152D), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = "التحكم الصوتي", tint = Color.White, modifier = Modifier.size(54.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("تحكم بصوتك", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("اضغط على الميكروفون وتحدث بأمرك", color = Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onListen, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF12658A))) {
                            Icon(Icons.Default.GraphicEq, null)
                            Spacer(Modifier.width(8.dp))
                            Text("ابدأ التحدث")
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = onInputChange,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("اكتب أمرك هنا...", color = Muted) },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Cyan,
                            unfocusedBorderColor = Color(0xFF29466C),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = Cyan
                        )
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = onSend,
                        modifier = Modifier.size(54.dp).background(Brush.linearGradient(listOf(Cyan, Violet)), RoundedCornerShape(17.dp))
                    ) {
                        Icon(Icons.Default.Send, contentDescription = "تنفيذ الأمر", tint = Night)
                    }
                }

                Text("مركز التحكم", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FeatureTile("التطبيقات", Icons.Default.Apps, Modifier.weight(1f))
                    FeatureTile("الأوامر", Icons.Default.Terminal, Modifier.weight(1f))
                    FeatureTile("الأدوات", Icons.Default.Build, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FeatureTile("الملفات", Icons.Default.Folder, Modifier.weight(1f))
                    FeatureTile("الأتمتة", Icons.Default.AutoAwesome, Modifier.weight(1f))
                    FeatureTile("الإعدادات", Icons.Default.Settings, Modifier.weight(1f))
                }

                NetworkStatusCard()

                SectionCard(title = "حالة المساعد", icon = Icons.Default.Verified) {
                    Text(status, color = Cyan, fontWeight = FontWeight.SemiBold)
                }

                SectionCard(title = "أتمتة رحلات بَلي", icon = Icons.Default.Bolt) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("القبول التلقائي", color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(if (autoAccept) "مفعّل — يراقب بطاقة الرحلة ثم زر القبول" else "متوقف حالياً", color = Muted, fontSize = 12.sp)
                        }
                        Switch(checked = autoAccept, onCheckedChange = onAutoAcceptChange)
                    }
                    Text("تنبيه: قد يقبل أي رحلة تظهر في صفحة بين المحافظات. راقب التطبيق وأوقف الميزة متى شئت.",
                        color = Color(0xFFFFC36A), fontSize = 11.sp)
                }

                SectionCard(title = "أدوات التحكم بالشاشة", icon = Icons.Default.Tune) {
                    Button(onClick = onAccessibility, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF173B61))) {
                        Icon(Icons.Default.Security, null)
                        Spacer(Modifier.width(8.dp))
                        Text("إعداد صلاحية التحكم بالشاشة")
                    }
                    Button(onClick = onStartDots, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF12658A))) {
                        Icon(Icons.Default.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text("تشغيل النقطتين العائمتين")
                    }
                    OutlinedButton(onClick = onStopDots, modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, Violet)) {
                        Icon(Icons.Default.Stop, null)
                        Spacer(Modifier.width(8.dp))
                        Text("إيقاف النقطتين")
                    }
                    Text("ضع كل دائرة فوق المنطقة التي تريد مراقبتها. الخضراء تنفذ نقرة، والحمراء ضغطة 5 ثوانٍ عند تغير المنطقة أسفلها.",
                        color = Muted, fontSize = 11.sp)
                }

                SectionCard(title = "أوامر سريعة", icon = Icons.Default.Bolt) {
                    listOf("افتح الإعدادات", "افتح الكاميرا", "افتح واتساب", "افتح يوتيوب", "رجوع", "الرئيسية", "انزل للأسفل").forEach { sample ->
                        OutlinedButton(onClick = { onCommand(sample) }, modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, Color(0xFF29466C))) {
                            Text(sample, color = Color.White)
                        }
                    }
                }
                Text("يعمل المساعد محلياً دون اتصال ذكاء اصطناعي. تعتمد مراقبة بَلي على النصوص التي يتيحها التطبيق لخدمة إمكانية الوصول.",
                    color = Color(0xFF7383A3), fontSize = 11.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp))
            }
        }
    }
}


@Composable
private fun NetworkStatusCard() {
    val context = LocalContext.current
    var networkState by remember { mutableStateOf("جارٍ فحص الاتصال") }
    var networkDetail by remember { mutableStateOf("يتم تحديث الحالة كل 5 ثوانٍ") }
    var connected by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = manager.activeNetwork
            val capabilities = network?.let { manager.getNetworkCapabilities(it) }
            connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val wifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            val mobile = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            networkState = when {
                !connected -> "لا يوجد اتصال بالإنترنت"
                wifi -> "متصل عبر Wi-Fi"
                mobile -> "متصل عبر بيانات الهاتف"
                else -> "متصل بالإنترنت"
            }
            networkDetail = if (connected) "الاتصال متاح للتطبيقات" else "تحقق من الشبكة أو بيانات الهاتف"
            delay(5000)
        }
    }

    SectionCard(title = "مراقبة الإنترنت", icon = Icons.Default.Wifi) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(networkState, color = if (connected) Color(0xFF75EBC7) else Color(0xFFFFC36A),
                    fontWeight = FontWeight.SemiBold)
                Text(networkDetail, color = Muted, fontSize = 12.sp)
            }
            Icon(
                if (connected) Icons.Default.Wifi else Icons.Default.WifiOff,
                contentDescription = null,
                tint = if (connected) Color(0xFF75EBC7) else Color(0xFFFFC36A),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun BrandMark(modifier: Modifier = Modifier) {
    Box(modifier.shadow(10.dp, CircleShape).background(Brush.linearGradient(listOf(Cyan, Violet)), CircleShape)
        .padding(2.dp).background(Night, CircleShape), contentAlignment = Alignment.Center) {
        Text("A", color = Cyan, fontWeight = FontWeight.Black, fontSize = 27.sp)
    }
}

@Composable
private fun FeatureTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Surface(
        modifier,
        shape = RoundedCornerShape(18.dp),
        color = Panel,
        border = BorderStroke(1.dp, Color(0xFF29466C))
    ) {
        Column(Modifier.padding(vertical = 16.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = label, tint = if (label == "الأوامر") Violet else Cyan, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(8.dp))
            Text(label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xE6101A32),
        border = BorderStroke(1.dp, Color(0xFF263F65))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = Cyan)
                Spacer(Modifier.width(9.dp))
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            content()
        }
    }
}

private object AccessibilityServiceCompat {
    const val BACK = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
    const val HOME = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
}

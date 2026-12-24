package com.abdullah.aicommander

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private var status by mutableStateOf("جاهز لاستقبال أوامرك")
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) handleCommand(spoken) { status = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("commander", MODE_PRIVATE)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                var input by remember { mutableStateOf("") }
                var autoAccept by remember { mutableStateOf(prefs.getBoolean("auto_accept_baly", false)) }
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("AI Commander", style = MaterialTheme.typography.headlineLarge)
                    Text("مساعدك للتحكم المحلي بالجهاز")
                    Card { Column(Modifier.padding(16.dp)) {
                        Text("حالة المساعد")
                        Text(status, color = MaterialTheme.colorScheme.primary)
                    } }
                    Card {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("القبول التلقائي لرحلات بَلي", style = MaterialTheme.typography.titleMedium)
                                    Text(if (autoAccept) "مفعّل: سيراقب شاشة بَلي ويحاول فتح بطاقة الرحلة ثم ضغط قبول 3 ثوانٍ." else "متوقف")
                                }
                                Switch(checked = autoAccept, onCheckedChange = {
                                    autoAccept = it
                                    prefs.edit().putBoolean("auto_accept_baly", it).apply()
                                    status = if (it) "تم تشغيل مراقبة بَلي" else "تم إيقاف القبول التلقائي"
                                })
                            }
                            Text(
                                "تنبيه: عند التفعيل قد يقبل أي رحلة تظهر في صفحة بين المحافظات. راقب التطبيق وأوقف الميزة متى شئت.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    OutlinedTextField(
                        value = input, onValueChange = { input = it },
                        label = { Text("اكتب أمرك بالعربي") }, modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { handleCommand(input) { status = it }; input = "" }, modifier = Modifier.weight(1f)) {
                            Text("تنفيذ")
                        }
                        OutlinedButton(onClick = { listen() }) {
                            Icon(Icons.Default.Mic, contentDescription = "صوت")
                        }
                    }
                    Button(
                        onClick = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("إعداد صلاحية التحكم بالشاشة") }

                    Button(
                        onClick = {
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
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("تشغيل النقطتين العائمتين") }
                    OutlinedButton(
                        onClick = {
                            stopService(Intent(this@MainActivity, FloatingDotsService::class.java))
                            status = "تم إيقاف النقطتين"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("إيقاف النقطتين") }
                    Text("ضع كل دائرة فوق المنطقة التي تريد مراقبتها. الخضراء تنفذ نقرة، والحمراء ضغطة 5 ثوانٍ عند تغير المنطقة أسفلها.")
                    Text("أوامر تجريبية")
                    listOf("افتح الإعدادات", "افتح الكاميرا", "افتح واتساب", "افتح يوتيوب", "رجوع", "الرئيسية", "انزل للأسفل").forEach { sample ->
                        OutlinedButton(
                            onClick = { handleCommand(sample) { status = it } },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(sample) }
                    }
                    Text("العمل محلياً دون اتصال ذكاء اصطناعي. تعتمد مراقبة بَلي على النصوص التي يتيحها التطبيق لخدمة إمكانية الوصول، وقد تحتاج ضبطاً بعد الاختبار.")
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

private object AccessibilityServiceCompat {
    const val BACK = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
    const val HOME = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
}
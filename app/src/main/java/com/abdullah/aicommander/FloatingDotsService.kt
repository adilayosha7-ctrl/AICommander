package com.abdullah.aicommander

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.Button
import android.widget.Toast
import kotlin.math.abs

class FloatingDotsService : Service() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var green: TextView? = null
    private var red: TextView? = null
    private var greenParams: WindowManager.LayoutParams? = null
    private var redParams: WindowManager.LayoutParams? = null
    private var controlPanel: LinearLayout? = null
    private var monitoringEnabled = false
    private var greenCompleted = false
    private var redCompleted = false
    private var previousGreen: IntArray? = null
    private var previousRed: IntArray? = null
    private var busy = false
    private var lastGreen = 0L
    private var lastRed = 0L
    private val dotSize by lazy { (48 * resources.displayMetrics.density).toInt() }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        addDot(true)
        addDot(false)
        addControlPanel()
        handler.post(scanLoop)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) stopSelf()
        return START_NOT_STICKY
    }

    private fun addDot(isGreen: Boolean) {
        val dot = TextView(this).apply {
            text = if (isGreen) "●" else "●"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (isGreen) Color.rgb(22, 163, 74) else Color.rgb(220, 38, 38))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.WHITE)
            }
            alpha = 0.88f
            elevation = 12f
        }
        val pref = getSharedPreferences("dots", MODE_PRIVATE)
        val x = pref.getInt(if (isGreen) "green_x" else "red_x", if (isGreen) 60 else 150)
        val y = pref.getInt(if (isGreen) "green_y" else "red_y", 350)
        val params = WindowManager.LayoutParams(
            dotSize, dotSize, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; this.x = x; this.y = y }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        dot.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    wm.updateViewLayout(dot, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    pref.edit().putInt(if (isGreen) "green_x" else "red_x", params.x)
                        .putInt(if (isGreen) "green_y" else "red_y", params.y).apply()
                    true
                }
                else -> true
            }
        }
        wm.addView(dot, params)
        if (isGreen) { green = dot; greenParams = params } else { red = dot; redParams = params }
    }


    private fun addControlPanel() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(8, 6, 8, 6)
            background = GradientDrawable().apply {
                setColor(Color.rgb(45, 45, 52))
                cornerRadius = 24f
                setStroke(2, Color.WHITE)
            }
            elevation = 16f
        }
        val start = Button(this).apply {
            text = "تشغيل"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(22, 130, 65))
            setOnClickListener {
                monitoringEnabled = true
                greenCompleted = false
                redCompleted = false
                previousGreen = null
                previousRed = null
                text = "يعمل"
            }
        }
        val stop = Button(this).apply {
            text = "إيقاف"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(180, 45, 45))
            setOnClickListener {
                monitoringEnabled = false
                greenCompleted = false
                redCompleted = false
                previousGreen = null
                previousRed = null
                text = "متوقف"
                start.text = "تشغيل"
            }
        }
        panel.addView(start, LinearLayout.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT))
        panel.addView(stop, LinearLayout.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT))
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = (90 * resources.displayMetrics.density).toInt() }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        panel.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; startX = params.x; startY = params.y; false }
                MotionEvent.ACTION_MOVE -> { params.x = startX + (event.rawX-downX).toInt(); params.y = startY + (event.rawY-downY).toInt(); wm.updateViewLayout(panel, params); true }
                else -> false
            }
        }
        wm.addView(panel, params)
        controlPanel = panel
    }

    private val scanLoop = object : Runnable {
        override fun run() {
            val access = CommanderAccessibilityService.active
            if (!monitoringEnabled || access == null || busy) { handler.postDelayed(this, 400); return }
            busy = true
            access.captureForDots { bitmap ->
                try {
                    if (bitmap != null) {
                        if (!greenCompleted) checkGreen(bitmap)
                        else if (!redCompleted) checkRed(bitmap)
                        bitmap.recycle()
                    }
                } finally {
                    busy = false
                    handler.postDelayed(this, 150)
                }
            }
        }
    }


    private fun executeGreenFirstTap() {
        val p = greenParams ?: return
        val x = (p.x + dotSize / 2).toFloat()
        val y = (p.y + dotSize / 2 + (60 * resources.displayMetrics.density).toInt()).toFloat()
        green?.visibility = View.INVISIBLE
        alertPress("النقطة الخضراء: تم تنفيذ الضغطة الأولى")
        handler.postDelayed({
            CommanderAccessibilityService.active?.runDotGesture(x, y, 100L)
            handler.postDelayed({ green?.visibility = View.VISIBLE }, 250L)
        }, 120L)
    }

    // Count the blue/yellow pixels belonging to Baly's empty-state illustration.
    // The illustration sits around the middle of the screen, below the filters.
    private fun placeholderImagePixelCount(bitmap: Bitmap): Int {
        val left = (bitmap.width * 0.22f).toInt().coerceIn(0, bitmap.width - 1)
        val right = (bitmap.width * 0.78f).toInt().coerceIn(left + 1, bitmap.width)
        val top = (bitmap.height * 0.32f).toInt().coerceIn(0, bitmap.height - 1)
        val bottom = (bitmap.height * 0.57f).toInt().coerceIn(top + 1, bitmap.height)
        var count = 0
        val stepX = 4
        val stepY = 4
        for (y in top until bottom step stepY) {
            for (x in left until right step stepX) {
                val color = bitmap.getPixel(x, y)
                val red = Color.red(color)
                val green = Color.green(color)
                val blue = Color.blue(color)
                val isBlueIllustration = blue > 105 && blue > red + 35 && blue > green + 8
                val isYellowIllustration = red > 150 && green > 125 && blue < 155 &&
                    red > blue + 35 && green > blue + 20
                if (isBlueIllustration || isYellowIllustration) count++
            }
        }
        return count
    }

    // Red watches the rectangle immediately below its marker, where the blue button appears.
    private fun regionSample(bitmap: Bitmap, p: WindowManager.LayoutParams): IntArray? {
        val cx = p.x + dotSize / 2
        val cy = p.y + dotSize / 2 + (60 * resources.displayMetrics.density).toInt()
        val left = (cx - 52).coerceIn(0, bitmap.width - 1)
        val right = (cx + 52).coerceIn(1, bitmap.width)
        val boundedTop = (cy - 24).coerceIn(0, bitmap.height - 1)
        val bottom = (cy + 64).coerceIn(1, bitmap.height)
        if (right <= left || bottom <= boundedTop) return null
        val sample = IntArray(64)
        var k = 0
        for (gy in 0 until 8) for (gx in 0 until 8) {
            val px = left + (right - left - 1) * gx / 8
            val py = boundedTop + (bottom - boundedTop - 1) * gy / 8
            sample[k++] = bitmap.getPixel(px, py)
        }
        return sample
    }

    private fun hasChanged(previous: IntArray?, sample: IntArray): Boolean {
        if (previous == null) return false
        var changed = 0
        for (i in sample.indices) {
            val a = previous[i]; val b = sample[i]
            val delta = abs(Color.red(a)-Color.red(b)) + abs(Color.green(a)-Color.green(b)) + abs(Color.blue(a)-Color.blue(b))
            if (delta > 95) changed++
        }
        return changed >= 12
    }

    private fun alertPress(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        SmartAlertSound.play(this)
    }

    private fun checkGreen(bitmap: Bitmap) {
        val p = greenParams ?: return
        val currentIllustrationPixels = placeholderImagePixelCount(bitmap)
        val previousIllustrationPixels = previousGreen?.firstOrNull() ?: run {
            previousGreen = intArrayOf(currentIllustrationPixels)
            return
        }

        // Trigger only when the blue/yellow empty-state picture that was
        // visible before has disappeared, not on arbitrary screen changes.
        val disappeared = previousIllustrationPixels >= 18 &&
            currentIllustrationPixels < (previousIllustrationPixels * 0.35f).toInt()
        if (!disappeared || System.currentTimeMillis() - lastGreen < 700L) {
            previousGreen = intArrayOf(currentIllustrationPixels)
            return
        }

        lastGreen = System.currentTimeMillis()
        greenCompleted = true
        previousGreen = null
        val x = (p.x + dotSize / 2).toFloat()
        val y = (p.y + dotSize / 2 + (60 * resources.displayMetrics.density).toInt()).toFloat()
        green?.visibility = View.INVISIBLE
        alertPress("النقطة الخضراء: اختفت صورة الانتظار، تنفيذ الضغطة")
        handler.postDelayed({
            CommanderAccessibilityService.active?.runDotGesture(x, y, 100L)
            handler.postDelayed({ green?.visibility = View.VISIBLE }, 180L)
        }, 30L)
    }

    private fun checkRed(bitmap: Bitmap) {
        val p = redParams ?: return
        val sample = regionSample(bitmap, p) ?: return
        // The red dot is armed only after green has completed. It waits for the
        // blue/navy accept button to appear directly under the red marker.
        var bluePixels = 0
        for (color in sample) {
            val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
            if (b > r + 18 && b > g + 12 && b > 35) bluePixels++
        }
        if (bluePixels < 8 || System.currentTimeMillis() - lastRed < 500) return

        lastRed = System.currentTimeMillis()
        redCompleted = true
        previousRed = null
        val x = (p.x + dotSize / 2).toFloat()
        // Press the blue button area below the red marker.
        val y = (p.y + dotSize / 2 + (60 * resources.displayMetrics.density).toInt()).toFloat()
        red?.visibility = View.INVISIBLE
        alertPress("النقطة الحمراء: ضغط مطوّل على الزر الأزرق")
        handler.postDelayed({
            CommanderAccessibilityService.active?.runDotGesture(x, y, 5000L)
            handler.postDelayed({ red?.visibility = View.VISIBLE }, 5100L)
        }, 40L)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        green?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        red?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        controlPanel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        controlPanel = null
        green = null; red = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object { const val ACTION_STOP = "com.abdullah.aicommander.STOP_DOTS" }
}
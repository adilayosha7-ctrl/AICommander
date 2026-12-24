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
            if (!monitoringEnabled || access == null || busy) { handler.postDelayed(this, 1000); return }
            busy = true
            access.captureForDots { bitmap ->
                try {
                    if (bitmap != null) {
                        checkDot(bitmap, true)
                        checkDot(bitmap, false)
                        bitmap.recycle()
                    }
                } finally {
                    busy = false
                    handler.postDelayed(this, 850)
                }
            }
        }
    }

    private fun checkDot(bitmap: Bitmap, isGreen: Boolean) {
        val p = if (isGreen) greenParams else redParams
        val view = if (isGreen) green else red
        if (p == null || view == null) return
        val cx = p.x + dotSize / 2
        val top = p.y + dotSize + 5
        val left = (cx - 48).coerceIn(0, bitmap.width - 1)
        val right = (cx + 48).coerceIn(1, bitmap.width)
        val bottom = (top + 92).coerceIn(1, bitmap.height)
        val y0 = top.coerceIn(0, bitmap.height - 1)
        if (right <= left || bottom <= y0) return
        val sample = IntArray(64)
        var k = 0
        for (gy in 0 until 8) for (gx in 0 until 8) {
            val px = left + (right - left - 1) * gx / 8
            val py = y0 + (bottom - y0 - 1) * gy / 8
            sample[k++] = bitmap.getPixel(px, py)
        }
        val previous = if (isGreen) previousGreen else previousRed
        if (isGreen) previousGreen = sample else previousRed = sample
        if (previous == null) return
        var changed = 0
        for (i in sample.indices) {
            val a = previous[i]; val b = sample[i]
            val delta = abs(Color.red(a)-Color.red(b)) + abs(Color.green(a)-Color.green(b)) + abs(Color.blue(a)-Color.blue(b))
            if (delta > 95) changed++
        }
        val now = System.currentTimeMillis()
        val last = if (isGreen) lastGreen else lastRed
        if (changed >= 12 && now - last > 3500) {
            if (isGreen) lastGreen = now else lastRed = now
            if (isGreen) previousGreen = null else previousRed = null
            val tapX = cx.toFloat()
            val tapY = (y0 + (bottom - y0) / 2).toFloat()
            view.visibility = View.INVISIBLE
            handler.postDelayed({
                CommanderAccessibilityService.active?.runDotGesture(tapX, tapY, if (isGreen) 90L else 5000L)
                handler.postDelayed({ view.visibility = View.VISIBLE }, if (isGreen) 250L else 5100L)
            }, 100)
        }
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
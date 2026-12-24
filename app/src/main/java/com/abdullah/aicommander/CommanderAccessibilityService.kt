package com.abdullah.aicommander

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Bitmap
import android.view.Display
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class CommanderAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var cardTapInProgress = false
    private var acceptInProgress = false
    private var lastCardTapAt = 0L
    private var sortMenuRequested = false
    private var latestSortSelected = false
    private var sortActionAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !autoAcceptEnabled()) return
        // Do not depend on the app's package name: Baly variants may use a different package ID.
        // The scanner itself verifies the visible intercity screen text before taking action.
        handler.removeCallbacks(scanRunnable)
        handler.postDelayed(scanRunnable, 350)
    }

    private val scanRunnable = Runnable { scanBalyScreen() }

    private fun autoAcceptEnabled(): Boolean =
        getSharedPreferences("commander", MODE_PRIVATE).getBoolean("auto_accept_baly", false)

    private fun resetScreenState() {
        cardTapInProgress = false
        acceptInProgress = false
        sortMenuRequested = false
        latestSortSelected = false
    }

    private fun isBalyScreen(): Boolean {
        val root = rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        val label = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { "" }
        return pkg.contains("baly", ignoreCase = true) ||
            label.contains("baly", ignoreCase = true) || label.contains("بلي")
    }

    private fun scanBalyScreen() {
        if (!autoAcceptEnabled()) return
        val root = rootInActiveWindow ?: return
        val texts = collectText(root)
        val allText = texts.joinToString(" ").lowercase()

        if (allText.contains("لا توجد طلبات حاليا") ||
            allText.contains("لا توجد طلبات حالياً") ||
            allText.contains("no requests")) {
            cardTapInProgress = false
            acceptInProgress = false
            return
        }

        val intercityScreen = allText.contains("طلبات بين المحافظات") ||
            allText.contains("بين المحافظات") || allText.contains("المحافظات")

        // Step 1: choose the newest-request sorting before interacting with ride cards.
        if (intercityScreen && !latestSortSelected) {
            val latestOption = findClickableForText(root, listOf("أحدث طلب", "احدث طلب", "الأحدث", "الاحدث", "الأحدث أولاً", "الاحدث اولا"))
            if (latestOption != null) {
                latestOption.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                latestSortSelected = true
                sortMenuRequested = false
                sortActionAt = System.currentTimeMillis()
                handler.postDelayed(scanRunnable, 700)
                return
            }

            val sortButton = findClickableForText(root, listOf("ترتيب"))
            if (!sortMenuRequested && sortButton != null) {
                sortMenuRequested = true
                sortActionAt = System.currentTimeMillis()
                sortButton.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                handler.postDelayed(scanRunnable, 650)
                return
            }

            // If the menu did not expose a recognizable latest option, do not guess or accept.
            if (sortMenuRequested && System.currentTimeMillis() - sortActionAt > 5000) {
                sortMenuRequested = false
            }
            return
        }

        // Step 2: if the details screen exposes an accept button, hold it for 3 seconds.
        val acceptNode = findClickableForText(root, listOf("قبول الرحلة", "قبول الطلب", "اقبل الرحلة"))
        if (acceptNode != null && !acceptInProgress) {
            val bounds = Rect()
            acceptNode.getBoundsInScreen(bounds)
            if (bounds.width() > 0 && bounds.height() > 0) {
                acceptInProgress = true
                performLongPress(bounds)
            }
            return
        }

        // Step 3: open the visible ride card with one tap.
        if (!intercityScreen || cardTapInProgress) return
        val now = System.currentTimeMillis()
        if (now - lastCardTapAt < 5000) return
        val card = findRideCard(root)
        if (card != null) {
            cardTapInProgress = true
            lastCardTapAt = now
            card.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            handler.postDelayed({
                cardTapInProgress = false
                scanBalyScreen()
            }, 900)
        }
    }

    private fun collectText(node: AccessibilityNodeInfo): List<String> {
        val result = mutableListOf<String>()
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let(result::add)
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(result::add)
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child -> result.addAll(collectText(child)) }
        }
        return result
    }

    private fun findClickableForText(root: AccessibilityNodeInfo, phrases: List<String>): AccessibilityNodeInfo? {
        fun walk(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            val ownText = ((node.text?.toString() ?: "") + " " +
                (node.contentDescription?.toString() ?: "")).lowercase()
            if (node.isVisibleToUser && phrases.any { ownText.contains(it.lowercase()) }) {
                if (node.isEnabled && node.isClickable) return node
                var parent = node.parent
                var depth = 0
                while (parent != null && depth < 5) {
                    if (parent.isVisibleToUser && parent.isEnabled && parent.isClickable) return parent
                    val next = parent.parent
                    parent.recycle()
                    parent = next
                    depth++
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = walk(child)
                if (found != null) return found
            }
            return null
        }
        return walk(root)
    }

    private fun findRideCard(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val screen = Rect()
        root.getBoundsInScreen(screen)
        val candidates = mutableListOf<Pair<AccessibilityNodeInfo, Int>>()
        fun walk(node: AccessibilityNodeInfo) {
            if (node.isVisibleToUser && node.isEnabled && node.isClickable) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val nodeText = collectText(node).joinToString(" ").lowercase()
                val hasText = nodeText.isNotBlank()
                val wideEnough = bounds.width() >= screen.width() * 0.62f
                val tallEnough = bounds.height() >= 70
                val excludesControls = nodeText.contains("ترتيب") ||
                    nodeText.contains("مدينة الوجهة") || nodeText.contains("فلتر") ||
                    nodeText.contains("أحدث طلب") || nodeText.contains("احدث طلب")
                if (hasText && wideEnough && tallEnough && !excludesControls) {
                    candidates.add(node to (bounds.width() * bounds.height()))
                }
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(::walk)
        }
        walk(root)
        return candidates.maxByOrNull { it.second }?.first
    }

    private fun performLongPress(bounds: Rect) {
        val path = Path().apply { moveTo(bounds.exactCenterX(), bounds.exactCenterY()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 3000))
            .build()
        val dispatched = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                handler.postDelayed({
                    acceptInProgress = false
                    val root = rootInActiveWindow ?: return@postDelayed
                    val remaining = findClickableForText(root, listOf("قبول الرحلة", "قبول الطلب", "اقبل الرحلة"))
                    if (remaining == null) cardTapInProgress = false
                }, 1000)
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                acceptInProgress = false
            }
        }, handler)
        if (!dispatched) acceptInProgress = false
    }

    override fun onInterrupt() {
        handler.removeCallbacksAndMessages(null)
        resetScreenState()
    }


    fun captureForDots(callback: (Bitmap?) -> Unit) {
        if (android.os.Build.VERSION.SDK_INT < 30) { callback(null); return }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val bitmap = try {
                        Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            ?.copy(Bitmap.Config.ARGB_8888, false)
                    } catch (_: Exception) { null }
                    result.hardwareBuffer.close()
                    callback(bitmap)
                }
                override fun onFailure(errorCode: Int) { callback(null) }
            })
        } catch (_: Exception) { callback(null) }
    }

    fun runDotGesture(x: Float, y: Float, holdMs: Long) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, holdMs))
            .build()
        dispatchGesture(gesture, null, handler)
    }

    fun clickText(target: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findClickableForText(root, listOf(target.lowercase())) ?: return false
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    fun scrollDown(): Boolean {
        val root = rootInActiveWindow ?: return false
        return root.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    companion object {
        @Volatile var active: CommanderAccessibilityService? = null
    }

    override fun onServiceConnected() { active = this }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        active = null
        super.onDestroy()
    }
}
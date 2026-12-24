package com.abdullah.aicommander

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !autoAcceptEnabled()) return
        if (!isBalyScreen()) {
            cardTapInProgress = false
            acceptInProgress = false
            return
        }
        handler.removeCallbacks(scanRunnable)
        handler.postDelayed(scanRunnable, 350)
    }

    private val scanRunnable = Runnable { scanBalyScreen() }

    private fun autoAcceptEnabled(): Boolean =
        getSharedPreferences("commander", MODE_PRIVATE).getBoolean("auto_accept_baly", false)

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
        if (!autoAcceptEnabled() || !isBalyScreen()) return
        val root = rootInActiveWindow ?: return
        val allText = collectText(root).joinToString(" ").lowercase()
        if (allText.contains("لا توجد طلبات حاليا") ||
            allText.contains("لا توجد طلبات حالياً") ||
            allText.contains("no requests")) {
            cardTapInProgress = false
            acceptInProgress = false
            return
        }

        val acceptNode = findTextNode(root, listOf("قبول الرحلة", "قبول الطلب", "اقبل الرحلة"))
        if (acceptNode != null && !acceptInProgress) {
            val bounds = Rect()
            acceptNode.getBoundsInScreen(bounds)
            if (bounds.width() > 0 && bounds.height() > 0) {
                acceptInProgress = true
                performLongPress(bounds)
            }
            return
        }

        val intercityScreen = allText.contains("طلبات بين المحافظات") ||
            allText.contains("بين المحافظات") || allText.contains("المحافظات")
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

    private fun findTextNode(node: AccessibilityNodeInfo, phrases: List<String>): AccessibilityNodeInfo? {
        val label = ((node.text?.toString() ?: "") + " " +
            (node.contentDescription?.toString() ?: "")).lowercase()
        if (node.isVisibleToUser && node.isEnabled && node.isClickable &&
            phrases.any { label.contains(it.lowercase()) }) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findTextNode(child, phrases)
            if (found != null) return found
        }
        return null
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
                    nodeText.contains("مدينة الوجهة") || nodeText.contains("فلتر")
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
                    val remaining = findTextNode(root, listOf("قبول الرحلة", "قبول الطلب", "اقبل الرحلة"))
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
        cardTapInProgress = false
        acceptInProgress = false
    }

    fun clickText(target: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findTextNode(root, listOf(target.lowercase())) ?: return false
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
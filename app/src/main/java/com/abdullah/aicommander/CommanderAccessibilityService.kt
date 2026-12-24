package com.abdullah.aicommander

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class CommanderAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun clickText(target: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return findAndClick(root, target.lowercase())
    }

    private fun findAndClick(node: AccessibilityNodeInfo, target: String): Boolean {
        val label = (node.text?.toString() ?: "") + " " + (node.contentDescription?.toString() ?: "")
        if (label.lowercase().contains(target) && node.isClickable && node.isEnabled) {
            return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (findAndClick(child, target)) return true
        }
        return false
    }

    fun scrollDown(): Boolean {
        val root = rootInActiveWindow ?: return false
        return root.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
    }

    companion object {
        @Volatile var active: CommanderAccessibilityService? = null
    }

    override fun onServiceConnected() { active = this }
    override fun onDestroy() { active = null; super.onDestroy() }
}

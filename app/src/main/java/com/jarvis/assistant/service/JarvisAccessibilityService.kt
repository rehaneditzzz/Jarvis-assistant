package com.jarvis.assistant.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Grants "advanced" control: global navigation actions, tap/swipe gestures,
 * and reading the current screen content. Must be enabled by the user in
 * Settings -> Accessibility.
 */
class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        super.onServiceConnected()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun global(action: Int): Boolean = performGlobalAction(action)

    fun tap(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x, y); lineTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 1))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 200))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    /**
     * WhatsApp chat me "Send" button dhoondh kar tap karta hai.
     * Message pehle se api.whatsapp.com link se type ho chuka hota hai.
     */
    fun clickWhatsAppSend(): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findSendButton(root)
        return if (target != null) {
            val ok = target.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            try { target.recycle() } catch (_: Exception) {}
            try { root.recycle() } catch (_: Exception) {}
            ok
        } else {
            try { root.recycle() } catch (_: Exception) {}
            false
        }
    }

    private fun findSendButton(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (node == null) return null
        val id = node.viewIdResourceName ?: ""
        val txt = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        if (id.endsWith(":id/send") || id.endsWith(":id/send_button") ||
            txt.equals("Send", true) || desc.equals("Send", true)
        ) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            val found = findSendButton(child)
            if (found != null) return found
            try { child?.recycle() } catch (_: Exception) {}
        }
        return null
    }

    fun readScreen(): String? {
        val root = rootInActiveWindow ?: return null
        val sb = StringBuilder()
        collectText(root, sb)
        root.recycle()
        return if (sb.isBlank()) null else sb.toString().take(2000)
    }

    private fun collectText(node: AccessibilityNodeInfo?, sb: StringBuilder) {
        if (node == null) return
        val t = node.text?.toString()
        val d = node.contentDescription?.toString()
        if (!t.isNullOrBlank()) sb.appendLine(t)
        if (!d.isNullOrBlank()) sb.appendLine(d)
        for (i in 0 until node.childCount) collectText(node.getChild(i), sb)
    }

    companion object {
        var instance: JarvisAccessibilityService? = null
    }
}

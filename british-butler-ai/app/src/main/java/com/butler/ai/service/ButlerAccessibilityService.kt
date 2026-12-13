package com.butler.ai.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ButlerAccessibilityService : AccessibilityService() {
    companion object {
        private var expected: String? = null
        private var deadline = 0L
        fun arm(text: String) { expected = text; deadline = System.currentTimeMillis() + 8000 }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val text = expected ?: return
        if (System.currentTimeMillis() > deadline) { expected = null; return }
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") return
        fun node(id: String): AccessibilityNodeInfo? = root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").firstOrNull()
        // Click only if the compose box holds exactly the requested message.
        if (node("entry")?.text?.toString() != text) return
        if (node("send")?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) expected = null
    }
    override fun onInterrupt() { expected = null }
}

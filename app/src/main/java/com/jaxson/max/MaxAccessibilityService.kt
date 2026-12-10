package com.jaxson.max

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Gives Max eyes and fingers: read the screen, tap, type, scroll, press back/home. */
class MaxAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: MaxAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun foregroundPackage(): String? = rootInActiveWindow?.packageName?.toString()

    /** Depth-first walk. The visitor returns true to stop. */
    private fun walk(node: AccessibilityNodeInfo?, depth: Int, visit: (AccessibilityNodeInfo) -> Boolean): Boolean {
        if (node == null || depth > 40) return false
        if (visit(node)) return true
        for (i in 0 until node.childCount) {
            if (walk(node.getChild(i), depth + 1, visit)) return true
        }
        return false
    }

    fun dumpScreen(limit: Int = 3500): String {
        val root = rootInActiveWindow ?: return "(no screen)"
        val sb = StringBuilder()
        sb.append("app=").append(root.packageName).append('\n')
        walk(root, 0) { n ->
            if (n.isVisibleToUser) {
                val t = n.text?.toString()?.trim().orEmpty()
                val d = n.contentDescription?.toString()?.trim().orEmpty()
                val label = if (t.isNotEmpty()) t else d
                if (label.isNotEmpty() || n.isEditable) {
                    if (n.isEditable) sb.append("[input] ") else if (n.isClickable) sb.append("[btn] ")
                    sb.append(label.take(80)).append('\n')
                }
            }
            sb.length > limit
        }
        return sb.toString().take(limit)
    }

    fun clickText(query: String): Boolean {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return false
        val root = rootInActiveWindow ?: return false
        var target: AccessibilityNodeInfo? = null
        walk(root, 0) { n ->
            val t = (n.text?.toString() ?: "").lowercase()
            val d = (n.contentDescription?.toString() ?: "").lowercase()
            if (t == q || d == q) {
                target = n
                true
            } else {
                if (target == null && (t.contains(q) || d.contains(q))) target = n
                false
            }
        }
        var n: AccessibilityNodeInfo? = target
        var hops = 0
        while (n != null && hops < 6) {
            if (n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            n = n.parent
            hops++
        }
        return false
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        var node: AccessibilityNodeInfo? = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (node == null || !node.isEditable) {
            var found: AccessibilityNodeInfo? = null
            walk(root, 0) { n ->
                if (n.isEditable && n.isVisibleToUser) {
                    found = n
                    true
                } else {
                    false
                }
            }
            node = found
        }
        val t = node ?: return false
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return t.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun scroll(down: Boolean): Boolean {
        val root = rootInActiveWindow
        if (root != null) {
            var sc: AccessibilityNodeInfo? = null
            walk(root, 0) { n ->
                if (n.isScrollable && n.isVisibleToUser) {
                    sc = n
                    true
                } else {
                    false
                }
            }
            val s = sc
            val act = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (s != null && s.performAction(act)) return true
        }
        return swipe(down)
    }

    private fun swipe(down: Boolean): Boolean {
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val y1 = dm.heightPixels * (if (down) 0.7f else 0.3f)
        val y2 = dm.heightPixels * (if (down) 0.3f else 0.7f)
        val p = Path()
        p.moveTo(x, y1)
        p.lineTo(x, y2)
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 300))
            .build()
        return dispatchGesture(g, null, null)
    }

    /** Waits for the WhatsApp chat to open, then presses the send button. */
    fun clickSend(pkg: String, timeoutMs: Long): Boolean {
        Thread.sleep(1500)
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val root = rootInActiveWindow
            if (root != null && root.packageName?.toString() == pkg) {
                var node: AccessibilityNodeInfo? = root.findAccessibilityNodeInfosByViewId(pkg + ":id/send")?.firstOrNull()
                if (node == null) {
                    walk(root, 0) { n ->
                        val d = (n.contentDescription?.toString() ?: "").lowercase()
                        if (d == "send" && n.isClickable) {
                            node = n
                            true
                        } else {
                            false
                        }
                    }
                }
                val target = node
                if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            }
            Thread.sleep(400)
        }
        return false
    }
}

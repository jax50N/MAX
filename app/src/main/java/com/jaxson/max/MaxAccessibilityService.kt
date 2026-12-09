package com.jaxson.max

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class MaxAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: MaxAccessibilityService? = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun global(action: Int) = performGlobalAction(action)

    /** Text snapshot of what is visible on screen right now. */
    fun dumpScreen(): String {
        val root = rootInActiveWindow ?: return "(no window)"
        val sb = StringBuilder("app: ${root.packageName}\n")
        var n = 0
        val r = Rect()
        fun walk(x: AccessibilityNodeInfo?) {
            if (x == null || n > 160 || !x.isVisibleToUser) return
            val t = x.text?.toString()?.replace('\n', ' ')?.take(80) ?: ""
            val d = x.contentDescription?.toString()?.replace('\n', ' ')?.take(60) ?: ""
            if (t.isNotEmpty() || d.isNotEmpty() || x.isEditable) {
                n++
                sb.append("- ").append(t)
                if (d.isNotEmpty()) sb.append(" | desc: ").append(d)
                val fl = buildString {
                    if (x.isClickable) append("tap ")
                    if (x.isEditable) append("input ")
                    if (x.isScrollable) append("scroll ")
                    if (x.isCheckable) append(if (x.isChecked) "on " else "off ")
                }.trim()
                if (fl.isNotEmpty()) sb.append(" [").append(fl).append("]")
                x.getBoundsInScreen(r)
                sb.append(" @").append(r.centerX()).append(',').append(r.centerY()).append('\n')
            }
            for (i in 0 until x.childCount) walk(x.getChild(i))
        }
        walk(root)
        return sb.toString()
    }

    private fun first(x: AccessibilityNodeInfo?, p: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (x == null) return null
        if (p(x)) return x
        for (i in 0 until x.childCount) {
            val r = first(x.getChild(i), p)
            if (r != null) return r
        }
        return null
    }

    private fun clickNode(n: AccessibilityNodeInfo?): Boolean {
        var c = n
        while (c != null && !c.isClickable) c = c.parent
        return c?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    fun clickText(t: String): Boolean {
        val root = rootInActiveWindow ?: return false
        for (n in root.findAccessibilityNodeInfosByText(t)) if (clickNode(n)) return true
        return false
    }

    fun clickDesc(d: String): Boolean {
        val n = first(rootInActiveWindow) { it.isClickable && it.contentDescription?.toString().equals(d, true) }
        return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    fun clickViewId(id: String): Boolean {
        val root = rootInActiveWindow ?: return false
        for (n in root.findAccessibilityNodeInfosByViewId(id)) if (clickNode(n)) return true
        return false
    }

    fun tap(x: Float, y: Float): Boolean {
        if (x.isNaN() || y.isNaN()) return false
        val p = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build()
        return dispatchGesture(g, null, null)
    }

    fun typeText(t: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: first(root) { it.isEditable } ?: return false
        val b = Bundle()
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t)
        return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }

    fun scroll(forward: Boolean): Boolean {
        val n = first(rootInActiveWindow) { it.isScrollable } ?: return false
        return n.performAction(
            if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        )
    }
}

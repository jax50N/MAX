package com.jaxson.max

import android.accessibilityservice.AccessibilityService
import android.content.Intent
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

    /** Text snapshot of what is on screen right now. */
    fun dumpScreen(): String {
        val root = rootInActiveWindow ?: return "(no window)"
        val sb = StringBuilder("app: ${root.packageName}\n")
        var n = 0
        fun walk(x: AccessibilityNodeInfo?) {
            if (x == null || n > 200) return
            val t = x.text?.toString()?.take(80) ?: ""
            val d = x.contentDescription?.toString()?.take(60) ?: ""
            if (t.isNotEmpty() || d.isNotEmpty() || x.isEditable) {
                n++
                sb.append("- ").append(t)
                if (d.isNotEmpty()) sb.append(" | desc: ").append(d)
                val fl = buildString {
                    if (x.isClickable) append("tap ")
                    if (x.isEditable) append("input ")
                    if (x.isScrollable) append("scroll ")
                }.trim()
                if (fl.isNotEmpty()) sb.append(" [").append(fl).append("]")
                sb.append('\n')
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

    fun clickText(t: String): Boolean {
        val root = rootInActiveWindow ?: return false
        for (n in root.findAccessibilityNodeInfosByText(t)) {
            var c: AccessibilityNodeInfo? = n
            while (c != null && !c.isClickable) c = c.parent
            if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        return false
    }

    fun clickDesc(d: String): Boolean {
        val n = first(rootInActiveWindow) { it.isClickable && it.contentDescription?.toString().equals(d, true) }
        return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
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

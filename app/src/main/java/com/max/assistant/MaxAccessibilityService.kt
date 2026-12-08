package com.max.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

class MaxAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: MaxAccessibilityService? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /** Root of the foreground app, skipping MAX's own overlay windows. */
    private fun appRoot(): AccessibilityNodeInfo? {
        val r = rootInActiveWindow
        if (r != null && r.packageName?.toString() != packageName) return r
        for (w in windows) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = w.root ?: continue
            if (root.packageName?.toString() != packageName) return root
        }
        return r
    }

    fun readScreen(): String {
        val root = appRoot() ?: return ""
        val sb = StringBuilder("APP: ${root.packageName}\n")
        walk(root, sb, 0)
        return sb.toString().take(6000)
    }

    private fun walk(n: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int) {
        if (n == null || sb.length > 6000 || depth > 40) return
        if (n.isVisibleToUser) {
            val t = n.text?.toString()?.trim().orEmpty()
            val d = n.contentDescription?.toString()?.trim().orEmpty()
            val s = if (t.isNotEmpty()) t else d
            if (s.isNotEmpty()) {
                sb.append(if (n.isClickable) "[btn] " else if (n.isEditable) "[input] " else "")
                sb.append(s).append('\n')
            }
        }
        for (i in 0 until n.childCount) walk(n.getChild(i), sb, depth + 1)
    }

    /** Call from a worker thread: retries for ~3s while the target screen loads. */
    fun clickText(text: String): String {
        repeat(6) {
            val nodes = appRoot()?.findAccessibilityNodeInfosByText(text)
            if (!nodes.isNullOrEmpty()) {
                for (n in nodes) {
                    var c: AccessibilityNodeInfo? = n
                    while (c != null && !c.isClickable) c = c.parent
                    if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "Clicked '$text'."
                }
                val r = Rect()
                nodes[0].getBoundsInScreen(r)
                tap(r.exactCenterX(), r.exactCenterY())
                return "Tapped '$text' by coordinates."
            }
            Thread.sleep(500)
        }
        return "Could not find '$text' on screen."
    }

    fun typeText(text: String): String {
        val root = appRoot() ?: return "No active window."
        val f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: return "No focused input field. Use tap_text on the field first."
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        return if (f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "Typed." else "Field rejected the text."
    }

    fun tap(x: Float, y: Float): String {
        val p = Path()
        p.moveTo(x, y)
        return gesture(p, 60)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long): String {
        val p = Path()
        p.moveTo(x1, y1)
        p.lineTo(x2, y2)
        return gesture(p, ms)
    }

    private fun gesture(p: Path, ms: Long): String {
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, ms))
            .build()
        return if (dispatchGesture(g, null, null)) "Gesture dispatched." else "Gesture rejected."
    }

    fun global(action: String): String {
        val code = when (action) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            else -> return "Unknown action '$action'."
        }
        return if (performGlobalAction(code)) "Done: $action." else "Action failed."
    }
}

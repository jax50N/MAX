package com.jaxson.bubbleai

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Lets Max read the screen, tap, type, scroll and press system buttons. Only active when the user enabled it. */
class MaxAccessibility : AccessibilityService() {

    companion object {
        @Volatile var instance: MaxAccessibility? = null

        private val SENSITIVE = listOf(
            "bank", "wallet", "paisa", "phonepe", "paytm", "upi", "bhim", "revolut", "transferwise",
            "paypal", "crypto", "binance", "coinbase", "authenticator", "authy", "password",
            "bitwarden", "keepass", "lastpass", "1password", "dashlane", "idaustria", "gpay"
        )
        val RISKY = listOf(
            "uninstall", "delete", "erase", "factory reset", "reset phone", "reset all", "format",
            "pay now", "send money", "transfer", "purchase", "buy now", "place order",
            "confirm payment", "remove account", "deactivate"
        )
        val SENDISH = listOf("send", "post", "tweet", "reply", "publish", "submit", "share", "call", "pay")

        fun isSensitive(pkg: String): Boolean {
            val p = pkg.lowercase()
            return SENSITIVE.any { p.contains(it) }
        }
    }

    private class Item(val node: AccessibilityNodeInfo, val label: String, val flags: String)

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun foregroundPackage(): String = rootInActiveWindow?.packageName?.toString() ?: ""

    private fun collect(): List<Item> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = ArrayList<Item>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || out.size >= 70 || depth > 25) return
            if (n.isVisibleToUser) {
                val text = n.text?.toString()?.trim().orEmpty()
                val desc = n.contentDescription?.toString()?.trim().orEmpty()
                val hint = n.hintText?.toString()?.trim().orEmpty()
                val label = when {
                    n.isPassword -> "(password field)"
                    text.isNotEmpty() && !n.isShowingHintText -> text
                    desc.isNotEmpty() -> desc
                    hint.isNotEmpty() -> "($hint)"
                    text.isNotEmpty() -> "($text)"
                    else -> ""
                }
                val actionable = n.isClickable || n.isEditable || n.isScrollable || n.isCheckable
                if (label.isNotEmpty() || actionable) {
                    val f = ArrayList<String>()
                    if (n.isClickable) f.add("click")
                    if (n.isEditable) f.add("edit")
                    if (n.isScrollable) f.add("scroll")
                    if (n.isCheckable) f.add(if (n.isChecked) "checked" else "unchecked")
                    if (!n.isEnabled) f.add("disabled")
                    out.add(Item(n, label, f.joinToString(",")))
                }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(root, 0)
        return out
    }

    fun readScreen(): String {
        val items = collect()
        if (items.isEmpty()) return "Screen is empty or unreadable."
        val sb = StringBuilder("App: ").append(foregroundPackage()).append('\n')
        items.forEachIndexed { i, it ->
            sb.append(i + 1).append(": '").append(it.label.take(70)).append("'")
            if (it.flags.isNotEmpty()) sb.append(" [").append(it.flags).append("]")
            sb.append('\n')
        }
        return sb.toString()
    }

    fun findTarget(label: String, index: Int): Pair<AccessibilityNodeInfo, String>? {
        val items = collect()
        if (index in 1..items.size) {
            val it = items[index - 1]
            return Pair(it.node, it.label)
        }
        if (label.isBlank()) return null
        val want = label.trim().lowercase()
        val hit = items.firstOrNull { it.label.lowercase() == want }
            ?: items.firstOrNull { it.label.lowercase().contains(want) }
        return hit?.let { Pair(it.node, it.label) }
    }

    fun waitFor(labels: List<String>, timeoutMs: Long, exact: Boolean): Pair<AccessibilityNodeInfo, String>? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val items = collect()
            for (l in labels) {
                val w = l.lowercase()
                val hit = items.firstOrNull {
                    if (exact) it.label.lowercase() == w else it.label.lowercase().contains(w)
                }
                if (hit != null) return Pair(hit.node, hit.label)
            }
            Thread.sleep(250)
        }
        return null
    }

    fun performClick(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        var hops = 0
        while (n != null && !n.isClickable && hops < 6) { n = n.parent; hops++ }
        if (n != null && n.isClickable && n.isEnabled && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val r = Rect()
        node.getBoundsInScreen(r)
        return tap(r.centerX().toFloat(), r.centerY().toFloat())
    }

    fun tap(x: Float, y: Float): Boolean {
        val p = Path()
        p.moveTo(x, y)
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build()
        return dispatchGesture(g, null, null)
    }

    fun swipe(dir: String): Boolean {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val p = Path()
        when (dir) {
            "up" -> { p.moveTo(w / 2, h * 0.75f); p.lineTo(w / 2, h * 0.25f) }
            "down" -> { p.moveTo(w / 2, h * 0.25f); p.lineTo(w / 2, h * 0.75f) }
            "left" -> { p.moveTo(w * 0.8f, h / 2); p.lineTo(w * 0.2f, h / 2) }
            "right" -> { p.moveTo(w * 0.2f, h / 2); p.lineTo(w * 0.8f, h / 2) }
            else -> return false
        }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 350)).build()
        return dispatchGesture(g, null, null)
    }

    private fun firstEditable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isEditable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) {
            val r = firstEditable(n.getChild(i))
            if (r != null) return r
        }
        return null
    }

    private fun firstScrollable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isScrollable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) {
            val r = firstScrollable(n.getChild(i))
            if (r != null) return r
        }
        return null
    }

    fun typeText(text: String, append: Boolean): String {
        val root = rootInActiveWindow ?: return "No window to type into"
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val node = (if (focused != null && focused.isEditable) focused else null)
            ?: firstEditable(root)
            ?: return "No text field found. Click a text field first."
        if (node.isPassword) return "Refusing to type into a password field"
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val old = if (node.isShowingHintText) "" else (node.text?.toString() ?: "")
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, if (append) old + text else text)
        return if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) "Typed the text" else "The field refused the text"
    }

    fun scroll(dir: String): String {
        val root = rootInActiveWindow ?: return "No window"
        val s = firstScrollable(root)
        val action = if (dir == "up" || dir == "backward") AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        if (s != null && s.performAction(action)) return "Scrolled $dir"
        return if (swipe(if (dir == "up" || dir == "backward") "down" else "up")) "Swiped to scroll $dir" else "Could not scroll"
    }

    fun global(action: String): String {
        val code = when (action) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "lock" -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_LOCK_SCREEN else return "Not supported on this Android"
            "screenshot" -> if (Build.VERSION.SDK_INT >= 28) GLOBAL_ACTION_TAKE_SCREENSHOT else return "Not supported on this Android"
            else -> return "Unknown action $action"
        }
        return if (performGlobalAction(code)) "Done: $action" else "Failed: $action"
    }
}

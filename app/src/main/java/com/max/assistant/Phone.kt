package com.max.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.*
import android.content.*
import android.graphics.Path
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

// Reads message and call notifications aloud. Their text is never sent to the AI.
class Notes : NotificationListenerService() {
    companion object { var reply: ((String) -> Unit)? = null; var from = "" }
    private var last = ""

    override fun onNotificationPosted(s: StatusBarNotification) {
        val n = s.notification
        val who = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val body = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        if (n.category == Notification.CATEGORY_CALL) {
            if ("$who$body" != last) { last = "$who$body"; MaxService.me?.announce("$who. $body") }
            return
        }
        if (n.category != Notification.CATEGORY_MESSAGE || "$who$body" == last) return
        last = "$who$body"
        // Never read out passwords or one-time codes
        if (Regex("otp|code|password|\\b\\d{4,8}\\b", RegexOption.IGNORE_CASE).containsMatchIn(body)) return
        val action = n.actions?.firstOrNull { it.remoteInputs?.isNotEmpty() == true }
        val spoken = MaxService.me?.announce("Message from $who: ${body.take(200)}") == true
        if (!spoken) return
        from = who
        reply = action?.let { a -> { text ->
            val data = Bundle()
            a.remoteInputs!!.forEach { data.putCharSequence(it.resultKey, text) }
            val i = Intent()
            RemoteInput.addResultsToIntent(a.remoteInputs, i, data)
            a.actionIntent.send(this, 0, i)
        } }
    }
}

// Phone control through accessibility
class Hands : AccessibilityService() {
    companion object { var me: Hands? = null }
    override fun onServiceConnected() { me = this }
    override fun onDestroy() { me = null; super.onDestroy() }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun find(label: String): AccessibilityNodeInfo? =
        rootInActiveWindow?.findAccessibilityNodeInfosByText(label)?.firstOrNull { it.isVisibleToUser }

    fun click(node: AccessibilityNodeInfo): Boolean {
        var n: AccessibilityNodeInfo? = node
        while (n != null && !n.isClickable) n = n.parent
        return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    fun swipe(direction: String) {
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f; val y = m.heightPixels / 2f
        val (dx, dy) = when (direction.lowercase()) {
            "up" -> 0f to -y / 2; "down" -> 0f to y / 2; "left" -> -x / 1.5f to 0f; else -> x / 1.5f to 0f
        }
        val path = Path().apply { moveTo(x - dx / 2, y - dy / 2); lineTo(x + dx / 2, y + dy / 2) }
        dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 300)).build(), null, null)
    }
}

// Android blocks starting the microphone at boot, so ask for one tap
class Boot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("boot", "Restart", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(2, Notification.Builder(c, "boot").setContentTitle("Tap to open MAX, then press Start")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentIntent(open).setAutoCancel(true).build())
    }
}

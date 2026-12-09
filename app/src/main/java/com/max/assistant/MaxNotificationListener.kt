package com.max.assistant

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MaxNotificationListener : NotificationListenerService() {
    class Item(val key: String, val app: String, val title: String, val text: String, val reply: Notification.Action?)

    companion object {
        @Volatile var instance: MaxNotificationListener? = null
        private val items = ArrayList<Item>()

        fun dump(limit: Int, keys: Boolean = false): String = synchronized(items) {
            if (items.isEmpty()) "You have no new notifications."
            else if (keys) items.takeLast(limit).joinToString("\n") {
                "key=${it.key} | ${it.app} | ${it.title}: ${it.text}" + if (it.reply != null) " [replyable]" else ""
            }
            else items.takeLast(limit).reversed().joinToString(". ") { "${it.app}: ${it.title}, ${it.text}" }
        }
    }

    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { instance = null }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val reply = n.actions?.firstOrNull { a -> a.remoteInputs?.isNotEmpty() == true }
        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) {
            sbn.packageName
        }
        synchronized(items) {
            items.removeAll { it.key == sbn.key }
            items.add(Item(sbn.key, app, title, text, reply))
            while (items.size > 40) items.removeAt(0)
        }
    }

    fun reply(key: String, text: String): String {
        val item = synchronized(items) { items.firstOrNull { it.key == key } } ?: return "Notification not found."
        val act = item.reply ?: return "That notification has no inline reply."
        val ris = act.remoteInputs ?: return "No reply input available."
        val intent = Intent()
        val b = Bundle()
        for (ri in ris) b.putCharSequence(ri.resultKey, text)
        RemoteInput.addResultsToIntent(ris, intent, b)
        act.actionIntent.send(this, 0, intent)
        return "Reply sent."
    }
}

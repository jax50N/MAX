package com.jaxson.bubbleai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val text = i.getStringExtra("text") ?: return
        val id = i.getStringExtra("id") ?: ""
        Reminders.fired(c, id)
        try {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
            val n = Notification.Builder(c, "reminders")
                .setContentTitle("Max reminder")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setAutoCancel(true)
                .build()
            nm.notify(id.hashCode(), n)
        } catch (e: Exception) { }
        BubbleService.instance?.remind(text)
    }
}

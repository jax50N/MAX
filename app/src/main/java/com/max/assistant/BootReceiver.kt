package com.max.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Android 14 won't let a microphone service start from boot, so post a one-tap "wake MAX" notification. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("max_boot", "MAX wake-up", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(
            c, 2, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE
        )
        nm.notify(2, Notification.Builder(c, "max_boot")
            .setSmallIcon(R.drawable.ic_stat_max)
            .setContentTitle("MAX is asleep")
            .setContentText("Tap to wake MAX so it can hear you again.")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build())
    }
}

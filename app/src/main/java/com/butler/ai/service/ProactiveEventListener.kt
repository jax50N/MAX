package com.butler.ai.service

import android.app.Notification
import android.content.Context
import android.os.BatteryManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.butler.ai.security.PrivacyGuard
import java.time.LocalDate
import java.time.LocalTime

class ProactiveEventListener : NotificationListenerService() {
    private var last = ""
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (n.category != Notification.CATEGORY_MISSED_CALL || PrivacyGuard.isBlockedApp(sbn.packageName)) return
        val who = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
        if (who == last || PrivacyGuard.isSensitive(who)) return
        last = who
        ButlerForegroundService.instance?.onEvent("Missed call: $who")
    }
}

class ProactiveWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val service = ButlerForegroundService.instance ?: return Result.success()
        val battery = applicationContext.getSystemService(BatteryManager::class.java)
        val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val state = applicationContext.getSharedPreferences("proactive", Context.MODE_PRIVATE)
        val today = LocalDate.now().toString()
        if (level <= 15 && !battery.isCharging) service.onEvent("Battery low: $level percent")
        else if (LocalTime.now().hour in 7..9 && state.getString("briefed", "") != today) {
            state.edit().putString("briefed", today).apply()
            service.onEvent("Morning briefing. Battery $level percent. Date $today")
        }
        return Result.success()
    }
}

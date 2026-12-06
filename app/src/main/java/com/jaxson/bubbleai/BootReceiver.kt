package com.jaxson.bubbleai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Brings the orb back after a reboot or an app update, and re-arms reminders. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        try { Reminders.rescheduleAll(c) } catch (e: Exception) { }
        if (!Settings.canDrawOverlays(c)) return
        try {
            c.startForegroundService(Intent(c, BubbleService::class.java))
        } catch (e: Exception) { }
    }
}

package com.jaxson.bubbleai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Brings the orb back after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (!Settings.canDrawOverlays(c)) return
        try {
            c.startForegroundService(Intent(c, BubbleService::class.java))
        } catch (e: Exception) { }
    }
}

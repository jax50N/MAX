package com.jaxson.bubbleai

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent
import org.json.JSONObject

/** Phone actions the AI may call. Anything that contacts people only pre-fills; the user taps send/call. */
class Actions(private val ctx: Context) {

    fun run(name: String, argsJson: String): String {
        val a = try { JSONObject(argsJson) } catch (e: Exception) { JSONObject() }
        return try {
            when (name) {
                "open_app" -> openApp(a.optString("name"))
                "set_alarm" -> setAlarm(a.optInt("hour", -1), a.optInt("minute", 0), a.optString("label"))
                "set_timer" -> setTimer(a.optInt("seconds", 0), a.optString("label"))
                "flashlight" -> flashlight(a.optBoolean("on", true))
                "set_volume" -> setVolume(a.optInt("level", -1), a.optString("direction"))
                "media_control" -> media(a.optString("action"))
                "open_url" -> openUrl(a.optString("url"))
                "web_search" -> openUrl("https://www.google.com/search?q=" + Uri.encode(a.optString("query")))
                "dial" -> start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(a.optString("number")))),
                    "Dialer opened. The user must press call.")
                "compose_sms" -> compose(a.optString("number"), a.optString("text"))
                "navigate" -> navigate(a.optString("place"))
                "open_settings" -> settings(a.optString("page"))
                "battery_status" -> battery()
                else -> "Unknown action: $name"
            }
        } catch (e: Exception) {
            "Failed: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    private fun start(i: Intent, ok: String): String {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return ok
    }

    private fun openApp(name: String): String {
        if (name.isBlank()) return "No app name given"
        val pm = ctx.packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(q, 0).filter { it.activityInfo.packageName != ctx.packageName }
        val want = name.trim().lowercase()
        val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == want }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(want) }
            ?: return "No installed app matches '$name'"
        val launch = pm.getLaunchIntentForPackage(hit.activityInfo.packageName) ?: return "Cannot launch that app"
        return start(launch, "Opened " + hit.loadLabel(pm))
    }

    private fun setAlarm(h: Int, m: Int, label: String): String {
        if (h !in 0..23 || m !in 0..59) return "Invalid time"
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, m)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return start(i, "Alarm set for %02d:%02d".format(h, m))
    }

    private fun setTimer(sec: Int, label: String): String {
        if (sec <= 0) return "Invalid duration"
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, sec)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return start(i, "Timer started for $sec seconds")
    }

    private fun flashlight(on: Boolean): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: cm.cameraIdList.firstOrNull() ?: return "This phone has no flashlight"
        cm.setTorchMode(id, on)
        return if (on) "Flashlight on" else "Flashlight off"
    }

    private fun setVolume(level: Int, dir: String): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (level in 0..100) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, level * max / 100, AudioManager.FLAG_SHOW_UI)
            return "Media volume set to $level%"
        }
        return when (dir) {
            "up" -> { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); "Volume up" }
            "down" -> { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); "Volume down" }
            else -> "Give a level 0-100 or direction up/down"
        }
    }

    private fun media(action: String): String {
        val code = when (action) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "Media key sent: $action"
    }

    private fun openUrl(url: String): String {
        val u = url.trim()
        if (!(u.startsWith("https://") || u.startsWith("http://"))) return "Only http/https links are allowed"
        return start(Intent(Intent.ACTION_VIEW, Uri.parse(u)), "Opened $u")
    }

    private fun compose(number: String, text: String): String {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", text)
        return start(i, "Message drafted. The user must press send.")
    }

    private fun navigate(place: String): String {
        if (place.isBlank()) return "No destination given"
        return try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(place)))
                .setPackage("com.google.android.apps.maps")
            start(i, "Navigation to $place started")
        } catch (e: Exception) {
            start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))), "Map opened for $place")
        }
    }

    private fun settings(page: String): String {
        val action = when (page) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return start(Intent(action), "Opened $page settings. Android does not let apps flip it silently; the user taps the switch.")
    }

    private fun battery(): String {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        if (lvl < 0) return "Battery level unavailable"
        return "Battery " + (lvl * 100 / scale) + "%" + (if (charging) ", charging" else ", not charging")
    }
}

package com.max.assistant

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId

/** Maps LLM function calls (tools.json) to Android intents, system managers and Accessibility actions. */
class ToolRouter(private val ctx: Context, private val memory: MemoryStore) {
    val tools: JSONArray by lazy {
        JSONArray(ctx.assets.open("tools.json").bufferedReader().use { it.readText() })
    }
    private val noA11y = "Accessibility service is off. Ask the user to enable 'MAX Screen Engine' in the MAX app."

    fun execute(name: String, a: JSONObject): String =
        try { dispatch(name, a) } catch (e: Exception) { "Tool $name failed: ${e.message}" }

    private fun a11y() = MaxAccessibilityService.instance

    private fun dispatch(name: String, a: JSONObject): String = when (name) {
        "read_screen" -> a11y()?.readScreen()?.ifBlank { "Screen has no readable text." } ?: noA11y
        "open_app" -> openApp(a.getString("name"))
        "set_flashlight" -> flashlight(a.getBoolean("on"))
        "open_settings_panel" -> panel(a.getString("panel"))
        "set_dnd" -> dnd(a.getBoolean("on"))
        "set_volume" -> volume(a)
        "set_brightness" -> brightness(a.getInt("level"))
        "call_phone" -> call(a.getString("target"))
        "send_sms" -> sms(a.getString("target"), a.getString("message"))
        "send_whatsapp" -> whatsapp(a.getString("target"), a.getString("message"))
        "send_telegram" -> telegram(a.getString("message"), a.optString("username"))
        "set_alarm" -> {
            val h = a.getInt("hour")
            val m = a.optInt("minute", 0)
            launch(Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h)
                .putExtra(AlarmClock.EXTRA_MINUTES, m)
                .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "MAX"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "Alarm set for $h:${"%02d".format(m)}."
        }
        "set_timer" -> {
            val s = a.getInt("seconds")
            launch(Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, s)
                .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "MAX"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "Timer started for $s seconds."
        }
        "create_calendar_event" -> calendar(a)
        "navigate" -> navigate(a.getString("destination"))
        "open_url" -> { launch(Intent(Intent.ACTION_VIEW, Uri.parse(a.getString("url")))); "Opened." }
        "tap_text" -> a11y()?.clickText(a.getString("text")) ?: noA11y
        "type_text" -> a11y()?.typeText(a.getString("text")) ?: noA11y
        "tap_xy" -> a11y()?.tap(a.getDouble("x").toFloat(), a.getDouble("y").toFloat()) ?: noA11y
        "swipe" -> a11y()?.swipe(
            a.getDouble("x1").toFloat(), a.getDouble("y1").toFloat(),
            a.getDouble("x2").toFloat(), a.getDouble("y2").toFloat(),
            a.optLong("duration_ms", 300)
        ) ?: noA11y
        "global_action" -> a11y()?.global(a.getString("action")) ?: noA11y
        "read_notifications" -> MaxNotificationListener.dump(a.optInt("limit", 10))
        "reply_notification" ->
            MaxNotificationListener.instance?.reply(a.getString("key"), a.getString("text"))
                ?: "Notification access is off."
        "remember" -> { memory.add("note", a.getString("text")); "Saved to memory." }
        "recall" -> memory.search(a.getString("query"), 5).joinToString("\n").ifBlank { "Nothing relevant in memory." }
        else -> "Unknown tool: $name"
    }

    private fun launch(i: Intent): String {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return "OK"
    }

    private fun openApp(name: String): String {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val q = name.lowercase()
        val cands = pm.queryIntentActivities(main, 0).map { Pair(it, it.loadLabel(pm).toString()) }
        val hit = cands.firstOrNull { it.second.lowercase() == q }
            ?: cands.firstOrNull { it.second.lowercase().contains(q) }
            ?: return "No installed app matches '$name'."
        val i = pm.getLaunchIntentForPackage(hit.first.activityInfo.packageName) ?: return "Cannot launch ${hit.second}."
        launch(i)
        return "Opened ${hit.second}."
    }

    private fun flashlight(on: Boolean): String {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "No flashlight on this device."
        cm.setTorchMode(id, on)
        return "Flashlight ${if (on) "on" else "off"}."
    }

    private fun panel(p: String): String {
        val action = when (p) {
            "wifi" -> Settings.Panel.ACTION_WIFI
            "internet" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
            "volume" -> Settings.Panel.ACTION_VOLUME
            "nfc" -> Settings.Panel.ACTION_NFC
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            else -> return "Unknown panel '$p'."
        }
        launch(Intent(action))
        return "Opened the $p panel. Android blocks silent toggling; the switch must be flipped there (tap_text can do it if Accessibility is on)."
    }

    private fun dnd(on: Boolean): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "Do Not Disturb access is not granted. Opened the settings page for the user."
        }
        nm.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_NONE else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return "Do Not Disturb ${if (on) "on" else "off"}."
    }

    private fun volume(a: JSONObject): String {
        val am = ctx.getSystemService(AudioManager::class.java)
        val s = AudioManager.STREAM_MUSIC
        if (a.has("level")) {
            val lv = a.getInt("level").coerceIn(0, 100)
            am.setStreamVolume(s, lv * am.getStreamMaxVolume(s) / 100, AudioManager.FLAG_SHOW_UI)
            return "Volume set to $lv%."
        }
        val d = a.optString("direction")
        when (d) {
            "up" -> am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "down" -> am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "mute" -> am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            else -> return "Give a level or a direction."
        }
        return "Volume $d."
    }

    private fun brightness(level: Int): String {
        if (!Settings.System.canWrite(ctx)) {
            launch(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            return "MAX needs 'Modify system settings'. Opened the page for the user."
        }
        val cr = ctx.contentResolver
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, level.coerceIn(0, 100) * 255 / 100)
        return "Brightness set to ${level.coerceIn(0, 100)}%."
    }

    private fun resolveNumber(t: String): String? {
        if (Regex("[+\\d][\\d\\s\\-()]{4,}").matches(t.trim())) return t.filter { it.isDigit() || it == '+' }
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val p = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        ctx.contentResolver.query(
            p, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$t%"), null
        )?.use { c -> if (c.moveToFirst()) return c.getString(0) }
        return null
    }

    private fun call(target: String): String {
        val num = resolveNumber(target) ?: return "No number found for '$target' (contacts permission or a number is needed)."
        val granted = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        launch(Intent(if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num))))
        return "Calling $target."
    }

    private fun sms(target: String, message: String): String {
        val num = resolveNumber(target) ?: return "No number found for '$target'."
        launch(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(num))).putExtra("sms_body", message))
        return "SMS draft to $target is open. It has not been sent yet."
    }

    private fun whatsapp(target: String, message: String): String {
        val num = resolveNumber(target) ?: return "No number found for '$target'."
        val url = Uri.parse("https://wa.me/${num.filter { it.isDigit() }}?text=${Uri.encode(message)}")
        return try {
            launch(Intent(Intent.ACTION_VIEW, url).setPackage("com.whatsapp"))
            "WhatsApp chat with $target is open with the draft. Not sent yet."
        } catch (e: ActivityNotFoundException) {
            launch(Intent(Intent.ACTION_VIEW, url))
            "Opened WhatsApp link in the browser. Not sent yet."
        }
    }

    private fun telegram(message: String, username: String): String {
        if (username.isNotBlank()) {
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=$username")))
            return "Opened Telegram chat with @$username. Use type_text to enter the message."
        }
        launch(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message).setPackage("org.telegram.messenger"))
        return "Telegram share sheet is open; the user picks the chat."
    }

    private fun calendar(a: JSONObject): String {
        val zone = ZoneId.systemDefault()
        val start = LocalDateTime.parse(a.getString("start")).atZone(zone).toInstant().toEpochMilli()
        val end = if (a.optString("end").isNotBlank())
            LocalDateTime.parse(a.getString("end")).atZone(zone).toInstant().toEpochMilli()
        else start + 3_600_000L
        launch(Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, a.getString("title"))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
            .putExtra(CalendarContract.Events.EVENT_LOCATION, a.optString("location"))
            .putExtra(CalendarContract.Events.DESCRIPTION, a.optString("description")))
        return "Calendar form is open; the user must tap Save."
    }

    private fun navigate(dest: String): String {
        return try {
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(dest))))
            "Navigation started to $dest."
        } catch (e: ActivityNotFoundException) {
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(dest))))
            "Opened a map for $dest."
        }
    }
}

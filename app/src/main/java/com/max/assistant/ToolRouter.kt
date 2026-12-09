package com.max.assistant

import android.app.NotificationManager
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject

/** Maps LLM function calls (assets/tools.json) to Android intents, system managers and Accessibility actions. */
class ToolRouter(private val ctx: Context, private val memory: MemoryStore) {
    private val prefs = Prefs(ctx)
    private val phone = PhoneTools(ctx, prefs)
    private val info = InfoTools(ctx)
    var vision: ((String, String) -> String)? = null

    val tools: JSONArray by lazy {
        JSONArray(ctx.assets.open("tools.json").bufferedReader().use { it.readText() })
    }
    private val noA11y = "That needs the Accessibility permission. You can turn it on in the MAX app."

    fun execute(name: String, a: JSONObject): String =
        try { dispatch(name, a) } catch (e: Exception) { "That didn't work: ${e.message}" }

    private fun a11y() = MaxAccessibilityService.instance

    private fun dispatch(name: String, a: JSONObject): String = when (name) {
        "dismiss" -> ""
        "read_screen" -> a11y()?.readScreen()?.ifBlank { "The screen has no readable text." } ?: noA11y
        "look_at_screen" -> lookAtScreen(a.optString("question", "Describe what is on the screen."))
        "tap_text" -> a11y()?.clickText(a.getString("text")) ?: noA11y
        "type_text" -> a11y()?.typeText(a.getString("text")) ?: noA11y
        "tap_xy" -> a11y()?.tap(a.getDouble("x").toFloat(), a.getDouble("y").toFloat()) ?: noA11y
        "swipe" -> a11y()?.swipe(
            a.getDouble("x1").toFloat(), a.getDouble("y1").toFloat(),
            a.getDouble("x2").toFloat(), a.getDouble("y2").toFloat(), a.optLong("duration_ms", 300)
        ) ?: noA11y
        "global_action" -> a11y()?.global(a.getString("action")) ?: noA11y

        "open_app" -> openApp(a.getString("name"))
        "open_url" -> { launchIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(a.getString("url")))); "Opening it." }
        "search_web" -> {
            launchIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(a.getString("query")))))
            "Searching for ${a.getString("query")}."
        }

        "set_flashlight" -> flashlight(a.getBoolean("on"))
        "toggle_setting" -> toggle(a.getString("setting"), a.getBoolean("on"))
        "open_settings_panel" -> panel(a.getString("panel"))
        "set_dnd" -> dnd(a.getBoolean("on"))
        "set_volume" -> volume(a)
        "set_brightness" -> brightness(a.getInt("level"))
        "battery_status" -> info.battery()
        "tell_time" -> info.time()

        "media_control" -> media(a.getString("action"))
        "play_music" -> playMusic(a.getString("query"), a.optString("app"))

        "call_phone" -> phone.call(a.getString("target"))
        "end_call" -> phone.endCall()
        "answer_call" -> phone.answerCall()
        "find_contact" -> phone.lookup(a.getString("name"))
        "send_sms" -> phone.sms(a.getString("target"), a.getString("message"))
        "send_whatsapp" -> phone.whatsapp(a.getString("target"), a.getString("message"), a.optBoolean("auto_send", false))
        "open_whatsapp_chat" -> phone.whatsappChat(a.getString("target"))
        "send_telegram" -> phone.telegram(a.getString("message"), a.optString("username"))
        "send_email" -> phone.email(a.optString("to"), a.optString("subject"), a.getString("body"))
        "read_notifications" -> MaxNotificationListener.dump(a.optInt("limit", 8), a.optBoolean("keys", false))
        "reply_notification" -> MaxNotificationListener.instance?.reply(a.getString("key"), a.getString("text")) ?: "Notification access is off. You can turn it on in the MAX app."

        "set_alarm" -> {
            val h = a.getInt("hour")
            val m = a.optInt("minute", 0)
            launchIntent(ctx, Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, m)
                .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "MAX")).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "Alarm set for ${if (h % 12 == 0) 12 else h % 12}:${"%02d".format(m)} ${if (h < 12) "AM" else "PM"}."
        }
        "set_timer" -> {
            val s = a.getInt("seconds")
            launchIntent(ctx, Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, s).putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "MAX")).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            if (s % 60 == 0 && s >= 60) "Timer set for ${s / 60} minutes." else "Timer set for $s seconds."
        }
        "cancel_timer" -> { launchIntent(ctx, Intent(AlarmClock.ACTION_DISMISS_TIMER)); "Timer cancelled." }
        "show_alarms" -> { launchIntent(ctx, Intent(AlarmClock.ACTION_SHOW_ALARMS)); "Here are your alarms." }
        "create_event" -> info.createEvent(
            a.getString("title"), a.getString("start"), a.optString("end"), a.optString("location"),
            a.optString("description"), a.optInt("reminder_minutes", 10)
        )
        "list_events" -> info.listEvents(a.optString("day", "today"), a.optInt("days", 1))

        "get_weather" -> info.weather(a.optString("location"))
        "get_news" -> info.news(a.optString("topic"))
        "lookup" -> info.lookup(a.getString("topic"))
        "navigate" -> navigate(a.getString("destination"))
        "nearby" -> {
            launchIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.getString("query")))))
            "Showing ${a.getString("query")} nearby."
        }
        "remember" -> { memory.add("note", a.getString("text")); "Got it, I'll remember that." }
        "recall" -> memory.search(a.getString("query"), 5).joinToString("\n").ifBlank { "I don't remember anything about that." }
        else -> "I don't know how to do $name."
    }

    private fun lookAtScreen(q: String): String {
        val svc = a11y() ?: return noA11y
        val b64 = svc.screenshotB64() ?: return "I couldn't capture the screen. That needs Accessibility and Android 11 or newer."
        val v = vision ?: return "Vision isn't available."
        return v(q, b64)
    }

    private fun openApp(name: String): String {
        val app = findApp(ctx, name) ?: return "I couldn't find an app called $name."
        val i = ctx.packageManager.getLaunchIntentForPackage(app.first) ?: return "I can't open ${app.second}."
        launchIntent(ctx, i)
        return "Opening ${app.second}."
    }

    private fun flashlight(on: Boolean): String {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "This phone has no flashlight."
        cm.setTorchMode(id, on)
        return "Flashlight ${if (on) "on" else "off"}."
    }

    private fun panelAction(p: String): String? = when (p) {
        "wifi" -> Settings.Panel.ACTION_WIFI
        "internet" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
        "volume" -> Settings.Panel.ACTION_VOLUME
        "nfc" -> Settings.Panel.ACTION_NFC
        "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
        "display" -> Settings.ACTION_DISPLAY_SETTINGS
        "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
        "airplane" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
        else -> null
    }

    private fun panel(p: String): String {
        val action = panelAction(p) ?: return "I don't know the $p settings."
        launchIntent(ctx, Intent(action))
        return "Opening $p settings."
    }

    /** Android blocks silent toggles, so open the page and flip the switch through Accessibility. */
    private fun toggle(setting: String, on: Boolean): String {
        val action = panelAction(setting) ?: return "I can't toggle $setting."
        launchIntent(ctx, Intent(action))
        val svc = a11y() ?: return "I opened $setting settings, but I need Accessibility to flip the switch. You can turn it on in the MAX app."
        Thread.sleep(1600)
        val r = svc.setFirstSwitch(on)
        Thread.sleep(500)
        svc.global("back")
        return if (r == "Done.") "$setting turned ${if (on) "on" else "off"}." else r
    }

    private fun dnd(on: Boolean): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            launchIntent(ctx, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "I need Do Not Disturb access. I opened the page. Allow MAX there."
        }
        nm.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_NONE else NotificationManager.INTERRUPTION_FILTER_ALL)
        return "Do Not Disturb ${if (on) "on" else "off"}."
    }

    private fun volume(a: JSONObject): String {
        val am = ctx.getSystemService(AudioManager::class.java)
        val s = when (a.optString("stream")) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "notification" -> AudioManager.STREAM_NOTIFICATION
            else -> AudioManager.STREAM_MUSIC
        }
        if (a.has("level")) {
            val lv = a.getInt("level").coerceIn(0, 100)
            am.setStreamVolume(s, lv * am.getStreamMaxVolume(s) / 100, AudioManager.FLAG_SHOW_UI)
            return "Volume at $lv percent."
        }
        val d = a.optString("direction")
        when (d) {
            "up" -> am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "down" -> am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "mute" -> am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            else -> return "Tell me a level or up or down."
        }
        return if (d == "mute") "Muted." else "Volume $d."
    }

    private fun brightness(level: Int): String {
        if (!Settings.System.canWrite(ctx)) {
            launchIntent(ctx, Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            return "I need permission to change system settings. I opened the page. Allow MAX there."
        }
        val cr = ctx.contentResolver
        val l = level.coerceIn(0, 100)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, l * 255 / 100)
        return "Brightness at $l percent."
    }

    private fun media(action: String): String {
        val am = ctx.getSystemService(AudioManager::class.java)
        val code = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return when (action) {
            "pause", "stop" -> "Paused."
            "next" -> "Next."
            "previous" -> "Going back."
            else -> "Playing."
        }
    }

    private fun playMusic(q: String, app: String): String {
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, q)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        if (app.isNotBlank()) findApp(ctx, app)?.let { i.setPackage(it.first) }
        return try {
            launchIntent(ctx, i)
            "Playing $q."
        } catch (e: ActivityNotFoundException) {
            launchIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(q))))
            "I opened a music search for $q."
        }
    }

    private fun navigate(dest: String): String = try {
        launchIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(dest))))
        "Starting navigation to $dest."
    } catch (e: ActivityNotFoundException) {
        launchIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(dest))))
        "Showing $dest on the map."
    }
}

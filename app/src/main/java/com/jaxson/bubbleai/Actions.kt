package com.jaxson.bubbleai

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telephony.SmsManager
import android.view.KeyEvent
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Everything the AI can do on the phone.
 * Safety: messages, calls and "send"-type buttons need a confirmation that came from a LATER user turn.
 * Banking/payment/password apps and destructive buttons are refused.
 */
class Actions(private val ctx: Context) {

    @Volatile var turn = 0
    private var pendingKey: String? = null
    private var pendingTurn = -1
    private var pendingTime = 0L

    private val noA11y = "Accessibility is off. Ask the user to open the Max app and enable Max under Accessibility."

    fun run(name: String, argsJson: String): String {
        val a = try { JSONObject(argsJson) } catch (e: Exception) { JSONObject() }
        return try {
            when (name) {
                "open_app" -> openApp(a.optString("name"))
                "close_app" -> closeApp(a.optString("name"))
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
                "find_contact" -> findContact(a.optString("name"))
                "send_sms" -> sendSms(a.optString("number"), a.optString("text"), a.optBoolean("confirmed", false))
                "call_phone" -> callPhone(a.optString("number"), a.optBoolean("confirmed", false))
                "whatsapp_message" -> whatsapp(a.optString("number"), a.optString("text"), a.optBoolean("confirmed", false))
                "ui_read" -> uiRead()
                "ui_click" -> uiClick(a.optString("label"), a.optInt("index", 0), a.optBoolean("confirmed", false))
                "ui_type" -> uiType(a.optString("text"), a.optBoolean("append", false))
                "ui_scroll" -> MaxAccessibility.instance?.scroll(a.optString("direction", "down")) ?: noA11y
                "ui_global" -> MaxAccessibility.instance?.global(a.optString("action")) ?: noA11y
                "add_reminder" -> addReminder(a)
                "list_reminders" -> Reminders.list(ctx)
                "cancel_reminder" -> Reminders.cancel(ctx, a.optString("id"))
                else -> "Unknown action: $name"
            }
        } catch (e: Exception) {
            "Failed: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    // ---------- confirmation gate ----------
    @Synchronized
    private fun gate(key: String, confirmed: Boolean, describe: String): String? {
        val now = System.currentTimeMillis()
        if (confirmed && pendingKey == key && turn > pendingTurn && now - pendingTime < 180000) {
            pendingKey = null
            return null
        }
        pendingKey = key
        pendingTurn = turn
        pendingTime = now
        return "CONFIRMATION REQUIRED. Tell the user exactly this and ask if you should go ahead: $describe. " +
            "Only after the user says yes in their NEXT message, call again with identical arguments and confirmed=true."
    }

    private fun base(): Context = MaxAccessibility.instance ?: ctx

    private fun start(i: Intent, ok: String): String {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        base().startActivity(i)
        return ok
    }

    private fun cleanNumber(n: String) = n.filter { it.isDigit() || it == '+' }

    private fun granted(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    // ---------- apps ----------
    private var appCache: List<Triple<String, String, String>>? = null
    private var appCacheAt = 0L

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private fun apps(): List<Triple<String, String, String>> {
        val now = System.currentTimeMillis()
        val c = appCache
        if (c != null && now - appCacheAt < 60000) return c
        val pm = ctx.packageManager
        val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = pm.queryIntentActivities(q, 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .map { val l = it.loadLabel(pm).toString(); Triple(it.activityInfo.packageName, l, norm(l)) }
        appCache = list
        appCacheAt = now
        return list
    }

    /** call once at start so the first "open ..." is instant */
    fun warm() { try { apps() } catch (e: Exception) { } }

    private fun findApp(name: String): Pair<String, CharSequence>? {
        val want = norm(name)
        if (want.isEmpty()) return null
        val l = apps()
        val hit = l.firstOrNull { it.third == want }
            ?: l.firstOrNull { it.third.contains(want) }
            ?: l.firstOrNull { it.third.length >= 4 && want.contains(it.third) }
            ?: return null
        return Pair(hit.first, hit.second)
    }

    private fun openApp(name: String): String {
        val app = findApp(name) ?: return "No installed app matches '$name'"
        val launch = ctx.packageManager.getLaunchIntentForPackage(app.first) ?: return "Cannot launch that app"
        return start(launch, "Opened " + app.second)
    }

    private fun closeApp(name: String): String {
        val a = MaxAccessibility.instance ?: return noA11y
        val app = findApp(name) ?: return "No installed app matches '$name'"
        val pkg = app.first
        val low = pkg.lowercase()
        if (low.contains("systemui") || low.contains("launcher") || low == "android" || low.contains("dialer") ||
            low.contains("telecom") || low.contains("sonymobile.home")) return "I will not force-stop a system app."
        start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")), "")
        val fs = a.waitFor(listOf("force stop"), 4500, false) ?: return "Could not find the Force stop button. The app may be protected."
        if (!fs.first.isEnabled) { a.global("home"); return "${app.second} is not running or cannot be stopped." }
        a.performClick(fs.first)
        val ok = a.waitFor(listOf("ok", "force stop"), 3000, true)
        if (ok != null) a.performClick(ok.first)
        Thread.sleep(400)
        a.global("home")
        return "Closed " + app.second
    }

    // ---------- simple system actions ----------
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
        return start(Intent(Intent.ACTION_VIEW, Uri.parse(u)), "Opened the link")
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
        return start(Intent(action), "Opened $page settings. You can then use ui_read and ui_click to flip the switch.")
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

    // ---------- people ----------
    private fun findContact(name: String): String {
        if (!granted(Manifest.permission.READ_CONTACTS)) return "Contacts permission missing. Ask the user to open Max and allow Contacts."
        val c = ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
            arrayOf("%$name%"), null
        )
        val lines = ArrayList<String>()
        c?.use { while (it.moveToNext() && lines.size < 6) lines.add(it.getString(0) + ": " + it.getString(1)) }
        return if (lines.isEmpty()) "No contact matches '$name'" else lines.joinToString("; ")
    }

    private fun sendSms(number: String, text: String, confirmed: Boolean): String {
        val n = cleanNumber(number)
        if (n.length < 5 || text.isBlank()) return "Need a valid number and message text"
        gate("sms:$n:$text", confirmed, "send a text message to $n saying: $text")?.let { return it }
        if (!granted(Manifest.permission.SEND_SMS)) return "SMS permission missing. Ask the user to open Max and allow SMS."
        val sm = SmsManager.getDefault()
        sm.sendMultipartTextMessage(n, null, sm.divideMessage(text), null, null)
        return "SMS sent to $n"
    }

    private fun callPhone(number: String, confirmed: Boolean): String {
        val n = cleanNumber(number)
        if (n.length < 3) return "Need a valid number"
        gate("call:$n", confirmed, "call $n")?.let { return it }
        return if (granted(Manifest.permission.CALL_PHONE))
            start(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(n))), "Calling $n")
        else
            start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n))), "Call permission missing, dialer opened. The user must press call.")
    }

    private fun whatsapp(number: String, text: String, confirmed: Boolean): String {
        val d = number.filter { it.isDigit() }
        if (d.length < 6 || text.isBlank()) return "Need a number with country code and message text"
        gate("wa:$d:$text", confirmed, "send a WhatsApp message to +$d saying: $text")?.let { return it }
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$d?text=" + Uri.encode(text))).setPackage("com.whatsapp")
        try { start(i, "") } catch (e: Exception) { return "WhatsApp is not installed" }
        val a = MaxAccessibility.instance ?: return "WhatsApp opened with the message typed. Accessibility is off, so the user must press send."
        val send = a.waitFor(listOf("send"), 7000, true) ?: return "Chat opened but I could not find the Send button."
        a.performClick(send.first)
        return "Message sent on WhatsApp"
    }

    // ---------- reminders ----------
    private fun addReminder(a: JSONObject): String {
        val text = a.optString("text")
        if (text.isBlank()) return "Reminder text is empty"
        val now = System.currentTimeMillis()
        val at: Long = if (a.has("in_minutes")) now + a.optInt("in_minutes") * 60000L
        else try {
            LocalDateTime.parse(a.optString("at")).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } catch (e: Exception) {
            return "Invalid time. Use at=YYYY-MM-DDTHH:MM in local time, or in_minutes."
        }
        if (at < now + 20000) return "That time is in the past"
        Reminders.add(ctx, text, at)
        return "Reminder saved"
    }

    // ---------- screen control ----------
    private fun uiRead(): String {
        val a = MaxAccessibility.instance ?: return noA11y
        val pkg = a.foregroundPackage()
        if (MaxAccessibility.isSensitive(pkg)) return "Blocked: I do not read banking, payment, password or authenticator apps ($pkg)."
        return a.readScreen()
    }

    private fun uiClick(label: String, index: Int, confirmed: Boolean): String {
        val a = MaxAccessibility.instance ?: return noA11y
        val pkg = a.foregroundPackage()
        if (MaxAccessibility.isSensitive(pkg)) return "Blocked: I do not operate banking, payment, password or authenticator apps ($pkg)."
        val t = a.findTarget(label, index) ?: return "No matching element. Use ui_read to see the screen first."
        val shown = t.second
        val low = shown.lowercase()
        if (MaxAccessibility.RISKY.any { low.contains(it) })
            return "Blocked for safety: '$shown' looks destructive or financial. Ask the user to do it themselves."
        if (MaxAccessibility.SENDISH.any { low == it || low.startsWith("$it ") })
            gate("click:$low:$pkg", confirmed, "press '$shown' in $pkg")?.let { return it }
        return if (a.performClick(t.first)) "Clicked '$shown'" else "Click failed"
    }

    private fun uiType(text: String, append: Boolean): String {
        val a = MaxAccessibility.instance ?: return noA11y
        val pkg = a.foregroundPackage()
        if (MaxAccessibility.isSensitive(pkg)) return "Blocked: I do not type into banking, payment, password or authenticator apps ($pkg)."
        return a.typeText(text, append)
    }
}

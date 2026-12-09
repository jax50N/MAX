package com.jaxson.max

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import org.json.JSONObject
import java.net.URLEncoder

class Actions(private val ctx: Context) {
    private fun acc() = MaxAccessibilityService.instance
    private fun launch(i: Intent) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(i) }
    private fun ok(b: Boolean?, fail: String) = if (b == true) "ok" else fail

    fun run(a: JSONObject): String = try {
        when (a.optString("do")) {
            "open_app" -> openApp(a.optString("name"))
            "call" -> call(a.optString("to"))
            "whatsapp" -> whatsapp(a.optString("to"), a.optString("message"))
            "click" -> ok(acc()?.clickText(a.optString("text")), "not found")
            "tap" -> ok(acc()?.tap(a.optDouble("x").toFloat(), a.optDouble("y").toFloat()), "tap failed")
            "type" -> ok(acc()?.typeText(a.optString("text")), "no input field")
            "scroll" -> ok(acc()?.scroll(a.optString("dir") != "up"), "cannot scroll")
            "back" -> ok(acc()?.global(AccessibilityService.GLOBAL_ACTION_BACK), "failed")
            "home" -> ok(acc()?.global(AccessibilityService.GLOBAL_ACTION_HOME), "failed")
            "recents" -> ok(acc()?.global(AccessibilityService.GLOBAL_ACTION_RECENTS), "failed")
            "flashlight" -> flashlight(a.optBoolean("on", true))
            "volume" -> volume(a.optString("dir"))
            "timer" -> timer(a.optInt("seconds", 60), a.optString("label"))
            "alarm" -> alarm(a.optInt("hour"), a.optInt("minute"), a.optString("label"))
            "search" -> {
                launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(a.optString("query")))))
                "ok"
            }
            "url" -> {
                var u = a.optString("url")
                if (!u.startsWith("http")) u = "https://$u"
                launch(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
                "ok"
            }
            "navigate" -> {
                launch(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.optString("place")))))
                "ok"
            }
            "settings" -> settings(a.optString("page"))
            "wait" -> { Thread.sleep(a.optLong("ms", 1000).coerceIn(0, 5000)); "ok" }
            else -> "unknown action"
        }
    } catch (e: Exception) { "error: ${e.message}" }

    // ---------- apps ----------
    private fun findPackage(name: String): String? {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val n = name.lowercase().trim()
        var best: String? = null
        for (r in pm.queryIntentActivities(i, 0)) {
            val label = r.loadLabel(pm).toString().lowercase()
            if (label == n) return r.activityInfo.packageName
            if (best == null && label.isNotEmpty() && (label.contains(n) || n.contains(label)))
                best = r.activityInfo.packageName
        }
        return best
    }

    fun openApp(name: String): String {
        val pkg = findPackage(name) ?: return "app not found"
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return "cannot launch"
        launch(i)
        return "opened $name"
    }

    // ---------- contacts, calls, WhatsApp ----------
    private fun resolve(to: String): String? {
        val t = to.trim()
        if (t.matches(Regex("[+\\d\\s()-]{5,}"))) return t
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val nameCol = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
        val numCol = ContactsContract.CommonDataKinds.Phone.NUMBER
        var best: String? = null
        var bestScore = 99
        val q = t.lowercase()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(nameCol, numCol),
            "$nameCol LIKE ?", arrayOf("%$t%"), null
        )?.use { c ->
            while (c.moveToNext()) {
                val n = c.getString(0)?.lowercase() ?: continue
                val s = when { n == q -> 0; n.startsWith(q) -> 1; else -> 2 }
                if (s < bestScore) { bestScore = s; best = c.getString(1) }
            }
        }
        return best
    }

    fun call(to: String): String {
        val num = resolve(to) ?: return "contact not found"
        val uri = Uri.parse("tel:" + Uri.encode(num))
        return if (ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            launch(Intent(Intent.ACTION_CALL, uri)); "calling"
        } else {
            launch(Intent(Intent.ACTION_DIAL, uri)); "opened dialer, no call permission"
        }
    }

    private fun whatsapp(to: String, msg: String): String {
        var d = resolve(to)?.filter { it.isDigit() } ?: return "contact not found"
        if (d.startsWith("00")) d = d.substring(2)
        if (d.length == 10) d = Prefs.cc(ctx) + d
        val enc = URLEncoder.encode(msg, "UTF-8").replace("+", "%20")
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$d?text=$enc")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        var pkg = "com.whatsapp"
        i.setPackage(pkg)
        try { ctx.startActivity(i) } catch (e: Exception) {
            pkg = "com.whatsapp.w4b"
            i.setPackage(pkg)
            try { ctx.startActivity(i) } catch (e2: Exception) { return "WhatsApp not installed" }
        }
        Thread.sleep(1800)
        repeat(12) {
            val s = acc()
            if (s != null && (s.clickDesc("Send") || s.clickViewId("$pkg:id/send"))) return "message sent"
            Thread.sleep(700)
        }
        return "chat opened, send button not found"
    }

    // ---------- phone controls ----------
    private fun flashlight(on: Boolean): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "no flashlight"
        cm.setTorchMode(id, on)
        return if (on) "flashlight on" else "flashlight off"
    }

    private fun volume(dir: String): String {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val s = AudioManager.STREAM_MUSIC
        when (dir) {
            "up" -> am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            "down" -> am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            "mute" -> am.adjustStreamVolume(s, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            "unmute" -> am.adjustStreamVolume(s, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
            "max" -> am.setStreamVolume(s, am.getStreamMaxVolume(s), AudioManager.FLAG_SHOW_UI)
            else -> return "unknown volume command"
        }
        return "ok"
    }

    private fun timer(sec: Int, label: String): String {
        launch(
            Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, sec.coerceIn(1, 86400))
                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        )
        return "timer set"
    }

    private fun alarm(h: Int, m: Int, label: String): String {
        launch(
            Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, h.coerceIn(0, 23))
                .putExtra(AlarmClock.EXTRA_MINUTES, m.coerceIn(0, 59))
                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        )
        return "alarm set"
    }

    private fun settings(page: String): String {
        val act = when (page.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        launch(Intent(act))
        return "opened settings"
    }
}

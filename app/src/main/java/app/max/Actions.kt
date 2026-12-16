package app.max
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Settings
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/** Call on the main thread. */
class Actions(private val a: Activity, private val s: Store) {
    fun run(name: String, j: JSONObject): String = try {
        fun v(k: String) = j.optString(k)
        when (name) {
            "volume" -> {
                val am = a.getSystemService(AudioManager::class.java)
                val m = AudioManager.STREAM_MUSIC
                val max = am.getStreamMaxVolume(m)
                val cur = am.getStreamVolume(m)
                val to = when (v("action")) { "up" -> cur + 2; "down" -> cur - 2; "mute" -> 0; else -> v("action").toInt() * max / 100 }
                am.setStreamVolume(m, to.coerceIn(0, max), AudioManager.FLAG_SHOW_UI); "done"
            }
            "flashlight" -> {
                val cm = a.getSystemService(CameraManager::class.java)
                val id = cm.cameraIdList.first { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                cm.setTorchMode(id, v("state") == "on"); "done"
            }
            "open_app" -> {
                val pm = a.packageManager
                val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                val n = v("name").lowercase()
                val hit = apps.firstOrNull { it.loadLabel(pm).toString().lowercase() == n }
                    ?: apps.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(n) }
                if (hit == null) "app not found" else start(pm.getLaunchIntentForPackage(hit.activityInfo.packageName)!!, "opened")
            }
            "call" -> contact(v("who")) { n, num -> confirm("Call $n ($num)?") { start(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", num, null)), "calling") } }
            "whatsapp" -> contact(v("who")) { n, num ->
                var d = num.filter { it.isDigit() }
                if (!num.startsWith("+")) d = "91" + d.trimStart('0')
                confirm("WhatsApp $n?") { start(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$d?text=" + Uri.encode(v("message")))).setPackage("com.whatsapp"), "chat opened, user must press send") }
            }
            "alarm" -> start(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, v("hour").toInt())
                .putExtra(AlarmClock.EXTRA_MINUTES, v("minute").toInt()).putExtra(AlarmClock.EXTRA_SKIP_UI, true), "alarm request sent for the next such time")
            "calendar" -> start(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra("title", v("title"))
                .putExtra("beginTime", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(v("start"))!!.time), "event screen opened, user must save")
            "open_settings" -> start(Intent(when (v("panel")) {
                "wifi" -> Settings.ACTION_WIFI_SETTINGS; "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
                else -> "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS" }), "settings opened")
            "brightness" -> if (!Settings.System.canWrite(a)) start(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${a.packageName}")), "user must allow permission, then ask again")
                else { Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v("percent").toInt() * 255 / 100).coerceIn(1, 255)); "done" }
            "remember" -> { s.memory = (s.memory + "\n" + v("fact")).trim(); "saved" }
            else -> "unsupported"
        }
    } catch (e: Exception) { "failed: ${e.message}" }

    private fun start(i: Intent, ok: String): String { a.startActivity(i); return ok }

    private fun contact(who: String, then: (String, String) -> String): String {
        if (who.count { it.isDigit() } > 5) return then(who, who)
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(who))
        a.contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use {
            if (it.moveToFirst()) return then(it.getString(0), it.getString(1))
        }
        return "contact not found; ask for the name as saved in contacts"
    }

    private fun confirm(q: String, yes: () -> String): String {
        AlertDialog.Builder(a).setMessage(q).setNegativeButton("No", null)
            .setPositiveButton("Yes") { _, _ -> try { yes() } catch (e: Exception) { android.widget.Toast.makeText(a, "Failed: ${e.message}", 1).show() } }.show()
        return "waiting for user to tap Yes on screen; not done yet"
    }
}

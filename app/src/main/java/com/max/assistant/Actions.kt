package com.max.assistant

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.SmsManager
import org.json.JSONObject

class Actions(private val ctx: Context) {
    var pending: (() -> String)? = null

    fun run(tool: String, a: JSONObject): String = when (tool) {
        "call" -> find(a.getString("who"))?.let { (name, number) ->
            pending = { launch(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null))); "Calling $name" }
            "Call $name, number ending ${number.takeLast(4)}. Say yes to confirm."
        } ?: "I couldn't find that contact"
        "text" -> find(a.getString("who"))?.let { (name, number) ->
            val msg = a.getString("message")
            pending = { SmsManager.getDefault().sendTextMessage(number, null, msg, null, null); "Sending" }
            "Send to $name, number ending ${number.takeLast(4)}: $msg. Say yes to confirm."
        } ?: "I couldn't find that contact"
        "alarm" -> {
            launch(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, a.getInt("hour"))
                .putExtra(AlarmClock.EXTRA_MINUTES, a.getInt("minute")).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "Setting your alarm"
        }
        "open_app" -> {
            val pm = ctx.packageManager
            val want = a.getString("name")
            val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            val app = apps.firstOrNull { it.loadLabel(pm).toString().equals(want, true) }
                ?: apps.firstOrNull { it.loadLabel(pm).toString().contains(want, true) }
            val open = app?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName) }
            if (open == null) "I couldn't find $want" else { launch(open); "Opening $want" }
        }
        "torch" -> {
            val cam = ctx.getSystemService(CameraManager::class.java)
            val id = cam.cameraIdList.first { cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            cam.setTorchMode(id, a.getBoolean("on"))
            "Done"
        }
        "remember" -> {
            val p = ctx.getSharedPreferences("max", Context.MODE_PRIVATE)
            p.edit().putString("memory", (p.getString("memory", "") + "\n" + a.getString("fact")).takeLast(3000)).apply()
            "Okay, I'll remember that"
        }
        "forget" -> {
            pending = { ctx.getSharedPreferences("max", Context.MODE_PRIVATE).edit().remove("memory").apply(); "Memory erased" }
            "Erase everything I remember? Say yes to confirm."
        }
        "reply" -> Notes.reply?.let { send ->
            val msg = a.getString("message")
            pending = { send(msg); "Reply sent" }
            "Reply to ${Notes.from}: $msg. Say yes to confirm."
        } ?: "There is no message to reply to"
        "tap" -> Hands.me?.let { h ->
            val label = a.getString("label")
            val node = h.find(label) ?: return "I can't see $label"
            val seen = "$label ${node.text} ${node.contentDescription}"
            if (Regex("send|pay|delete|buy|order|confirm|remove|call|post|transfer|install", RegexOption.IGNORE_CASE).containsMatchIn(seen)) {
                pending = { if (h.click(node)) "Done" else "I couldn't tap it" }
                "Tap $label? Say yes to confirm."
            } else if (h.click(node)) "Done" else "I couldn't tap it"
        } ?: "Turn on phone control for MAX first"
        "swipe" -> Hands.me?.let { it.swipe(a.getString("direction")); "Done" } ?: "Turn on phone control for MAX first"
        "navigate" -> Hands.me?.let {
            it.performGlobalAction(if (a.getString("to").contains("home", true)) 2 else 1); "Done"
        } ?: "Turn on phone control for MAX first"
        else -> "I can't do that yet"
    }

    private fun launch(i: Intent) = ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun find(who: String): Pair<String, String>? {
        if (who.matches(Regex("[+0-9 ()-]{3,}"))) return who to who
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(who))
        ctx.contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0) to it.getString(1)
        }
        return null
    }
}

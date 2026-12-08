package com.jaxson.max

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import org.json.JSONObject
import java.net.URLEncoder

class Actions(private val ctx: Context) {
    private fun acc() = MaxAccessibilityService.instance

    fun run(a: JSONObject): String = try {
        when (a.optString("do")) {
            "open_app" -> openApp(a.optString("name"))
            "call" -> call(a.optString("to"))
            "whatsapp" -> whatsapp(a.optString("to"), a.optString("message"))
            "click" -> if (acc()?.clickText(a.optString("text")) == true) "ok" else "not found"
            "type" -> if (acc()?.typeText(a.optString("text")) == true) "ok" else "no input field"
            "scroll" -> if (acc()?.scroll(a.optString("dir") != "up") == true) "ok" else "cannot scroll"
            "back" -> if (acc()?.global(AccessibilityService.GLOBAL_ACTION_BACK) == true) "ok" else "failed"
            "home" -> if (acc()?.global(AccessibilityService.GLOBAL_ACTION_HOME) == true) "ok" else "failed"
            "recents" -> if (acc()?.global(AccessibilityService.GLOBAL_ACTION_RECENTS) == true) "ok" else "failed"
            "wait" -> { Thread.sleep(a.optLong("ms", 1000).coerceIn(0, 5000)); "ok" }
            else -> "unknown action"
        }
    } catch (e: Exception) { "error: ${e.message}" }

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

    private fun openApp(name: String): String {
        val pkg = findPackage(name) ?: return "app not found"
        val i = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return "cannot launch"
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        return "opened $name"
    }

    private fun resolve(to: String): String? {
        val t = to.trim()
        if (t.matches(Regex("[+\\d\\s()-]{5,}"))) return t
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
            arrayOf("%$t%"), null
        )?.use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    private fun call(to: String): String {
        val num = resolve(to) ?: return "contact not found"
        if (ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
            return "no call permission"
        ctx.startActivity(
            Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(num))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return "calling"
    }

    private fun whatsapp(to: String, msg: String): String {
        var d = resolve(to)?.filter { it.isDigit() } ?: return "contact not found"
        if (d.startsWith("00")) d = d.substring(2)
        if (d.length == 10) d = Prefs.cc(ctx) + d
        val enc = URLEncoder.encode(msg, "UTF-8").replace("+", "%20")
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$d?text=$enc"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        i.setPackage("com.whatsapp")
        try { ctx.startActivity(i) } catch (e: Exception) {
            i.setPackage("com.whatsapp.w4b")
            ctx.startActivity(i)
        }
        Thread.sleep(3500)
        repeat(3) {
            if (acc()?.clickDesc("Send") == true) return "message sent"
            Thread.sleep(800)
        }
        return "chat opened, send button not found"
    }
}

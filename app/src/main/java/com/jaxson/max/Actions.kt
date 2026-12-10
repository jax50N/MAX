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
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.SmsManager
import org.json.JSONObject

data class ActionResult(val ok: Boolean, val text: String, val question: String? = null)

/** Everything Max can physically do on the phone. */
class Actions(private val ctx: Context, private val prefs: Prefs) {

    companion object {
        val SENSITIVE = setOf("call", "sms", "whatsapp")

        /** Max refuses to read or tap inside apps whose package contains any of these. */
        private val BLOCKED = listOf(
            "paisa", "phonepe", "paytm", "npci", "bhim", "bank", "wallet", "razorpay",
            "sbi", "icici", "hdfc", "kotak", "authenticator", "bitwarden", "lastpass",
            "onepassword", "keepass", "revolut", "n26", "paypal"
        )
        private const val A11Y_OFF = "Accessibility is off. Ask the user to enable Max in Accessibility settings."
    }

    private fun ok(s: String) = ActionResult(true, s)
    private fun bad(s: String) = ActionResult(false, s)

    fun describe(a: JSONObject): String = when (a.optString("type")) {
        "call" -> "Call " + a.optString("to")
        "sms" -> "Text " + a.optString("to") + ": " + a.optString("text")
        "whatsapp" -> "WhatsApp " + a.optString("to") + ": " + a.optString("text")
        else -> a.optString("type")
    }

    fun run(a: JSONObject): ActionResult {
        val type = a.optString("type")
        return try {
            exec(type, a)
        } catch (e: Exception) {
            bad(type + " failed: " + (e.message ?: e.javaClass.simpleName))
        }
    }

    /** Screen text for the agent loop. */
    fun screenText(): String {
        val r = withScreen { s -> ok(s.dumpScreen()) }
        return r.text
    }

    private fun exec(type: String, a: JSONObject): ActionResult = when (type) {
        "open_app" -> openApp(a.optString("app"))
        "call" -> call(a.optString("to"))
        "sms" -> sms(a.optString("to"), a.optString("text"))
        "whatsapp" -> whatsapp(a.optString("to"), a.optString("text"))
        "flashlight" -> flashlight(a.optBoolean("on", true))
        "alarm" -> alarm(a)
        "timer" -> timer(a)
        "volume" -> volume(a.optInt("level", 50))
        "open_url" -> openUrl(a.optString("url"))
        "search" -> openUrl("https://www.google.com/search?q=" + Uri.encode(a.optString("query")))
        "maps" -> {
            start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a.optString("query")))))
            ok("maps opened")
        }
        "settings" -> settings(a.optString("page"))
        "camera" -> {
            start(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            ok("camera opened")
        }
        "click" -> withScreen { s ->
            if (s.clickText(a.optString("text"))) ok("clicked " + a.optString("text")) else bad("could not find " + a.optString("text"))
        }
        "type" -> withScreen { s ->
            if (s.typeText(a.optString("text"))) ok("typed") else bad("no text box found")
        }
        "scroll" -> withScreen { s ->
            if (s.scroll(a.optString("dir") != "up")) ok("scrolled") else bad("could not scroll")
        }
        "read_screen" -> withScreen { _ -> ok("screen read") }
        "end_call" -> endCall()
        "answer_call" -> answerCall()
        "back" -> global(AccessibilityService.GLOBAL_ACTION_BACK)
        "home" -> global(AccessibilityService.GLOBAL_ACTION_HOME)
        "recents" -> global(AccessibilityService.GLOBAL_ACTION_RECENTS)
        "notifications" -> global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
        "wait" -> {
            Thread.sleep(a.optLong("ms", 1000).coerceIn(0L, 5000L))
            ok("waited")
        }
        "remember" -> {
            prefs.addNote(a.optString("note"))
            ok("remembered")
        }
        else -> bad("unknown action " + type)
    }

    private fun start(i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    private fun withScreen(block: (MaxAccessibilityService) -> ActionResult): ActionResult {
        val svc = MaxAccessibilityService.instance ?: return bad(A11Y_OFF)
        val pkg = svc.foregroundPackage()?.lowercase()
        if (pkg != null && BLOCKED.any { pkg.contains(it) }) {
            return bad("blocked: I do not operate sensitive apps (" + pkg + ")")
        }
        return block(svc)
    }

    private fun global(action: Int): ActionResult {
        val s = MaxAccessibilityService.instance ?: return bad(A11Y_OFF)
        return if (s.performGlobalAction(action)) ok("done") else bad("action refused")
    }

    private fun installed(pkg: String): Boolean = try {
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    private fun openApp(name: String): ActionResult {
        val app = Apps.find(ctx, name) ?: return bad("no app named " + name)
        val i = ctx.packageManager.getLaunchIntentForPackage(app.pkg) ?: return bad("cannot launch " + app.label)
        start(i)
        return ok("opened " + app.label)
    }

    private fun joinOr(l: List<String>): String =
        if (l.size <= 1) l.joinToString("") else l.dropLast(1).joinToString(", ") + " or " + l.last()

    private fun target(who: String): Pair<Contacts.Resolve.Found?, ActionResult?> {
        return when (val r = Contacts.resolve(ctx, who)) {
            is Contacts.Resolve.Found -> Pair(r, null)
            is Contacts.Resolve.Ambiguous -> Pair(
                null,
                ActionResult(false, "several contacts match " + who + ": " + r.options.joinToString(", "), "Which one: " + joinOr(r.options) + "?")
            )
            is Contacts.Resolve.None -> Pair(null, bad("no contact named " + who))
        }
    }

    private fun call(who: String): ActionResult {
        val (t, err) = target(who)
        if (t == null) return err ?: bad("no contact named " + who)
        val num = t.number
        val granted = ctx.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val action = if (granted) Intent.ACTION_CALL else Intent.ACTION_DIAL
        start(Intent(action, Uri.parse("tel:" + Uri.encode(num))))
        return ok(if (granted) "calling " + t.name else "opened dialer for " + t.name)
    }

    @Suppress("DEPRECATION")
    private fun smsManager(): SmsManager =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()

    private fun sms(who: String, text: String): ActionResult {
        if (text.isBlank()) return bad("empty message")
        val (t, err) = target(who)
        if (t == null) return err ?: bad("no contact named " + who)
        val num = t.number
        if (ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return bad("SMS permission missing")
        }
        val sm = smsManager()
        sm.sendMultipartTextMessage(num, null, sm.divideMessage(text), null, null)
        return ok("sms sent to " + t.name)
    }

    private fun whatsapp(who: String, text: String): ActionResult {
        val (t, err) = target(who)
        if (t == null) return err ?: bad("no contact named " + who)
        val digits = Contacts.waDigits(t.number, prefs.countryCode)
        val pkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { installed(it) }
            ?: return bad("WhatsApp is not installed")
        val uri = Uri.parse("https://wa.me/" + digits + "?text=" + Uri.encode(text))
        start(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))
        if (text.isBlank()) return ok("opened chat with " + t.name)
        val svc = MaxAccessibilityService.instance ?: return bad("chat opened but Accessibility is off so I could not press send")
        return if (svc.clickSend(pkg, 10000)) ok("whatsapp sent to " + t.name) else bad("chat opened but could not find the send button")
    }

    @Suppress("DEPRECATION")
    private fun endCall(): ActionResult {
        if (Build.VERSION.SDK_INT >= 28 &&
            ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED
        ) {
            val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            if (tm.endCall()) return ok("call ended")
        }
        val svc = MaxAccessibilityService.instance
        if (svc != null) {
            for (label in listOf("End call", "Hang up", "Decline", "Reject")) {
                if (svc.clickText(label)) return ok("call ended")
            }
        }
        return bad("could not end the call")
    }

    @Suppress("DEPRECATION")
    private fun answerCall(): ActionResult {
        if (ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
            val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
            tm.acceptRingingCall()
            return ok("call answered")
        }
        val svc = MaxAccessibilityService.instance
        if (svc != null && (svc.clickText("Answer") || svc.clickText("Accept"))) return ok("call answered")
        return bad("could not answer the call")
    }

    private fun flashlight(on: Boolean): ActionResult {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return bad("no flashlight on this phone")
        cm.setTorchMode(id, on)
        return ok(if (on) "flashlight on" else "flashlight off")
    }

    private fun alarm(a: JSONObject): ActionResult {
        val h = a.optInt("hour", -1)
        val m = a.optInt("minute", 0)
        if (h < 0 || h > 23 || m < 0 || m > 59) return bad("bad alarm time")
        val i = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, m)
            .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "Max"))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        start(i)
        return ok("alarm set for " + h + ":" + String.format("%02d", m))
    }

    private fun timer(a: JSONObject): ActionResult {
        val sec = a.optInt("seconds", 0)
        if (sec <= 0) return bad("bad timer length")
        val i = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, sec)
            .putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label", "Max"))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        start(i)
        return ok("timer set for " + sec + " seconds")
    }

    private fun volume(level: Int): ActionResult {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val l = level.coerceIn(0, 100)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * l / 100, 0)
        return ok("volume " + l)
    }

    private fun openUrl(url: String): ActionResult {
        if (url.isBlank()) return bad("empty url")
        val u = if (url.startsWith("http")) url else "https://" + url
        start(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
        return ok("opened link")
    }

    private fun settings(page: String): ActionResult {
        val action = when (page.lowercase()) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "battery" -> Intent.ACTION_POWER_USAGE_SUMMARY
            "apps" -> Settings.ACTION_APPLICATION_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "date" -> Settings.ACTION_DATE_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        start(Intent(action))
        return ok("opened settings")
    }
}

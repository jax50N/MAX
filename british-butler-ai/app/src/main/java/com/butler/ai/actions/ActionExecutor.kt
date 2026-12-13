package com.butler.ai.actions

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import androidx.work.*
import com.butler.ai.brain.Action
import com.butler.ai.security.PrivacyGuard
import com.butler.ai.service.ButlerAccessibilityService
import java.util.concurrent.TimeUnit

class ReminderWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH))
        nm.notify(id.hashCode(), Notification.Builder(applicationContext, "reminders")
            .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("Reminder")
            .setContentText(inputData.getString("message")).build())
        return Result.success()
    }
}

class ActionExecutor(private val context: Context) {
    /** Returns null on success, otherwise a sentence to speak. */
    fun execute(action: Action, contacts: List<Contact>, apps: List<App>): String? {
        val p = action.params.orEmpty()
        fun str(k: String) = p[k]?.toString().orEmpty()
        fun num(k: String) = (p[k] as? Number)?.toInt() ?: str(k).toIntOrNull()
        fun number(): String? {
            val wanted = str("contactName").trim()
            if (wanted.isEmpty()) return null
            val found = contacts.filter { it.name.trim().equals(wanted, true) }
                .ifEmpty { contacts.filter { it.name.contains(wanted, true) } }
            return found.distinctBy { it.number.takeLast(10) }.singleOrNull()?.number
        }
        val unclear = "I could not settle on a single number for that contact."
        try {
            when (action.type) {
                "open_app" -> {
                    val app = apps.find { it.packageName == str("packageName") || it.appName.equals(str("packageName"), true) } ?: return "I cannot open that application."
                    start(context.packageManager.getLaunchIntentForPackage(app.packageName)!!)
                }
                "make_call" -> start(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number() ?: return unclear, null)))
                "send_whatsapp" -> {
                    val text = str("text")
                    if (PrivacyGuard.isSensitive(text)) return "I would rather not send sensitive details."
                    var n = (number() ?: return unclear).filter { it.isDigit() }.trimStart('0')
                    if (n.length == 10) n = "91$n"
                    ButlerAccessibilityService.arm(text)
                    start(Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$n&text=${Uri.encode(text)}")))
                }
                "set_timer" -> start(Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, num("seconds") ?: return "For how long?")
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                "web_search", "navigate" -> {
                    val q = str(if (action.type == "navigate") "destination" else "query")
                    if (q.isBlank() || PrivacyGuard.isSensitive(q)) return "I would rather not look that up."
                    val base = if (action.type == "navigate") "google.navigation:q=" else "https://www.google.com/search?q="
                    start(Intent(Intent.ACTION_VIEW, Uri.parse(base + Uri.encode(q))))
                }
                "flashlight" -> {
                    val camera = context.getSystemService(android.hardware.camera2.CameraManager::class.java)
                    val id = camera.cameraIdList.first {
                        camera.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                    }
                    camera.setTorchMode(id, str("on") == "true")
                }
                "set_reminder" -> {
                    val delay = num("delayMinutes")
                    if (delay != null) WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<ReminderWorker>()
                        .setInitialDelay(delay.toLong(), TimeUnit.MINUTES)
                        .setInputData(workDataOf("message" to str("message"))).build())
                    else start(Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, num("hour") ?: return "At what time?")
                        .putExtra(AlarmClock.EXTRA_MINUTES, num("minute") ?: 0)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, str("message")).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                }
            }
        } catch (e: Exception) { return "That did not work. ${e.javaClass.simpleName}" }
        return null
    }
    private fun start(i: Intent) = context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

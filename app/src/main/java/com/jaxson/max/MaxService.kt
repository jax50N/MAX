package com.jaxson.max

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The always-on brain stem: wake word -> think -> speak -> act -> back to sleep. */
class MaxService : Service(), WakeListener.Callback {

    companion object {
        const val ACTION_STOP = "com.jaxson.max.STOP"
        @Volatile var running = false
        private const val CHANNEL = "max_core"

        private val YES = listOf(
            "yes", "yeah", "yep", "yup", "confirm", "do it", "go ahead", "send it",
            "sure", "ok", "okay", "correct", "go", "ശരി", "അതെ", "हाँ", "haan"
        )
        private val NO = listOf(
            "no", "nope", "cancel", "stop", "don't", "dont", "never mind", "nevermind",
            "wait", "വേണ്ട", "नहीं", "nahi"
        )
        private val DONE = listOf("Done.", "Boom. Done.", "Sorted.", "All yours.")
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var prefs: Prefs
    private lateinit var orb: OrbOverlay
    private lateinit var speaker: Speaker
    private lateinit var listener: WakeListener
    private lateinit var brain: Brain
    private lateinit var actions: Actions

    @Volatile private var busy = false
    @Volatile private var pending: List<JSONObject>? = null
    @Volatile private var askedQuestion: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        createChannel()
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(1, n)
        }
        running = true

        speaker = Speaker(this)
        speaker.onTalking = { talking -> orb.setTalking(talking) }
        orb = OrbOverlay(this, prefs) { onOrbTap() }
        brain = Brain(this)
        actions = Actions(this, prefs)
        listener = WakeListener(this, prefs, this)

        orb.show()
        orb.setMood(OrbView.Mood.HAPPY)
        main.postDelayed({
            orb.setMood(OrbView.Mood.IDLE)
            listener.setMode(WakeListener.Mode.WAKE)
        }, 1200)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacksAndMessages(null)
        listener.release()
        speaker.shutdown()
        orb.hide()
        worker.shutdownNow()
        super.onDestroy()
    }

    // ---------- WakeListener callbacks (main thread) ----------

    override fun onWake() {
        buzz()
        orb.say("Listening...", 2500)
        listenCommand()
    }

    override fun onStatus(msg: String) {
        orb.say(msg, 5000)
    }

    private fun buzz() {
        try {
            val v = getSystemService(Vibrator::class.java)
            v?.vibrate(VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
        }
    }

    override fun onCommand(text: String?) {
        if (text.isNullOrBlank()) {
            pending = null
            askedQuestion = null
            backToIdle()
            return
        }
        handle(text)
    }

    override fun onLevel(rms: Float) {
        orb.setLevel(rms)
    }

    override fun onError(msg: String) {
        orb.setMood(OrbView.Mood.SAD)
        orb.say(msg, 6000)
    }

    // ---------- flow ----------

    private fun onOrbTap() {
        if (speaker.isSpeaking()) {
            speaker.stop()
            return
        }
        if (busy) return
        listenCommand()
    }

    private fun listenCommand() {
        orb.setMood(OrbView.Mood.LISTENING)
        listener.setMode(WakeListener.Mode.COMMAND)
    }

    private fun backToIdle() {
        busy = false
        orb.moveHome()
        orb.setMood(OrbView.Mood.IDLE)
        listener.setMode(WakeListener.Mode.WAKE)
    }

    private fun finishWith(line: String, mood: OrbView.Mood) {
        busy = true
        orb.setMood(mood)
        speaker.speak(line) { backToIdle() }
    }

    private fun hit(text: String, list: List<String>): Boolean {
        val t = text.lowercase()
        val words = t.split(Regex("[\\s,.!?]+"))
        return list.any { if (it.contains(' ')) t.contains(it) else words.contains(it) }
    }

    private fun handle(text: String) {
        val t = text.trim()
        orb.say(t, 2500)
        val p = pending
        if (p != null) {
            pending = null
            if (hit(t, NO)) {
                finishWith("Cancelled.", OrbView.Mood.IDLE)
                return
            }
            if (hit(t, YES)) {
                runPlan(p)
                return
            }
        }
        val aq = askedQuestion
        askedQuestion = null
        think(if (aq != null) "You asked the user: \"" + aq + "\" Their answer: " + t else t)
    }

    private fun think(first: String) {
        busy = true
        orb.setMood(OrbView.Mood.THINKING)
        worker.execute {
            try {
                loop(first)
            } catch (e: InterruptedException) {
                // service stopping
            } catch (e: Exception) {
                main.post { finishWith("Something broke on my side.", OrbView.Mood.SAD) }
            }
        }
    }

    private fun speakBlocking(text: String) {
        val latch = CountDownLatch(1)
        speaker.speak(text) { latch.countDown() }
        latch.await(40, TimeUnit.SECONDS)
    }

    private fun errorReply(code: String): Reply {
        val msg = when {
            code == "no_key" -> "I need my Gemini key first. Open the Max app and paste it in."
            code.contains("429") -> "Gemini says I'm talking too much. Give me a minute."
            code.contains("403") || code.contains("400") -> "Gemini rejected my key. Check it in the app."
            code.contains("404") -> "That Gemini model name is wrong. Check settings."
            code == "blocked" -> "Gemini wouldn't answer that one."
            else -> "I can't reach my brain. Check the internet."
        }
        return Reply(msg, OrbView.Mood.SAD, emptyList(), false, false)
    }

    private fun runActions(list: List<JSONObject>): List<ActionResult> {
        main.post {
            orb.moveToWork()
            orb.setMood(OrbView.Mood.WORKING)
        }
        val out = ArrayList<ActionResult>()
        for (a in list) {
            val r = actions.run(a)
            out.add(ActionResult(r.ok, a.optString("type") + ": " + r.text, r.question))
            Thread.sleep(700)
        }
        return out
    }

    private fun loop(first: String) {
        var input = first
        var steps = 0
        while (steps < 6) {
            steps++
            main.post { orb.setMood(OrbView.Mood.THINKING) }
            val r = try {
                brain.ask(input)
            } catch (e: BrainException) {
                errorReply(e.message ?: "")
            } catch (e: InterruptedException) {
                throw e
            } catch (e: Exception) {
                errorReply("net")
            }
            main.post { orb.setMood(r.mood) }

            val sensitive = r.actions.any { Actions.SENSITIVE.contains(it.optString("type")) }
            if (sensitive && prefs.confirmSensitive) {
                pending = r.actions
                val desc = r.actions.joinToString(". ") { actions.describe(it) }
                main.post { orb.say(desc, 8000) }
                speakBlocking(desc + ". Should I go?")
                main.post {
                    busy = false
                    listenCommand()
                }
                return
            }

            if (r.say.isNotBlank()) {
                main.post { orb.say(r.say, 6000) }
                speakBlocking(r.say)
            }
            if (r.actions.isEmpty()) {
                main.post { endTurn(r.followup) }
                return
            }

            val results = runActions(r.actions)
            if (!r.cont) {
                val q = results.firstOrNull { it.question != null }?.question
                if (q != null) {
                    askedQuestion = q
                    main.post { orb.say(q, 8000) }
                    speakBlocking(q)
                    main.post { endTurn(true) }
                    return
                }
                val failed = results.firstOrNull { !it.ok }
                if (failed != null) speakBlocking("Hmm. " + failed.text)
                main.post { endTurn(r.followup && failed == null) }
                return
            }

            Thread.sleep(900)
            val summary = results.joinToString("; ") { it.text }
            input = "RESULTS: " + summary + "\nSCREEN:\n" + actions.screenText() +
                "\nContinue the task, or finish and tell the user."
        }
        main.post { finishWith("That took too many steps. Stopping here.", OrbView.Mood.CONFUSED) }
    }

    private fun endTurn(followup: Boolean) {
        if (followup) {
            busy = false
            orb.moveHome()
            listenCommand()
        } else {
            backToIdle()
        }
    }

    private fun runPlan(plan: List<JSONObject>) {
        busy = true
        orb.setMood(OrbView.Mood.WORKING)
        worker.execute {
            try {
                val results = runActions(plan)
                val q = results.firstOrNull { it.question != null }?.question
                if (q != null) {
                    askedQuestion = q
                    speakBlocking(q)
                    main.post { endTurn(true) }
                    return@execute
                }
                val failed = results.firstOrNull { !it.ok }
                speakBlocking(if (failed != null) "Hmm. " + failed.text else DONE.random())
                main.post { backToIdle() }
            } catch (e: InterruptedException) {
                // service stopping
            } catch (e: Exception) {
                main.post { finishWith("That did not work.", OrbView.Mood.SAD) }
            }
        }
    }

    // ---------- notification ----------

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Max", NotificationManager.IMPORTANCE_LOW))
    }

    private fun buildNotification(): Notification {
        val stop = PendingIntent.getService(
            this, 0, Intent(this, MaxService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "Stop", stop
        ).build()
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Max is awake")
            .setContentText("Say \"Max\" and ask me anything")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .addAction(stopAction)
            .setOngoing(true)
            .build()
    }
}

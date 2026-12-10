package com.jaxson.max

import android.content.Context
import android.content.Intent

/** Knows every launchable app on the phone and finds the right one from a spoken name. */
object Apps {

    data class App(val label: String, val pkg: String)

    private var cache: List<App> = emptyList()
    private var cacheAt = 0L

    private val ALIASES = mapOf(
        "insta" to "instagram", "ig" to "instagram", "yt" to "youtube", "fb" to "facebook",
        "gpay" to "google pay", "wa" to "whatsapp", "whats app" to "whatsapp", "gmail app" to "gmail",
        "play store" to "play store", "settings app" to "settings"
    )

    @Synchronized
    fun all(ctx: Context): List<App> {
        val now = System.currentTimeMillis()
        if (cache.isNotEmpty() && now - cacheAt < 60000) return cache
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        cache = pm.queryIntentActivities(main, 0)
            .map { App(it.loadLabel(pm).toString().trim(), it.activityInfo.packageName) }
            .filter { it.pkg != ctx.packageName && it.label.isNotEmpty() }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
        cacheAt = now
        return cache
    }

    fun labels(ctx: Context, limit: Int): List<String> =
        all(ctx).map { it.label }.distinct().take(limit)

    private fun lev(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + (if (a[i - 1] == b[j - 1]) 0 else 1))
                prev = tmp
            }
        }
        return dp[b.length]
    }

    fun find(ctx: Context, nameRaw: String): App? {
        var q = nameRaw.lowercase().trim()
        if (q.isEmpty()) return null
        q = ALIASES[q] ?: q
        var best: App? = null
        var bestScore = 0
        for (a in all(ctx)) {
            val l = a.label.lowercase()
            var score = when {
                l == q -> 100
                l.startsWith(q) -> 80
                l.split(" ").contains(q) -> 70
                l.contains(q) -> 60
                l.length > 2 && q.contains(l) -> 40
                a.pkg.lowercase().contains(q.replace(" ", "")) -> 30
                q.length >= 5 && l.length >= 5 && lev(q, l) <= 2 -> 25
                else -> 0
            }
            if (score > 0 && score < 100) score -= minOf(l.length - q.length, 15).coerceAtLeast(0) / 3
            if (score > bestScore) {
                bestScore = score
                best = a
            }
        }
        return best
    }
}

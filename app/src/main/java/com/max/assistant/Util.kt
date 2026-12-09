package com.max.assistant

import android.content.Context
import android.content.Intent

val CRIMSON = 0xFFDC143C.toInt()
val HOT = 0xFFFF1E27.toInt()
val BLACK = 0xFF000000.toInt()
val GREY = 0xFF8A8A8A.toInt()
val WHITE = 0xFFEDEDED.toInt()

fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density
fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun launchIntent(ctx: Context, i: Intent) {
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    ctx.startActivity(i)
}

/** Finds an installed launcher app by spoken name. Returns (package, label). */
fun findApp(ctx: Context, name: String): Pair<String, String>? {
    val pm = ctx.packageManager
    val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val q = name.lowercase().trim()
    val apps = pm.queryIntentActivities(main, 0).map { Pair(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
    return apps.firstOrNull { it.second.lowercase() == q }
        ?: apps.firstOrNull { it.second.lowercase().contains(q) }
        ?: apps.firstOrNull { it.second.length > 3 && q.contains(it.second.lowercase()) }
}

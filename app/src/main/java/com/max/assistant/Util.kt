package com.max.assistant

import android.content.Context

val CRIMSON = 0xFFDC143C.toInt()
val HOT = 0xFFFF1E27.toInt()
val BLACK = 0xFF000000.toInt()
val GREY = 0xFF8A8A8A.toInt()
val WHITE = 0xFFEDEDED.toInt()

fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density
fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

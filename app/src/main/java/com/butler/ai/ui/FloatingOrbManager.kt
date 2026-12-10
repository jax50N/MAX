package com.butler.ai.ui

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.*
import kotlin.math.*

enum class OrbState(val speed: Float, val wobble: Float) {
    IDLE(0f, 0f), LISTENING(1.4f, 0.16f), PROCESSING(3f, 0.10f), SPEAKING(2.2f, 0.24f)
}

/** A rippling sphere of dots, blue at the top fading to violet. */
private class DotSphere(context: Context) : View(context) {
    var state = OrbState.LISTENING
    private val rows = 46
    private val cols = 80
    private val bands = Array(8) { FloatArray(rows * cols * 2) }
    private val used = IntArray(8)
    private var time = 0f
    private var last = SystemClock.uptimeMillis()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        time += min(now - last, 50L) / 1000f * state.speed
        last = now
        used.fill(0)
        val radius = width * 0.36f
        for (r in 1 until rows) for (c in 0 until cols) {
            val lat = PI.toFloat() * r / rows
            val lon = 2f * PI.toFloat() * c / cols + time * 0.25f
            val x = sin(lat) * cos(lon)
            val y = -cos(lat)
            val z = sin(lat) * sin(lon)
            val d = 1f + state.wobble * (sin(3f * x + time) * cos(2.5f * y - time * 0.8f) + 0.5f * sin(4f * z + time * 1.3f))
            val band = (((y + 1f) / 2f) * 7.99f).toInt().coerceIn(0, 7)
            bands[band][used[band]++] = width / 2f + x * d * radius
            bands[band][used[band]++] = height / 2f + y * d * radius
        }
        paint.strokeWidth = width / 130f
        for (i in 0..7) {
            val t = (i - 3).coerceAtLeast(0) / 4f
            paint.color = Color.rgb((60 + 160 * t).toInt(), (170 - 60 * t).toInt(), 255)
            canvas.drawPoints(bands[i], 0, used[i], paint)
        }
        postInvalidateOnAnimation()
    }
}

class FloatingOrbManager(private val context: Context, private val onTap: () -> Unit) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var view: DotSphere? = null

    /** IDLE removes MAX from the screen; any other state shows it. */
        var onState: (OrbState) -> Unit = {}

    fun set(state: OrbState) {
        onState(state)
        if (state == OrbState.IDLE) return hide()
        view?.let { it.state = state; return }
        val size = (260 * context.resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        view = DotSphere(context).also {
            it.state = state
            it.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(Color.parseColor("#E6000000"))
            }
            it.contentDescription = "MAX. Tap to dismiss"
            it.setOnClickListener { onTap() }
            windows.addView(it, params)
        }
    }
    fun hide() { view?.let { windows.removeView(it) }; view = null }
}

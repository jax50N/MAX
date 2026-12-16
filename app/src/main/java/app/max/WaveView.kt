package app.max

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/** Central orb with rings that grow with the real mic level. Redraws only on change. */
class WaveView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(92, 225, 230) }
    var level = 0f
        set(v) { field = maxOf(v, field * 0.8f); if (v == 0f) field = 0f; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val base = minOf(width, height) * 0.18f
        for (ring in 3 downTo 1) {
            paint.alpha = 70 / ring
            canvas.drawCircle(x, y, base * (1f + ring * (0.12f + level * 0.5f)), paint)
        }
        paint.alpha = 255
        canvas.drawCircle(x, y, base, paint)
    }
}

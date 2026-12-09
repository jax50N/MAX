package com.max.assistant

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** Black/crimson panel with 45-degree chamfers (top-left, bottom-right) and a 60-degree chamfer (top-right). */
class ChamferDrawable(
    private val fill: Int,
    private val stroke: Int,
    private val cut: Float,
    private val sw: Float = 3f
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val h = sw / 2f
        val l = b.left + h
        val t = b.top + h
        val r = b.right - h
        val bt = b.bottom - h
        val d = cut * 0.577f
        path.reset()
        path.moveTo(l, t + cut)
        path.lineTo(l + cut, t)
        path.lineTo(r - d, t)
        path.lineTo(r, t + cut)
        path.lineTo(r, bt - cut)
        path.lineTo(r - cut, bt)
        path.lineTo(l, bt)
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = sw
        paint.strokeJoin = Paint.Join.MITER
        paint.color = stroke
        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

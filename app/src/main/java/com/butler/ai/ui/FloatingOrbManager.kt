package com.butler.ai.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.*
import kotlin.math.abs

enum class OrbState(val color: String) { IDLE("#5B6472"), LISTENING("#2E9E6B"), PROCESSING("#D69A2D"), SPEAKING("#3D6FD1") }

class FloatingOrbManager(private val context: Context, private val onTap: () -> Unit) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val orb = View(context)
    private val pulse = ValueAnimator.ofFloat(1f, 0.75f).apply {
        duration = 600; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
        addUpdateListener { val v = it.animatedValue as Float; orb.scaleX = v; orb.scaleY = v }
    }

    fun show() {
        val size = (58 * context.resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        params.gravity = Gravity.TOP or Gravity.START
        params.y = size * 4
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        orb.setOnTouchListener { _, e ->
            val dx = e.rawX - downX; val dy = e.rawY - downY
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false }
                MotionEvent.ACTION_MOVE -> if (moved || abs(dx) > 20 || abs(dy) > 20) {
                    moved = true; params.x = startX + dx.toInt(); params.y = startY + dy.toInt()
                    windows.updateViewLayout(orb, params)
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap()
            }
            true
        }
        orb.contentDescription = "Talk to Butler"
        set(OrbState.IDLE)
        windows.addView(orb, params)
    }
    fun set(state: OrbState) {
        val base = Color.parseColor(state.color)
        orb.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(base); setStroke(6, Color.parseColor("#D8C08A")) }
        if (state == OrbState.IDLE) { pulse.cancel(); orb.scaleX = 1f; orb.scaleY = 1f } else if (!pulse.isStarted) pulse.start()
    }
    fun hide() { pulse.cancel(); if (orb.isAttachedToWindow) windows.removeView(orb) }
}

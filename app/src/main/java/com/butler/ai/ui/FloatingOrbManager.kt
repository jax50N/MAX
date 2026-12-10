package com.butler.ai.ui

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.*

enum class OrbState(val color: String) { IDLE("#887A8A99"), LISTENING("#2E9E6B"), PROCESSING("#D69A2D"), SPEAKING("#3D6FD1") }

class FloatingOrbManager(private val context: Context, private val onTap: () -> Unit) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val orb = View(context)

    fun show() {
        val size = (52 * context.resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        orb.setOnClickListener { onTap() }
        orb.contentDescription = "Talk to Butler"
        set(OrbState.IDLE)
        windows.addView(orb, params)
    }
    fun set(state: OrbState) {
        orb.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor(state.color)) }
    }
    fun hide() { if (orb.isAttachedToWindow) windows.removeView(orb) }
}

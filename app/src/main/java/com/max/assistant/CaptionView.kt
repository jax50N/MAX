package com.max.assistant

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Chamfered, touch-through caption bubble: shows what MAX hears and says. No input, no buttons. */
class CaptionView(c: Context) : LinearLayout(c) {
    private val status = TextView(c)
    private val body = TextView(c)

    init {
        orientation = VERTICAL
        background = ChamferDrawable(BLACK, CRIMSON, c.dpf(16f), c.dpf(2f))
        setPadding(c.dp(16), c.dp(12), c.dp(16), c.dp(14))

        val head = LinearLayout(c)
        head.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(c)
        title.text = "MAX //"
        title.setTextColor(CRIMSON)
        title.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        title.textSize = 14f
        title.letterSpacing = 0.15f
        head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        status.setTextColor(GREY)
        status.textSize = 10f
        status.typeface = Typeface.MONOSPACE
        head.addView(status)
        addView(head)

        body.setTextColor(WHITE)
        body.typeface = Typeface.MONOSPACE
        body.textSize = 14f
        body.maxLines = 5
        body.ellipsize = TextUtils.TruncateAt.END
        addView(body, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = c.dp(6) })
    }

    fun set(statusText: String, text: String) {
        status.text = statusText
        body.text = text
    }
}

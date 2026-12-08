package com.max.assistant

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Expanded chamfered command HUD shown over the current app. */
class HudView(private val c: Context) : LinearLayout(c) {
    var onSend: ((String) -> Unit)? = null
    var onMic: (() -> Unit)? = null
    var onCam: (() -> Unit)? = null
    var onScreen: (() -> Unit)? = null
    var onClose: (() -> Unit)? = null

    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val status = TextView(c)
    private val out = TextView(c)
    private val scroll = ScrollView(c)
    private val input = EditText(c)

    init {
        orientation = VERTICAL
        background = ChamferDrawable(BLACK, CRIMSON, c.dpf(20f), c.dpf(2f))
        setPadding(c.dp(18), c.dp(16), c.dp(18), c.dp(16))

        val head = LinearLayout(c)
        head.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(c)
        title.text = "MAX //"
        title.setTextColor(CRIMSON)
        title.typeface = bold
        title.textSize = 16f
        title.letterSpacing = 0.15f
        head.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        status.text = "READY"
        status.setTextColor(GREY)
        status.textSize = 10f
        status.typeface = Typeface.MONOSPACE
        head.addView(status)
        val close = TextView(c)
        close.text = "   X"
        close.setTextColor(HOT)
        close.typeface = bold
        close.textSize = 16f
        close.setOnClickListener { onClose?.invoke() }
        head.addView(close)
        addView(head)

        out.text = "MAX online. Type or speak a command."
        out.setTextColor(WHITE)
        out.typeface = Typeface.MONOSPACE
        out.textSize = 13f
        scroll.addView(out)
        addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, c.dp(150)).apply { topMargin = c.dp(10) })

        input.hint = "COMMAND_"
        input.setHintTextColor(GREY)
        input.setTextColor(WHITE)
        input.typeface = Typeface.MONOSPACE
        input.textSize = 14f
        input.isSingleLine = true
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        input.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) { send(); true } else false
        }
        addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = c.dp(8) })

        val row = LinearLayout(c)
        row.addView(btn("MIC", false) { onMic?.invoke() }, cell())
        row.addView(btn("CAM", false) { onCam?.invoke() }, cell())
        row.addView(btn("SCR", false) { onScreen?.invoke() }, cell())
        row.addView(btn("SEND", true) { send() }, cell())
        addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = c.dp(10) })
    }

    private fun cell() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = c.dp(6) }

    private fun btn(t: String, filled: Boolean, f: () -> Unit): TextView {
        val b = TextView(c)
        b.text = t
        b.gravity = Gravity.CENTER
        b.typeface = bold
        b.textSize = 12f
        b.setTextColor(if (filled) BLACK else CRIMSON)
        b.background = ChamferDrawable(if (filled) CRIMSON else BLACK, CRIMSON, c.dpf(8f), c.dpf(1.5f))
        b.setPadding(0, c.dp(10), 0, c.dp(10))
        b.setOnClickListener { f() }
        return b
    }

    private fun send() {
        val t = input.text.toString().trim()
        if (t.isNotEmpty()) {
            input.setText("")
            onSend?.invoke(t)
        }
    }

    fun inputText(): String = input.text.toString().trim()
    fun setInputText(s: String) { input.setText(s); input.setSelection(s.length) }
    fun setStatus(s: String) { status.text = s }
    fun setOutput(s: String) {
        out.text = s
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            onClose?.invoke()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

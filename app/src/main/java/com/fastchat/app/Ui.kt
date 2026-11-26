package com.fastchat.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

object C {
    val primary = Color.parseColor("#6366F1")
    val primarySoft = Color.parseColor("#E4E4FF")
    val bgLight = Color.parseColor("#F1F0F7")
    val text = Color.parseColor("#1B1B24")
    val muted = Color.parseColor("#6B6B7B")
    val danger = Color.parseColor("#D64545")
    val dark = Color.parseColor("#0B1020")
    val darkPanel = Color.parseColor("#141A33")
    val darkChip = Color.parseColor("#1E2650")
    val accentText = Color.parseColor("#A5A8FF")
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.rounded(color: Int, radiusDp: Int = 16, strokeColor: Int? = null): GradientDrawable {
    val d = GradientDrawable()
    d.setColor(color)
    d.cornerRadius = dp(radiusDp).toFloat()
    if (strokeColor != null) d.setStroke(dp(1), strokeColor)
    return d
}

fun Context.label(text: String, sizeSp: Float = 14f, color: Int = C.text, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = sizeSp
    t.setTextColor(color)
    if (bold) t.setTypeface(t.typeface, Typeface.BOLD)
    return t
}

fun Context.pill(text: String, bg: Int, fg: Int, onClick: () -> Unit): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = 14f
    t.setTextColor(fg)
    t.gravity = Gravity.CENTER
    t.setPadding(dp(14), dp(10), dp(14), dp(10))
    t.background = rounded(bg, 22)
    t.isClickable = true
    t.setOnClickListener { onClick() }
    return t
}

fun Context.card(): LinearLayout {
    val l = LinearLayout(this)
    l.orientation = LinearLayout.VERTICAL
    l.setPadding(dp(16), dp(16), dp(16), dp(16))
    l.background = rounded(Color.WHITE, 20)
    return l
}

fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight)

fun LinearLayout.addTo(v: View, w: Int = MATCH, h: Int = WRAP, weight: Float = 0f,
                       l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): View {
    val p = LinearLayout.LayoutParams(w, h, weight)
    p.setMargins(context.dp(l), context.dp(t), context.dp(r), context.dp(b))
    addView(v, p)
    return v
}

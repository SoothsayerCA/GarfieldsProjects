package com.garfield.swingsync

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Small helpers so screens can be built in code without layout files. */
object Ui {
    val GREEN: Int = Color.parseColor("#1B6A39")
    val RED: Int = Color.parseColor("#E0352B")
    val INK: Int = Color.parseColor("#10231A")
    val MUTED: Int = Color.parseColor("#4B5F54")
    val PANEL: Int = Color.parseColor("#CC0B140F")

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    fun button(c: Context, label: String, color: Int = GREEN, onClick: () -> Unit): Button {
        return Button(c).apply {
            text = label
            isAllCaps = false
            textSize = 17f
            setTextColor(Color.WHITE)
            minHeight = dp(c, 52)
            background = GradientDrawable().apply {
                cornerRadius = dp(c, 12).toFloat()
                setColor(color)
            }
            backgroundTintList = null
            setOnClickListener { onClick() }
        }
    }

    fun text(c: Context, s: String, size: Float = 16f, color: Int = INK, bold: Boolean = false): TextView {
        return TextView(c).apply {
            text = s
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }
    }

    fun column(c: Context, padDp: Int = 16): LinearLayout {
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(c, padDp)
            setPadding(p, p, p, p)
            gravity = Gravity.TOP
        }
    }

    fun gap(c: Context, heightDp: Int = 12): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(c, heightDp) }
    }

    fun tint(b: Button, color: Int) {
        (b.background as? GradientDrawable)?.setColor(color)
        b.backgroundTintList = null
    }

    @Suppress("unused")
    fun stateList(color: Int): ColorStateList = ColorStateList.valueOf(color)
}

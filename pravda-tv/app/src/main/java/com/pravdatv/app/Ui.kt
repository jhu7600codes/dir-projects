package com.pravdatv.app

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** the settings screens: a plain list of big, remote-friendly buttons and text, built in code */
object Ui {
    private fun dp(a: Activity, v: Int) = (v * a.resources.displayMetrics.density).toInt()

    fun page(a: Activity, title: String): LinearLayout {
        val list = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 48), dp(a, 24), dp(a, 48), dp(a, 32))
        }
        val head = TextView(a).apply {
            text = title
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            setPadding(0, 0, 0, dp(a, 12))
        }
        val outer = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(head); addView(list) }
        outer.setPadding(dp(a, 0), dp(a, 8), 0, 0)
        a.setContentView(ScrollView(a).apply { addView(outer); isFillViewport = true })
        // title gets the same side padding as the list
        head.setPadding(dp(a, 48), dp(a, 16), dp(a, 48), 0)
        return list
    }

    fun clear(list: LinearLayout) = list.removeAllViews()

    fun text(list: LinearLayout, s: String, warn: Boolean = false, dim: Boolean = false): TextView {
        val a = list.context as Activity
        return TextView(a).apply {
            text = s
            textSize = if (dim) 14f else 17f
            setTextColor(when { warn -> 0xFFFF6B6B.toInt(); dim -> 0x99FFFFFF.toInt(); else -> 0xE6FFFFFF.toInt() })
            setPadding(0, dp(a, 8), 0, dp(a, 8))
            list.addView(this)
        }
    }

    fun button(list: LinearLayout, s: String, onClick: () -> Unit): TextView {
        val a = list.context as Activity
        return TextView(a).apply {
            text = s
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(R.drawable.btn_bg)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(a, 20), dp(a, 14), dp(a, 20), dp(a, 14))
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
            list.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(a, 8) })
            if (list.childCount == 1 || list.getChildAt(0) !is TextView || list.findFocus() == null) post { if (list.findFocus() == null) requestFocus() }
        }
    }

    fun toast(a: Activity, s: String) = Toast.makeText(a, s, Toast.LENGTH_SHORT).show()
}

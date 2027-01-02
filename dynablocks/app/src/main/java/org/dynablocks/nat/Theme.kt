package org.dynablocks.nat

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.TextView

/** dark, flat, chunky: the old (2015-2017) mobile game-platform app look */
object T {
    const val BG = 0xFF191B1D.toInt()
    const val BAR = 0xFF232527.toInt()
    const val CARD = 0xFF2A2C2E.toInt()
    const val CARD2 = 0xFF393B3D.toInt()
    const val LINE = 0xFF3A3C3E.toInt()
    const val TEXT = 0xFFFFFFFF.toInt()
    const val SUB = 0xFFB8B8B8.toInt()
    const val DIM = 0xFF7A7C7E.toInt()
    const val BLUE = 0xFF00A2FF.toInt()
    const val GREEN = 0xFF02B757.toInt()
    const val RED = 0xFFE2231A.toInt()
    const val ONLINE = 0xFF00A2FF.toInt()
    const val INGAME = 0xFF02B757.toInt()

    val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val REG: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.dpf(v: Float) = v * resources.displayMetrics.density

fun Context.rounded(color: Int, radiusDp: Float = 3f, stroke: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color); cornerRadius = dpf(radiusDp)
        if (stroke != 0) setStroke(dp(1), stroke)
    }

fun Context.pressable(color: Int, radiusDp: Float = 3f): RippleDrawable =
    RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), rounded(color, radiusDp), rounded(Color.WHITE, radiusDp))

fun Context.label(text: CharSequence, sp: Float = 14f, color: Int = T.TEXT, face: Typeface = T.REG, lines: Int = 0): TextView =
    TextView(this).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = face
        if (lines > 0) { maxLines = lines; ellipsize = android.text.TextUtils.TruncateAt.END }
        includeFontPadding = false
    }

fun Context.button(text: String, color: Int, sp: Float = 15f, onClick: () -> Unit): TextView =
    label(text, sp, T.TEXT, T.BOLD).apply {
        gravity = Gravity.CENTER
        background = pressable(color)
        setPadding(dp(14), dp(11), dp(14), dp(11))
        isClickable = true
        setOnClickListener { onClick() }
    }

fun View.onTap(f: () -> Unit): View { isClickable = true; setOnClickListener { f() }; return this }

fun compact(n: Long): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fm", n / 1_000_000.0).replace(".0m", "m")
    n >= 1_000 -> String.format(java.util.Locale.US, "%.1fk", n / 1_000.0).replace(".0k", "k")
    else -> n.toString()
}

package com.pravdatv.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.PI
import kotlin.math.sin

/**
 * the logo bug. every couple of minutes the letters of ПРАВДА jump one after another, in a wave,
 * like the big channels' logos do. (the дети logo stays still.)
 */
class LogoView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : AppCompatImageView(context, attrs) {
    /** true while the main logo is shown: only that one has its letters cut out */
    var main = true
        set(v) { field = v; setImageResource(if (v) R.drawable.logo_main else R.drawable.logo_deti) }

    private val base: Bitmap by lazy { decode(R.drawable.logo_wave_base) }
    private val letters: List<Bitmap> by lazy { LETTERS.map { decode(it) } }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var waveStart = 0L
    private var lastWave = System.currentTimeMillis()

    /** called when a wave has finished (the tv then flips the logo over to the title) */
    var onWaveDone: (() -> Unit)? = null

    private fun decode(id: Int) = BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })

    fun wave() { waveStart = System.currentTimeMillis(); invalidate() }

    override fun onDraw(canvas: Canvas) {
        val now = System.currentTimeMillis()
        if (main && waveStart == 0L && now - lastWave > EVERY_MS && rotationX == 0f) wave()
        val t = now - waveStart
        if (!main || waveStart == 0L || t > LETTER_MS + DELAY_MS * (LETTERS.size - 1)) {
            if (waveStart != 0L) { waveStart = 0L; lastWave = now; onWaveDone?.let { post(it) } }
            super.onDraw(canvas)
            // keep checking for the next wave, cheaply
            postInvalidateDelayed(1_000)
            return
        }
        canvas.save()
        canvas.translate(paddingLeft.toFloat(), paddingTop.toFloat())
        canvas.concat(imageMatrix)
        canvas.drawBitmap(base, 0f, 0f, paint)
        val jump = base.height * 0.28f
        letters.forEachIndexed { i, b ->
            val lt = (t - i * DELAY_MS).coerceIn(0, LETTER_MS) / LETTER_MS.toFloat()
            canvas.drawBitmap(b, 0f, -jump * sin(lt * PI).toFloat(), paint)
        }
        canvas.restore()
        postInvalidateOnAnimation()
    }

    companion object {
        private const val EVERY_MS = 120_000L
        private const val LETTER_MS = 420L
        private const val DELAY_MS = 70L
        private val LETTERS = listOf(
            R.drawable.logo_wave_0, R.drawable.logo_wave_1, R.drawable.logo_wave_2, R.drawable.logo_wave_3,
            R.drawable.logo_wave_4, R.drawable.logo_wave_5, R.drawable.logo_wave_6,
        )
    }
}

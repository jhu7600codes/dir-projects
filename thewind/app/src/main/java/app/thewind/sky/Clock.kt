package app.thewind.sky

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.floor

enum class Phase(val label: String) { DAY("day"), NIGHT("night"), TRIAN("trian") }

/**
 * 36 hour days, 0:00 to 35:59.
 * trian locked:   day 8:00-19:59, night 20:00-7:59 (wrapping past 35:59)
 * trian unlocked: day 8:00-19:59, night 20:00-31:59, trian 32:00-7:59 (wrapping)
 */
object Clock {
    const val DAY_HOURS = 36f
    const val DAY_START = 8f
    const val NIGHT_START = 20f
    const val TRIAN_START = 32f

    fun wrap(h: Float): Float {
        var x = h % DAY_HOURS
        if (x < 0) x += DAY_HOURS
        return x
    }

    fun phase(h: Float, trian: Boolean): Phase {
        val x = wrap(h)
        return when {
            x >= DAY_START && x < NIGHT_START -> Phase.DAY
            trian && (x >= TRIAN_START || x < DAY_START) -> Phase.TRIAN
            else -> Phase.NIGHT
        }
    }

    fun format(h: Float): String {
        val x = wrap(h)
        val hh = floor(x).toInt()
        val mm = floor((x - hh) * 60f).toInt().coerceIn(0, 59)
        return "%d:%02d".format(hh, mm)
    }

    /** sky gradient top/bottom + ambient tint + how dark the city should be (0 day..1 night) */
    data class Look(val top: Color, val bottom: Color, val haze: Color, val dark: Float, val green: Float)

    private val dayLook = Look(Color(0xFF3E8ED0), Color(0xFFBFE3F5), Color(0xFFFFFFFF), 0f, 0f)
    private val duskLook = Look(Color(0xFF3B3F78), Color(0xFFF09A6A), Color(0xFFFFC9A0), 0.45f, 0f)
    private val nightLook = Look(Color(0xFF070B1C), Color(0xFF1B2547), Color(0xFF6F7FB8), 1f, 0f)
    // trian: properly green. not too bright, not too dark, mostly... green
    private val trianLook = Look(Color(0xFF1E5E2E), Color(0xFF7FC27A), Color(0xFFB8F0A8), 0.45f, 1f)

    private fun mix(a: Look, b: Look, t: Float) = Look(
        lerp(a.top, b.top, t), lerp(a.bottom, b.bottom, t), lerp(a.haze, b.haze, t),
        a.dark + (b.dark - a.dark) * t, a.green + (b.green - a.green) * t,
    )

    private fun smooth(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3 - 2 * c) }

    /** smooth transitions: about an hour and a half of blending around every boundary */
    fun look(h: Float, trian: Boolean): Look {
        val x = wrap(h)
        val blend = 1.5f
        // distance helpers on the circle
        fun near(edge: Float): Float { // -blend..blend, signed time since the edge
            var d = x - edge
            if (d > DAY_HOURS / 2) d -= DAY_HOURS
            if (d < -DAY_HOURS / 2) d += DAY_HOURS
            return d
        }
        val sunrise = near(DAY_START)
        val sunset = near(NIGHT_START)
        val trianEdge = near(TRIAN_START)
        return when {
            // dawn: whatever came before -> day
            kotlin.math.abs(sunrise) < blend -> {
                val before = if (trian) trianLook else nightLook
                val t = (sunrise + blend) / (2 * blend)
                if (t < 0.5f) mix(before, duskLook, smooth(t * 2)) else mix(duskLook, dayLook, smooth(t * 2 - 1))
            }
            kotlin.math.abs(sunset) < blend -> {
                val t = (sunset + blend) / (2 * blend)
                if (t < 0.5f) mix(dayLook, duskLook, smooth(t * 2)) else mix(duskLook, nightLook, smooth(t * 2 - 1))
            }
            trian && kotlin.math.abs(trianEdge) < blend -> {
                mix(nightLook, trianLook, smooth((trianEdge + blend) / (2 * blend)))
            }
            else -> when (phase(x, trian)) {
                Phase.DAY -> dayLook
                Phase.NIGHT -> nightLook
                Phase.TRIAN -> trianLook
            }
        }
    }

    /** 0..1 progress of the sun across its arc (day), the moon (night) or trian's sun */
    fun arc(h: Float, trian: Boolean): Float {
        val x = wrap(h)
        return when (phase(x, trian)) {
            Phase.DAY -> (x - DAY_START) / (NIGHT_START - DAY_START)
            Phase.NIGHT -> {
                val len = if (trian) TRIAN_START - NIGHT_START else DAY_HOURS - NIGHT_START + DAY_START
                wrap(x - NIGHT_START) / len
            }
            Phase.TRIAN -> wrap(x - TRIAN_START) / (DAY_HOURS - TRIAN_START + DAY_START)
        }
    }
}

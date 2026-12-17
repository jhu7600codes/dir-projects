package com.fluffball.sim.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.fluffball.sim.pet.Mood
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class VisionResult(
    val mood: Mood,
    val reaction: String,
    val saw: String,
    /** true when the frame was judged on-device instead of by gemini. */
    val local: Boolean,
)

sealed class VisionException(message: String) : Exception(message) {
    class NoInternet : VisionException("no internet connection")
    class BadKey(detail: String) : VisionException("the api key was rejected: $detail")
    class ModelNotFound(model: String) : VisionException("model \"$model\" was not found at this api url")
    class Quota : VisionException("rate limit or quota reached, try again later")
    class Timeout : VisionException("gemini took too long to answer")
    class BadUrl(detail: String) : VisionException("the api base url is invalid: $detail")
    class Blocked(reason: String) : VisionException("gemini refused to look at that frame ($reason)")
    class Server(code: Int, detail: String) : VisionException("server error $code: $detail")
    class Http(code: Int, detail: String) : VisionException("request failed ($code): $detail")
    class BadResponse(detail: String) : VisionException("gemini sent an answer i couldn't read: $detail")
}

object Frames {
    /** scales so the longest side is at most [maxSide] and encodes as jpeg. */
    fun toJpeg(src: Bitmap, maxSide: Int = 768, quality: Int = 80): ByteArray {
        val longest = max(src.width, src.height)
        val scaled = if (longest > maxSide) {
            val f = maxSide.toFloat() / longest
            Bitmap.createScaledBitmap(src, (src.width * f).roundToInt().coerceAtLeast(1), (src.height * f).roundToInt().coerceAtLeast(1), true)
        } else src
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== src) scaled.recycle()
        return out.toByteArray()
    }
}

/**
 * tiny on-device "vision" used offline or without an api key: brightness, colors and motion
 * between looks. not smart, but honest about what it can tell.
 */
class LocalVision {
    private var lastLum: FloatArray? = null

    private val hueNames = arrayOf(
        "red", "orange", "yellow", "lime", "green", "green",
        "teal", "sky blue", "blue", "purple", "purple", "pink",
    )

    fun analyze(frame: Bitmap): VisionResult {
        val size = 32
        val small = Bitmap.createScaledBitmap(frame, size, size, true)
        val px = IntArray(size * size)
        small.getPixels(px, 0, size, 0, 0, size, size)
        if (small !== frame) small.recycle()

        val hsv = FloatArray(3)
        val bins = FloatArray(12)
        val lum = FloatArray(px.size)
        var lumSum = 0f
        var satSum = 0f
        for (i in px.indices) {
            val c = px[i]
            val l = (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
            lum[i] = l
            lumSum += l
            Color.colorToHSV(c, hsv)
            satSum += hsv[1]
            if (hsv[1] > 0.25f && hsv[2] > 0.2f) {
                bins[(hsv[0] / 30f).toInt().coerceIn(0, 11)] += hsv[1] * hsv[2]
            }
        }
        val avgLum = lumSum / px.size
        val avgSat = satSum / px.size
        val prev = lastLum
        val motion = if (prev != null) {
            var d = 0f
            for (i in lum.indices) d += abs(lum[i] - prev[i])
            d / lum.size
        } else 0f
        lastLum = lum

        var best = 0
        for (i in bins.indices) if (bins[i] > bins[best]) best = i
        val colorful = bins[best] > px.size * 0.06f
        val color = hueNames[best]

        return when {
            avgLum < 0.07f -> VisionResult(Mood.SLEEPY, "it's pitch black... is it bedtime?", "almost nothing, it's very dark", true)
            motion > 0.16f -> VisionResult(Mood.CURIOUS, "whoa, something moved! what was that?", "a lot changed since my last look", true)
            avgLum > 0.88f -> VisionResult(Mood.CURIOUS, "so bright! *squints*", "a very bright scene", true)
            colorful && avgSat > 0.35f -> VisionResult(Mood.HAPPY, "so much $color! i love it!", "something bright and $color", true)
            avgSat < 0.1f && avgLum < 0.35f -> VisionResult(Mood.LONELY, "everything looks grey and gloomy...", "a dim, grey scene", true)
            colorful -> VisionResult(Mood.CURIOUS, "hmm, lots of $color. what is it?", "a mostly $color scene", true)
            else -> VisionResult(Mood.CURIOUS, "hmm, i see shapes... can't tell what though", "a plain scene without strong colors", true)
        }
    }
}

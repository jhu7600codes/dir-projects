package app.deanara.ui

import android.media.*
import kotlin.math.*

/** little sounds made from maths, no files */
class Sfx {
    var on = true; private val RATE = 22050; private val made = HashMap<String, AudioTrack?>(); private val rnd = java.util.Random(4)
    private class Buf(sec: Float, val rate: Int) { val d = FloatArray((sec * rate).toInt()) }
    private fun Buf.tone(f0: Float, sec: Float, v: Float, f1: Float = f0, at: Float = 0f, square: Boolean = false) { var p = 0.0; val s = (at * rate).toInt(); val n = (sec * rate).toInt(); for (i in 0 until n) if (s + i < d.size) { val k = i / n.toFloat(); p += 2 * PI * f0 * (f1 / f0).toDouble().pow(k.toDouble()) / rate; val w = if (square) sign(sin(p)) * .6 else sin(p); d[s + i] += (w * v * (1 - k).pow(2) * min(1f, i / 60f)).toFloat() } }
    private fun Buf.hiss(sec: Float, v: Float, cut: Float) { var l = 0f; val n = (sec * rate).toInt(); for (i in 0 until min(n, d.size)) { l += (rnd.nextFloat() * 2 - 1 - l) * cut; d[i] += l * v * (1 - i / n.toFloat()).pow(2) } }
    private fun make(k: String): AudioTrack? = runCatching {
        val b = Buf(when (k) { "win", "lose", "bell" -> .75f; else -> .25f }, RATE).apply { when (k) {
            "tap" -> tone(520f, .05f, .16f); "step" -> hiss(.05f, .3f, .2f); "coin" -> { tone(880f, .09f, .22f); tone(1320f, .15f, .22f, at = .07f) }; "stamp" -> { hiss(.16f, 1.6f, .14f); tone(110f, .17f, .8f, 45f) }; "shot" -> hiss(.1f, .8f, .5f); "far" -> hiss(.07f, .2f, .3f); "hit" -> tone(190f, .12f, .25f, 80f, square = true)
            "win" -> listOf(523f, 659f, 784f, 1047f).forEachIndexed { i, f -> tone(f, .24f, .25f, at = i * .11f) }; "lose" -> listOf(392f, 330f, 262f).forEachIndexed { i, f -> tone(f, .3f, .25f, at = i * .16f) }; "page" -> hiss(.22f, .4f, .35f); "bad" -> tone(160f, .2f, .22f, 110f, square = true); "bell" -> tone(740f, .7f, .28f) } }
        val s = ShortArray(b.d.size) { (b.d[it].coerceIn(-1f, 1f) * 32000).toInt().toShort() }
        AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(s.size * 2).build().also { it.write(s, 0, s.size) }
    }.getOrNull()
    fun play(k: String) { if (!on) return; val t = made.getOrPut(k) { make(k) } ?: return; runCatching { if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop(); t.reloadStaticData(); t.play() } }
}

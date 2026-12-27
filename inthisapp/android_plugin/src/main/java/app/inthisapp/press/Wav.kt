package app.inthisapp.press

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** 16 bit mono sound in memory */
class Wav(val rate: Int, val samples: ShortArray) {
    val ms get() = (samples.size * 1000L / rate).toInt()

    /** cuts the silence some voices put around every line */
    fun trimmed(): Wav {
        val loud = 200
        val pad = rate / 25
        val first = samples.indexOfFirst { abs(it.toInt()) > loud }
        if (first < 0) return this
        val last = samples.indexOfLast { abs(it.toInt()) > loud }
        return Wav(rate, samples.copyOfRange(maxOf(0, first - pad), minOf(samples.size, last + pad * 2)))
    }

    fun save(file: File) {
        val size = samples.size * 2
        val b = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        b.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(size)
        b.asShortBuffer().put(samples)
        file.writeBytes(b.array())
    }

    companion object {
        /** tolerant on purpose: some tts engines write a wrong data size into the header */
        fun load(file: File): Wav {
            val raw = file.readBytes()
            val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            require(raw.size > 44 && String(raw, 0, 4) == "RIFF") { "${file.name} is not a wav file" }
            var at = 12
            var channels = 1
            var rate = 22050
            var bits = 16
            while (at + 8 <= raw.size) {
                val id = String(raw, at, 4)
                val size = b.getInt(at + 4)
                val body = at + 8
                if (id == "fmt ") {
                    channels = b.getShort(body + 2).toInt()
                    rate = b.getInt(body + 4)
                    bits = b.getShort(body + 14).toInt()
                } else if (id == "data") {
                    require(bits == 16) { "${file.name} has $bits bit sound" }
                    val bytes = if (size <= 0 || size > raw.size - body) raw.size - body else size
                    val frames = bytes / 2 / channels
                    return Wav(rate, ShortArray(frames) { b.getShort(body + it * channels * 2) })
                }
                if (size < 0) break
                at = body + size + (size and 1)
            }
            error("${file.name} has no sound in it")
        }
    }
}

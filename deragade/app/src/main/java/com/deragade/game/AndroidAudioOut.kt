package com.deragade.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

class AndroidAudioOut : AudioOut {
    override val sampleRate = 44100
    private val track: AudioTrack

    init {
        val min = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(min, 256 * 2 * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
    }

    override fun write(buf: ShortArray, n: Int) = track.write(buf, 0, n)
    override fun playedFrames() = track.playbackHeadPosition.toLong() and 0xffffffffL
    override val playing get() = track.playState == AudioTrack.PLAYSTATE_PLAYING
    override fun start() = track.play()
    override fun pause() = track.pause()
    override fun resume() = track.play()
    override fun release() { try { track.flush() } catch (_: Exception) {}; track.release() }
}

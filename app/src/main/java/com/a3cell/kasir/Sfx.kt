package com.a3cell.kasir

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

// Tap SFX (Kaii 2026-12-23): short soft pop synthesized in code — no sample
// file, nothing copyrighted, no binary asset to push. Respects silent/vibrate
// ringer mode. Compose clickables make no system click, so no double sound.
object Sfx {
    var enabled: Boolean = true
    private const val RATE = 44100

    private fun pcm(notes: List<Pair<Double, Double>>): ShortArray {
        // notes: (frequency Hz, seconds); exponential decay envelope per note.
        val total = notes.sumOf { (it.second * RATE).toInt() }
        val buf = ShortArray(total)
        var pos = 0
        for ((freq, secs) in notes) {
            val n = (secs * RATE).toInt()
            for (i in 0 until n) {
                val t = i.toDouble() / RATE
                val attack = (i / (0.003 * RATE)).coerceAtMost(1.0)
                val env = attack * exp(-t * 55.0)
                buf[pos++] = (sin(2 * PI * freq * t) * env * 0.32 * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return buf
    }

    private val tapBuf by lazy { pcm(listOf(950.0 to 0.04)) }
    private val successBuf by lazy { pcm(listOf(880.0 to 0.07, 1318.0 to 0.11)) }

    private fun play(buf: ShortArray, label: String) {
        if (!enabled) return
        try {
            val ctx = LocalContextHolder.ctx
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
                .setAudioFormat(AudioFormat.Builder()
                    .setSampleRate(RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build())
                .setBufferSizeInBytes(buf.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(buf, 0, buf.size)
            track.setNotificationMarkerPosition(buf.size)
            track.setPlaybackPositionUpdateListener(
                object : AudioTrack.OnPlaybackPositionUpdateListener {
                    override fun onMarkerReached(t: AudioTrack?) { t?.release() }
                    override fun onPeriodicNotification(t: AudioTrack?) {}
                })
            track.play()
            Log.d("A3CellSfx", label)
        } catch (e: Exception) {
            // Sound must never break a tap.
        }
    }

    fun tap() = play(tapBuf, "tap")
    fun success() = play(successBuf, "success")
}

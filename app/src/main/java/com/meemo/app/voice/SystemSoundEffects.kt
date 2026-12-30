package com.meemo.app.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Pure-Kotlin sci-fi sound effect synthesizer using Android [AudioTrack].
 * Zero external audio assets needed: produces crisp futuristic boot power-up sweep,
 * subtle panel-unlock ticks, and a warm activation lock-in chord.
 */
object SystemSoundEffects {

    private const val SAMPLE_RATE = 44_100

    suspend fun playInitializingSweep() = withContext(Dispatchers.Default) {
        val durationSec = 0.85
        val count = (SAMPLE_RATE * durationSec).toInt()
        val pcm = ShortArray(count)
        var phase1 = 0.0
        var phase2 = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val progress = t / durationSec
            // Smooth upward futuristic power-up sweep + gentle harmonic shimmer
            val freq1 = 220.0 + 660.0 * progress * progress
            val freq2 = freq1 * 1.5
            phase1 += 2.0 * PI * freq1 / SAMPLE_RATE
            phase2 += 2.0 * PI * freq2 / SAMPLE_RATE
            val env = sin(PI * progress).coerceIn(0.0, 1.0) * 0.28
            val sample = (sin(phase1) * 0.72 + sin(phase2) * 0.28) * env
            pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        playPcm(pcm)
    }

    suspend fun playPanelUnlockTick(pitchMultiplier: Float = 1f) = withContext(Dispatchers.Default) {
        val durationSec = 0.08
        val count = (SAMPLE_RATE * durationSec).toInt()
        val pcm = ShortArray(count)
        val freq = 760.0 * pitchMultiplier.coerceIn(0.7f, 1.8f)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 36.0) * 0.16
            val sample = sin(2.0 * PI * freq * t) * env
            pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        playPcm(pcm)
    }

    suspend fun playAllActivatedChord() = withContext(Dispatchers.Default) {
        val durationSec = 0.65
        val count = (SAMPLE_RATE * durationSec).toInt()
        val pcm = ShortArray(count)
        // Bright uplifting cyan-style C5 - E5 - G5 - C6 shimmer chord
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            var mix = 0.0
            for (idx in notes.indices) {
                val onset = idx * 0.055
                if (t >= onset) {
                    val dt = t - onset
                    val env = exp(-dt * 4.5) * 0.11
                    mix += sin(2.0 * PI * notes[idx] * dt) * env
                }
            }
            pcm[i] = (mix * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        playPcm(pcm)
    }

    private fun playPcm(pcm: ShortArray) {
        var track: AudioTrack? = null
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(pcm.size * 2)

            track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            val sleepMs = ((pcm.size * 1000L) / SAMPLE_RATE) + 40L
            Thread.sleep(sleepMs)
        } catch (_: Exception) {
            // Never crash if audio device is busy or unavailable
        } finally {
            try {
                track?.stop()
                track?.release()
            } catch (_: Exception) {
            }
        }
    }
}

package com.dinkcam.app.media

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Synthesizes crisp sine-wave chimes matching `playBeep(freq, duration)` in `picklecam.js`:
 * - 880 Hz (200ms): Match recording started
 * - 1200 Hz (150ms): Smart / Manual highlight detected
 * - 440 Hz (300ms): Match recording stopped
 */
object SoundEffects {

    private val scope = CoroutineScope(Dispatchers.Default)

    fun playRecordStartBeep() = playBeep(880.0, 200)
    fun playHighlightChime() = playBeep(1200.0, 150)
    fun playRecordStopBeep() = playBeep(440.0, 300)

    fun playBeep(frequencyHz: Double, durationMs: Int) {
        scope.launch {
            runCatching {
                val sampleRate = 22_050
                val numSamples = ((sampleRate * durationMs) / 1000).coerceAtLeast(256)
                val samples = ShortArray(numSamples)
                val durationSec = durationMs / 1000.0

                for (i in 0 until numSamples) {
                    val t = i.toDouble() / sampleRate
                    // Exponential decay envelope matching Web Audio exponentialRampToValueAtTime
                    val envelope = 0.25 * exp(-3.5 * (t / durationSec))
                    val sample = sin(2.0 * PI * frequencyHz * t) * envelope
                    samples[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(
                        Short.MIN_VALUE.toInt(),
                        Short.MAX_VALUE.toInt()
                    ).toShort()
                }

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.size * 2)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                delay(durationMs.toLong() + 80L)
                track.stop()
                track.release()
            }
        }
    }
}

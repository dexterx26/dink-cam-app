package com.dinkcam.app.media

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Computes real-time 0..100% audio activity for the viewfinder visualizer bar and triggers
 * smart pickleball paddle-smash / rally peak detection matching `picklecam.js`.
 */
class AudioRallyDetector(private val context: Context) {

    private var idleMonitorJob: Job? = null

    /**
     * Converts CameraX's normalized `0.0..1.0` `AudioStats.audioAmplitude` into a `0..100` percentage
     * with perceptual scaling suited for outdoor/indoor pickleball court acoustics.
     */
    fun amplitudeToPercent(amplitude: Double): Int {
        if (amplitude <= 0.0 || amplitude.isNaN()) return 0
        val boosted = sqrt(amplitude.coerceIn(0.0, 1.0)) * 115.0
        return boosted.toInt().coerceIn(0, 100)
    }

    /**
     * Returns the percentage threshold required to trigger an automatic highlight clip
     * based on `detection_sensitivity` ("high", "medium", "low").
     */
    fun thresholdForSensitivity(sensitivity: String?): Int {
        return when (sensitivity?.lowercase()?.trim()) {
            "high" -> 62
            "low" -> 86
            else -> 75 // "medium" (matches `pct > 75` in picklecam.js)
        }
    }

    /**
     * Optional lightweight microphone level sampler while previewing on standby (paused automatically
     * while CameraX video recording owns the microphone).
     */
    @SuppressLint("MissingPermission")
    fun startIdleVisualizer(
        scope: CoroutineScope,
        isEnabled: () -> Boolean,
        onLevelPercent: (Int) -> Unit
    ) {
        stopIdleVisualizer()
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return

        idleMonitorJob = scope.launch(Dispatchers.Default) {
            val sampleRate = 16_000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return@launch

            val record = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            }.getOrNull() ?: return@launch

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { record.release() }
                return@launch
            }

            val pcm = ShortArray(512)
            try {
                record.startRecording()
                while (isActive) {
                    if (!isEnabled()) {
                        onLevelPercent(0)
                        delay(200)
                        continue
                    }
                    val read = record.read(pcm, 0, pcm.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val norm = pcm[i] / 32768.0
                            sumSq += norm * norm
                        }
                        val rms = sqrt(sumSq / read)
                        val pct = (sqrt(rms.coerceIn(0.0, 1.0)) * 130.0).toInt().coerceIn(0, 100)
                        onLevelPercent(pct)
                    }
                    delay(80)
                }
            } catch (_: Throwable) {
                // Non-fatal if OEM audio source is temporarily busy
            } finally {
                runCatching { record.stop() }
                runCatching { record.release() }
            }
        }
    }

    fun stopIdleVisualizer() {
        idleMonitorJob?.cancel()
        idleMonitorJob = null
    }
}

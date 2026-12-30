package com.dinkcam.app.media

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Manages CameraX live court viewfinder preview and ~2.0 Mbps H.264 MP4 recording.
 * Emits real-time audio amplitude directly from CameraX's AudioStats during active recording
 * to avoid dual-microphone hardware contention while driving the pickleball rally peak detector.
 */
class CameraRecordingController(private val context: Context) {

    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var boundPreviewView: PreviewView? = null
    private var boundLifecycleOwner: LifecycleOwner? = null

    var useFrontCamera: Boolean = false
        private set

    var isMicEnabled: Boolean = true
        private set

    val isActivelyRecording: Boolean
        get() = activeRecording != null

    fun bindPreview(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onBound: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        boundLifecycleOwner = lifecycleOwner
        boundPreviewView = previewView

        val hasCamPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCamPerm) {
            onError("Camera permission is required to enable the court viewfinder.")
            return
        }

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val provider = future.get()
                cameraProvider = provider

                val selector = if (useFrontCamera && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val qualitySelector = QualitySelector.fromOrderedList(
                    listOf(Quality.FHD, Quality.HD, Quality.SD),
                    FallbackStrategy.higherQualityOrLowerThan(Quality.HD)
                )

                // ~2.0 Mbps (~15 MB/min) matches PickleCam v3.0 cloud capacity & fast upload spec
                val recorder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .setTargetVideoEncodingBitRate(2_000_000)
                    .build()

                val vc = VideoCapture.withOutput(recorder)
                videoCapture = vc

                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, vc)
                onBound()
            }.onFailure { err ->
                onError(err.message ?: "Unable to initialize phone camera.")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun switchCameraLens(onError: (String) -> Unit = {}) {
        if (isActivelyRecording) {
            onError("Cannot switch camera lens while a match recording is active.")
            return
        }
        useFrontCamera = !useFrontCamera
        val owner = boundLifecycleOwner
        val pv = boundPreviewView
        if (owner != null && pv != null) {
            bindPreview(owner, pv, onError = onError)
        }
    }

    fun setMicrophoneEnabled(enabled: Boolean) {
        isMicEnabled = enabled
        activeRecording?.mute(!enabled)
    }

    @SuppressLint("MissingPermission")
    fun startRecording(
        courtId: String,
        onStarted: () -> Unit,
        onAudioAmplitude: (Double) -> Unit,
        onFinalized: (outputFile: File?, errorMessage: String?) -> Unit
    ) {
        val vc = videoCapture
        if (vc == null) {
            onFinalized(null, "Court camera is not ready yet. Enable the camera first.")
            return
        }
        if (activeRecording != null) {
            return
        }

        val recordingsDir = File(context.filesDir, "recordings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val safeCourt = courtId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val outputFile = File(recordingsDir, "${safeCourt}_$stamp.mp4")

        val outputOptions = FileOutputOptions.Builder(outputFile).build()
        val hasAudioPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        var pending = vc.output.prepareRecording(context, outputOptions)
        if (hasAudioPerm) {
            pending = pending.withAudioEnabled()
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    activeRecording?.mute(!isMicEnabled)
                    onStarted()
                }
                is VideoRecordEvent.Status -> {
                    val amp = event.recordingStats.audioStats.audioAmplitude
                    onAudioAmplitude(if (isMicEnabled) amp else 0.0)
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    onAudioAmplitude(0.0)
                    if (event.hasError() && (!outputFile.exists() || outputFile.length() == 0L)) {
                        runCatching { outputFile.delete() }
                        onFinalized(
                            null,
                            event.cause?.message ?: "Video recording failed (code ${event.error})."
                        )
                    } else {
                        onFinalized(outputFile, null)
                    }
                }
            }
        }
    }

    fun stopRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    fun release() {
        runCatching { activeRecording?.stop() }
        activeRecording = null
        runCatching { cameraProvider?.unbindAll() }
    }
}

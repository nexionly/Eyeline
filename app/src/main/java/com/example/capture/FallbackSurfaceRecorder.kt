package com.example.capture

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.util.Size
import androidx.camera.core.SurfaceRequest
import androidx.camera.video.VideoOutput
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight CameraX [VideoOutput] backed by Android's [MediaRecorder] input [android.view.Surface].
 *
 * Used strictly as a fallback when a camera (such as an Android Emulator virtual camera or external
 * UVC webcam) exposes no standard vendor [android.media.EncoderProfiles], avoiding CameraX
 * `CapabilitiesByQuality: No supported EncoderProfiles` errors while preserving native MP4 capture,
 * orientation metadata, and live audio amplitude polling.
 */
class FallbackSurfaceRecorder(
    private val context: Context,
    val outputFile: File,
    private val orientationHintDegrees: Int,
    private val callbackExecutor: Executor,
    private val onStarted: () -> Unit,
    private val onError: (String) -> Unit,
) : VideoOutput {

    @Volatile
    private var mediaRecorder: MediaRecorder? = null

    @Volatile
    private var isRecordingActive: Boolean = false

    @Volatile
    private var hasAudioTrack: Boolean = false

    private val hasHandledSurfaceRequest = AtomicBoolean(false)
    private val isReleased = AtomicBoolean(false)

    override fun onSurfaceRequested(request: SurfaceRequest) {
        if (isReleased.get() || !hasHandledSurfaceRequest.compareAndSet(false, true)) {
            request.willNotProvideSurface()
            return
        }

        val resolution = request.resolution
        val configured = startMediaRecorderWithFallback(resolution)
        if (configured == null) {
            request.willNotProvideSurface()
            onError("Unable to start video encoder on this camera.")
            return
        }

        val (recorder, audioEnabled) = configured
        mediaRecorder = recorder
        hasAudioTrack = audioEnabled

        val inputSurface = runCatching { recorder.surface }.getOrNull()
        if (inputSurface == null) {
            release()
            request.willNotProvideSurface()
            onError("Unable to acquire video recorder surface.")
            return
        }

        val started = runCatching {
            recorder.start()
            true
        }.getOrDefault(false)

        if (!started) {
            release()
            request.willNotProvideSurface()
            onError("Unable to start recording on this camera.")
            return
        }

        isRecordingActive = true
        request.provideSurface(inputSurface, callbackExecutor) {
            // Surface is detached from camera pipeline; MediaRecorder cleanup owns its lifecycle.
        }
        onStarted()
    }

    /**
     * Polls normalized microphone amplitude (0.0..1.0) while recording with audio enabled.
     */
    fun pollNormalizedAudioAmplitude(): Double {
        if (!isRecordingActive || !hasAudioTrack) return 0.0
        val raw = runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        return (raw.toDouble() / 32767.0).coerceIn(0.0, 1.0)
    }

    fun isAudioActive(): Boolean = isRecordingActive && hasAudioTrack

    /**
     * Stops active recording so the MP4 muxer writes its trailer.
     * Callers should unbind the fallback [androidx.camera.video.VideoCapture] before calling [release].
     */
    fun stopRecording(): Boolean {
        val recorder = mediaRecorder ?: return false
        if (!isRecordingActive) return false
        isRecordingActive = false
        return runCatching {
            recorder.stop()
            true
        }.getOrDefault(false)
    }

    fun release() {
        if (!isReleased.compareAndSet(false, true)) return
        isRecordingActive = false
        val recorder = mediaRecorder
        mediaRecorder = null
        if (recorder != null) {
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
        }
    }

    private fun startMediaRecorderWithFallback(resolution: Size): Pair<MediaRecorder, Boolean>? {
        val configs = listOf<Int?>(
            MediaRecorder.AudioSource.CAMCORDER,
            MediaRecorder.AudioSource.MIC,
            null, // Video-only fallback if microphone hardware is unavailable on an emulator
        )
        for (audioSource in configs) {
            val recorder = createPlatformMediaRecorder()
            val prepared = runCatching {
                configureRecorder(recorder, resolution, audioSource)
                recorder.prepare()
                true
            }.getOrDefault(false)

            if (prepared) {
                return recorder to (audioSource != null)
            }
            runCatching { recorder.reset() }
            runCatching { recorder.release() }
        }
        return null
    }

    private fun configureRecorder(
        recorder: MediaRecorder,
        resolution: Size,
        audioSource: Int?,
    ) {
        if (audioSource != null) {
            recorder.setAudioSource(audioSource)
        }
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setOutputFile(outputFile.absolutePath)
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        if (audioSource != null) {
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(128_000)
            recorder.setAudioSamplingRate(44_100)
        }
        recorder.setVideoSize(resolution.width, resolution.height)
        recorder.setVideoFrameRate(30)
        recorder.setVideoEncodingBitRate(computeBitrateForSize(resolution))
        recorder.setOrientationHint(((orientationHintDegrees % 360) + 360) % 360)
    }

    private fun createPlatformMediaRecorder(): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
    }

    companion object {
        internal fun computeBitrateForSize(size: Size): Int {
            val pixels = size.width.toLong() * size.height.toLong()
            return when {
                pixels >= 1920L * 1080L -> 6_000_000
                pixels >= 1280L * 720L -> 4_000_000
                else -> 2_000_000
            }
        }
    }
}

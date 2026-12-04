package com.example.capture

import android.media.CamcorderProfile
import android.os.Build
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraInfo

/**
 * Checks whether a CameraX [CameraInfo] exposes standard hardware [CamcorderProfile] /
 * [android.media.EncoderProfiles] entries directly via Android's platform API.
 *
 * Performing this check before initializing CameraX's [androidx.camera.video.Recorder] prevents
 * repeated `E/CapabilitiesByQuality: No supported EncoderProfiles` errors on emulators, virtual
 * cameras, or external UVC lenses that omit vendor media profiles, allowing the studio to bind
 * Preview cleanly and use [FallbackSurfaceRecorder] when recording on those cameras.
 */
object CameraEncoderProfileSupport {

    /**
     * The exact standard quality tiers inspected by CameraX's `CapabilitiesByQuality`
     * (`Quality.UHD`, `Quality.FHD`, `Quality.HD`, `Quality.SD`).
     */
    internal val CAMERAX_QUALITY_PROFILES = intArrayOf(
        CamcorderProfile.QUALITY_2160P,
        CamcorderProfile.QUALITY_1080P,
        CamcorderProfile.QUALITY_720P,
        CamcorderProfile.QUALITY_480P,
    )

    @OptIn(ExperimentalCamera2Interop::class)
    fun hasStandardEncoderProfiles(cameraInfo: CameraInfo): Boolean {
        val cameraId = runCatching { Camera2CameraInfo.from(cameraInfo).cameraId }
            .getOrNull()
            ?: return false
        return hasStandardEncoderProfiles(cameraId)
    }

    fun hasStandardEncoderProfiles(cameraId: String): Boolean {
        return evaluateProfileAvailability(
            cameraId = cameraId,
            sdkInt = Build.VERSION.SDK_INT,
            hasModernProfile = { id, quality ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
                        val profiles = CamcorderProfile.getAll(id, quality)
                        profiles != null && profiles.videoProfiles.any { vp ->
                            vp.width > 0 && vp.height > 0
                        }
                    }.getOrDefault(false)
                } else {
                    false
                }
            },
            hasLegacyProfile = { numericId, quality ->
                @Suppress("DEPRECATION")
                runCatching { CamcorderProfile.hasProfile(numericId, quality) }
                    .getOrDefault(false)
            },
        )
    }

    internal fun evaluateProfileAvailability(
        cameraId: String,
        sdkInt: Int,
        hasModernProfile: (cameraId: String, quality: Int) -> Boolean,
        hasLegacyProfile: (numericCameraId: Int, quality: Int) -> Boolean,
    ): Boolean {
        if (cameraId.isBlank()) return false
        if (sdkInt >= Build.VERSION_CODES.S) {
            return CAMERAX_QUALITY_PROFILES.any { quality ->
                hasModernProfile(cameraId, quality)
            }
        }
        val numericId = cameraId.toIntOrNull() ?: return false
        return CAMERAX_QUALITY_PROFILES.any { quality ->
            hasLegacyProfile(numericId, quality)
        }
    }
}

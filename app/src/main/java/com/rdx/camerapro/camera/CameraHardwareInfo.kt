package com.rdx.camerapro.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaRecorder
import android.util.Range
import android.util.Size

data class SensorProfile(
    val cameraId: String,
    val facingLabel: String,
    val hardwareLevel: String,
    val megapixel: String,
    val sensorSizeMm: String,
    val apertures: String,
    val focalLengthsMm: String,
    val isoRange: Range<Int>,
    val exposureTimeRangeNs: Range<Long>,
    val minFocusDistanceDiopters: Float,
    val hasOis: Boolean,
    val hasEis: Boolean,
    val hasFlash: Boolean,
    val supportedPhotoSizes: List<Size>,
    val supportedVideoSizes: List<Size>,
    val supportedFpsList: List<Int>,
    val maxPhotoSize: Size?
)

object CameraHardwareInfo {

    fun queryCameraProfile(context: Context, isFront: Boolean): SensorProfile? {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val targetFacing = if (isFront) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }

        val cameraId = manager.cameraIdList.firstOrNull { id ->
            val chars = manager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.LENS_FACING) == targetFacing
        } ?: manager.cameraIdList.firstOrNull() ?: return null

        val c = manager.getCameraCharacteristics(cameraId)
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)

        val photoSizes = map?.getOutputSizes(ImageFormat.JPEG)
            ?.sortedByDescending { it.width * it.height }
            ?: emptyList()

        val videoSizes = map?.getOutputSizes(MediaRecorder::class.java)
            ?.sortedByDescending { it.width * it.height }
            ?: emptyList()

        val maxPhoto = photoSizes.firstOrNull()
        val mp = if (maxPhoto != null) {
            String.format("%.1f MP", (maxPhoto.width.toLong() * maxPhoto.height.toLong()) / 1_000_000.0)
        } else "N/A"

        val physical = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val sensorMm = if (physical != null) {
            String.format("%.2f x %.2f mm", physical.width, physical.height)
        } else "N/A"

        val apertures = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
            ?.joinToString(", ") { "f/%.1f".format(it) } ?: "N/A"

        val focals = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            ?.joinToString(", ") { "%.2f mm".format(it) } ?: "N/A"

        val isoRange = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            ?: Range(100, 3200)

        val expRange = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            ?: Range(1_000_000L, 1_000_000_000L)

        val minFocus = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

        val oisModes = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        val hasOis = oisModes?.contains(CameraCharacteristics.LENS_OPTICAL_STABILIZATION_MODE_ON) == true

        val eisModes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
        val hasEis = eisModes?.contains(CameraCharacteristics.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true

        val hasFlash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

        val fpsRanges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
        val fpsSet = sortedSetOf<Int>()
        for (r in fpsRanges) {
            if (r.upper >= 24) fpsSet.add(r.upper)
        }
        if (fpsSet.isEmpty()) fpsSet.add(30)

        val levelStr = when (c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3 (RAW+YUV)"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
            CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
            else -> "LEGACY"
        }

        return SensorProfile(
            cameraId = cameraId,
            facingLabel = if (isFront) "Front Camera" else "Back Camera",
            hardwareLevel = levelStr,
            megapixel = mp,
            sensorSizeMm = sensorMm,
            apertures = apertures,
            focalLengthsMm = focals,
            isoRange = isoRange,
            exposureTimeRangeNs = expRange,
            minFocusDistanceDiopters = minFocus,
            hasOis = hasOis,
            hasEis = hasEis,
            hasFlash = hasFlash,
            supportedPhotoSizes = photoSizes,
            supportedVideoSizes = videoSizes,
            supportedFpsList = fpsSet.toList(),
            maxPhotoSize = maxPhoto
        )
    }

    fun getSupportedVideoPresets(profile: SensorProfile?): List<VideoResolutionPreset> {
        if (profile == null) return listOf(VideoResolutionPreset.HD_720, VideoResolutionPreset.FHD_1080)
        val maxPixels = profile.supportedVideoSizes.maxOfOrNull { it.width * it.height } ?: (1920 * 1080)
        return VideoResolutionPreset.values().filter { preset ->
            val need = preset.width * preset.height
            maxPixels >= (need * 0.85).toInt()
        }.ifEmpty { listOf(VideoResolutionPreset.HD_720, VideoResolutionPreset.FHD_1080) }
    }
}

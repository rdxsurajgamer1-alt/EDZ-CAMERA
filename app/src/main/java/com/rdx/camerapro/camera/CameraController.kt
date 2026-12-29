package com.rdx.camerapro.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.rdx.camerapro.processing.FrameAnalyzer
import com.rdx.camerapro.processing.FrameMetrics
import com.rdx.camerapro.processing.ImageUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCamera2Interop::class)
class CameraController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val previewView: PreviewView,
    private val onFrameMetrics: (FrameMetrics) -> Unit,
    private val onError: (String) -> Unit
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var currentProfile: SensorProfile? = null
    private var autoTorchActive = false

    val isRecording: Boolean
        get() = activeRecording != null

    fun getSensorProfile(): SensorProfile? = currentProfile

    fun bindCamera(settings: CameraSettings, onBound: () -> Unit = {}) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                cameraProvider = providerFuture.get()
                val extFuture = ExtensionsManager.getInstanceAsync(context, cameraProvider!!)
                extFuture.addListener({
                    try {
                        extensionsManager = extFuture.get()
                    } catch (_: Exception) {
                        extensionsManager = null
                    }
                    internalBind(settings, onBound)
                }, ContextCompat.getMainExecutor(context))
            } catch (e: Exception) {
                onError("Camera init failed: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun internalBind(settings: CameraSettings, onBound: () -> Unit) {
        val provider = cameraProvider ?: return
        provider.unbindAll()

        currentProfile = CameraHardwareInfo.queryCameraProfile(context, settings.isFrontCamera)

        val baseSelector = if (settings.isFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        val cameraSelector = if (
            settings.mode == CameraMode.PHOTO &&
            settings.hdrEnabled &&
            extensionsManager?.isExtensionAvailable(baseSelector, ExtensionMode.HDR) == true
        ) {
            extensionsManager!!.getExtensionEnabledCameraSelector(baseSelector, ExtensionMode.HDR)
        } else {
            baseSelector
        }

        val targetAspect = when (settings.aspectRatio) {
            AspectRatioOption.RATIO_16_9, AspectRatioOption.FULL -> AspectRatio.RATIO_16_9
            else -> AspectRatio.RATIO_4_3
        }

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(
                        AspectRatioStrategy(targetAspect, AspectRatioStrategy.FALLBACK_RULE_AUTO)
                    )
                    .build()
            )

        // Apply Camera2 Interop tuning on Preview for FPS / Stabilization
        val previewExt = Camera2Interop.Extender(previewBuilder)
        if (settings.mode == CameraMode.VIDEO) {
            val fps = settings.videoFps.coerceIn(24, currentProfile?.supportedFpsList?.maxOrNull() ?: 30)
            previewExt.setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE,
                Range(fps.coerceAtMost(30), fps)
            )
            if (settings.stabilizationEnabled && currentProfile?.hasEis == true) {
                previewExt.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                )
            }
            if (settings.stabilizationEnabled && currentProfile?.hasOis == true) {
                previewExt.setCaptureRequestOption(
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                    CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE_ON
                )
            }
        }

        val preview = previewBuilder.build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        // ImageAnalysis for Histogram, Zebra, Auto Torch luminance & Frame Metrics
        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { analysis ->
                analysis.setAnalyzer(analysisExecutor, FrameAnalyzer { metrics ->
                    handleAutoTorch(settings, metrics.averageLuminance)
                    onFrameMetrics(metrics)
                })
            }

        try {
            if (settings.mode == CameraMode.VIDEO) {
                val quality = when (settings.videoResolution) {
                    VideoResolutionPreset.HD_720 -> Quality.HD
                    VideoResolutionPreset.FHD_1080 -> Quality.FHD
                    VideoResolutionPreset.QHD_2K -> Quality.UHD
                    VideoResolutionPreset.UHD_4K -> Quality.UHD
                }
                val qualitySelector = QualitySelector.from(
                    quality,
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.HD)
                )
                val recorder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .setTargetVideoEncodingBitRate(settings.videoBitrateMbps * 1_000_000)
                    .build()

                videoCapture = VideoCapture.withOutput(recorder)
                imageCapture = null

                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    videoCapture,
                    imageAnalysis
                )
            } else {
                val maxSize = currentProfile?.maxPhotoSize ?: Size(4000, 3000)
                val photoResSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(
                        AspectRatioStrategy(targetAspect, AspectRatioStrategy.FALLBACK_RULE_AUTO)
                    )
                    .setResolutionStrategy(
                        ResolutionStrategy(maxSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    )
                    .build()

                val flashMode = when (settings.flashMode) {
                    FlashModeOption.ON -> ImageCapture.FLASH_MODE_ON
                    FlashModeOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                    FlashModeOption.OFF -> ImageCapture.FLASH_MODE_OFF
                }

                imageCapture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .setJpegQuality(settings.photoQuality.coerceIn(50, 100))
                    .setFlashMode(flashMode)
                    .setResolutionSelector(photoResSelector)
                    .build()
                videoCapture = null

                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageCapture,
                    imageAnalysis
                )
            }

            applyLiveControls(settings)
            onBound()
        } catch (e: Exception) {
            onError("Bind failed: ${e.message}")
        }
    }

    private fun handleAutoTorch(settings: CameraSettings, luminance: Float) {
        if (settings.torchMode != TorchMode.AUTO || settings.isFrontCamera) return
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) return
        val shouldTurnOn = luminance < 42f
        if (shouldTurnOn != autoTorchActive) {
            autoTorchActive = shouldTurnOn
            ContextCompat.getMainExecutor(context).execute {
                cam.cameraControl.enableTorch(shouldTurnOn)
            }
        }
    }

    fun applyLiveControls(settings: CameraSettings) {
        val cam = camera ?: return
        // Torch
        if (cam.cameraInfo.hasFlashUnit()) {
            when (settings.torchMode) {
                TorchMode.ON -> cam.cameraControl.enableTorch(true)
                TorchMode.OFF -> {
                    autoTorchActive = false
                    cam.cameraControl.enableTorch(false)
                }
                TorchMode.AUTO -> Unit
            }
        }

        // Flash mode on ImageCapture
        imageCapture?.flashMode = when (settings.flashMode) {
            FlashModeOption.ON -> ImageCapture.FLASH_MODE_ON
            FlashModeOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashModeOption.OFF -> ImageCapture.FLASH_MODE_OFF
        }

        // Exposure compensation
        val evState = cam.cameraInfo.exposureState
        if (evState.isExposureCompensationSupported) {
            val clamped = settings.exposureIndex.coerceIn(
                evState.exposureCompensationRange.lower,
                evState.exposureCompensationRange.upper
            )
            cam.cameraControl.setExposureCompensationIndex(clamped)
        }

        // Camera2 Interop: Manual Focus, ISO, Shutter Speed, White Balance
        try {
            val c2 = Camera2CameraControl.from(cam.cameraControl)
            val opts = CaptureRequestOptions.Builder()

            // White Balance
            opts.setCaptureRequestOption(
                CaptureRequest.CONTROL_AWB_MODE,
                settings.whiteBalance.camera2Mode
            )

            // Manual Focus
            if (settings.manualFocusEnabled && (currentProfile?.minFocusDistanceDiopters ?: 0f) > 0f) {
                val maxDiopter = currentProfile!!.minFocusDistanceDiopters
                val focusDist = (settings.focusDistanceNormalized.coerceIn(0f, 1f)) * maxDiopter
                opts.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    CaptureRequest.CONTROL_AF_MODE_OFF
                )
                opts.setCaptureRequestOption(
                    CaptureRequest.LENS_FOCUS_DISTANCE,
                    focusDist
                )
            } else {
                opts.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    if (settings.mode == CameraMode.VIDEO)
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                    else
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }

            // Manual ISO & Shutter Speed
            if (settings.manualIsoEnabled) {
                val isoRange = currentProfile?.isoRange ?: Range(100, 3200)
                val expRange = currentProfile?.exposureTimeRangeNs ?: Range(1_000_000L, 500_000_000L)
                opts.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_OFF
                )
                opts.setCaptureRequestOption(
                    CaptureRequest.SENSOR_SENSITIVITY,
                    settings.manualIso.coerceIn(isoRange.lower, isoRange.upper)
                )
                opts.setCaptureRequestOption(
                    CaptureRequest.SENSOR_EXPOSURE_TIME,
                    settings.manualShutterNs.coerceIn(expRange.lower, expRange.upper)
                )
            } else {
                opts.setCaptureRequestOption(
                    CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_ON
                )
            }

            c2.setCaptureRequestOptions(opts.build())
        } catch (_: Exception) {
            // Device may not expose full Camera2 manual control
        }
    }

    fun tapToFocus(x: Float, y: Float, lock: Boolean) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val builder = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
        if (lock) {
            builder.disableAutoCancel()
        } else {
            builder.setAutoCancelDuration(3, TimeUnit.SECONDS)
        }
        cam.cameraControl.startFocusAndMetering(builder.build())
    }

    fun unlockFocus() {
        camera?.cameraControl?.cancelFocusAndMetering()
    }

    fun setLinearZoom(zoom: Float) {
        camera?.cameraControl?.setLinearZoom(zoom.coerceIn(0f, 1f))
    }

    fun capturePhotoBitmap(
        isFrontCamera: Boolean,
        onCaptured: (Bitmap) -> Unit,
        onCaptureError: (String) -> Unit
    ) {
        val capture = imageCapture ?: run {
            onCaptureError("ImageCapture not ready")
            return
        }
        capture.takePicture(captureExecutor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try {
                    val bitmap = ImageUtils.imageProxyToBitmap(image, isFrontCamera)
                    image.close()
                    if (bitmap != null) {
                        onCaptured(bitmap)
                    } else {
                        onCaptureError("Failed to decode image")
                    }
                } catch (e: Exception) {
                    image.close()
                    onCaptureError("Decode error: ${e.message}")
                }
            }

            override fun onError(exception: ImageCaptureException) {
                onCaptureError("Capture error: ${exception.message}")
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        saveFolder: String,
        recordAudio: Boolean,
        onEvent: (VideoRecordEvent) -> Unit
    ) {
        val vc = videoCapture ?: run {
            onError("VideoCapture not ready")
            return
        }

        val name = "RDX_VID_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, saveFolder)
            }
        }

        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(contentValues).build()

        var pending = vc.output.prepareRecording(context, outputOptions)
        if (recordAudio) {
            pending = pending.withAudioEnabled()
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            if (event is VideoRecordEvent.Finalize) {
                activeRecording = null
            }
            onEvent(event)
        }
    }

    fun stopVideoRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    fun release() {
        activeRecording?.stop()
        activeRecording = null
        analysisExecutor.shutdown()
        captureExecutor.shutdown()
    }
}

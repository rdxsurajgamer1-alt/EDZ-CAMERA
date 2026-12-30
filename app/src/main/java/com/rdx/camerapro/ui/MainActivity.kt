package com.rdx.camerapro.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.rdx.camerapro.R
import com.rdx.camerapro.camera.AspectRatioOption
import com.rdx.camerapro.camera.BlurPreset
import com.rdx.camerapro.camera.CameraController
import com.rdx.camerapro.camera.CameraHardwareInfo
import com.rdx.camerapro.camera.CameraMode
import com.rdx.camerapro.camera.CameraSettings
import com.rdx.camerapro.camera.ColorFilterPreset
import com.rdx.camerapro.camera.ColorMixChannel
import com.rdx.camerapro.camera.ColorWheelState
import com.rdx.camerapro.camera.FlashModeOption
import com.rdx.camerapro.camera.TorchMode
import com.rdx.camerapro.camera.VideoResolutionPreset
import com.rdx.camerapro.camera.WhiteBalanceOption
import com.rdx.camerapro.databinding.ActivityMainBinding
import com.rdx.camerapro.databinding.DialogSensorInfoBinding
import com.rdx.camerapro.processing.ColorGradingEngine
import com.rdx.camerapro.processing.FaceBeautyProcessor
import com.rdx.camerapro.processing.GeminiImageEditor
import com.rdx.camerapro.processing.ImageUtils
import com.rdx.camerapro.processing.PortraitBlurProcessor
import com.rdx.camerapro.storage.StorageHelper
import com.rdx.camerapro.utils.DeviceMonitor
import com.rdx.camerapro.utils.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.atan2

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: PreferencesManager
    private lateinit var controller: CameraController
    private lateinit var deviceMonitor: DeviceMonitor
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null

    private val settings = CameraSettings()
    private var activePanel: String? = null // "COLOR", "BEAUTY", "BLUR", "PRO", "VIDEO"
    private var activeWheelIndex: Int = 0
    private var activeMixChannel: Int = 0
    private var currentZoom = 0f
    private var isProcessing = false
    private var recordingSeconds = 0
    private val timerHandler = Handler(Looper.getMainLooper())
    private val recordingTicker = object : Runnable {
        override fun run() {
            recordingSeconds++
            val min = recordingSeconds / 60
            val sec = recordingSeconds % 60
            binding.tvRecTimer.text = String.format(Locale.US, "REC %02d:%02d", min, sec)
            timerHandler.postDelayed(this, 1000L)
        }
    }

    private val permissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val camGranted = result[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (camGranted) {
            startCamera()
        } else {
            Toast.makeText(this, "Camera permission is required for RDX CAMERA PRO", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = PreferencesManager(this)
        loadPrefsIntoSettings()

        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        controller = CameraController(
            context = this,
            lifecycleOwner = this,
            previewView = binding.previewView,
            onFrameMetrics = { metrics ->
                binding.overlayView.histogramData = metrics.histogram
                binding.overlayView.overexposedFraction = metrics.overexposedFraction
            },
            onError = { msg ->
                runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
            }
        )

        deviceMonitor = DeviceMonitor(this) { status ->
            binding.tvBattery.text = "${status.batteryPercent}%"
            binding.tvTempWarning.visibility = if (status.isOverheating) View.VISIBLE else View.GONE
            if (status.isOverheating) {
                binding.tvTempWarning.text = String.format(Locale.US, "TEMP %.1f°C", status.temperatureCelsius)
            }
        }

        setupListeners()
        setupTouchGestures()
        updateModeUI()
        updateStorageBadge()
        checkPermissionsAndStart()
    }

    private fun loadPrefsIntoSettings() {
        settings.photoQuality = prefs.photoQuality
        settings.saveOriginalAndEdited = prefs.saveOriginalAndEdited
        settings.videoBitrateMbps = prefs.defaultBitrateMbps
        settings.gridMode = prefs.gridMode
        settings.showHistogram = prefs.showHistogram
        settings.showZebra = prefs.showZebra
        settings.showLevel = prefs.showLevel

        binding.overlayView.gridMode = settings.gridMode
        binding.overlayView.showHistogram = settings.showHistogram
        binding.overlayView.showZebra = settings.showZebra
        binding.levelIndicator.visibility = if (settings.showLevel) View.VISIBLE else View.GONE
    }

    private fun checkPermissionsAndStart() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (needed.isNotEmpty()) {
            permissionsLauncher.launch(needed.toTypedArray())
        } else {
            startCamera()
        }
    }

    private fun startCamera() {
        controller.bindCamera(settings) {
            runOnUiThread {
                applyPreviewColorFilter()
                updateTopBadges()
            }
        }
    }

    private fun setupListeners() {
        // Mode switchers
        binding.tabPhoto.setOnClickListener { switchMode(CameraMode.PHOTO) }
        binding.tabVideo.setOnClickListener { switchMode(CameraMode.VIDEO) }
        binding.tabProtect.setOnClickListener { switchMode(CameraMode.PROTECT) }

        // Main Shutter
        binding.btnShutter.setOnClickListener { onShutterPressed() }

        // Camera Switch
        binding.btnSwitchCamera.setOnClickListener {
            if (controller.isRecording) return@setOnClickListener
            settings.isFrontCamera = !settings.isFrontCamera
            startCamera()
        }

        // Gallery & Settings
        binding.btnGallery.setOnClickListener {
            startActivity(Intent(this, GalleryActivity::class.java))
        }
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        // Top bar quick controls
        binding.btnFlash.setOnClickListener {
            settings.flashMode = when (settings.flashMode) {
                FlashModeOption.AUTO -> FlashModeOption.ON
                FlashModeOption.ON -> FlashModeOption.OFF
                FlashModeOption.OFF -> FlashModeOption.AUTO
            }
            controller.applyLiveControls(settings)
            updateTopBadges()
        }

        binding.btnTorch.setOnClickListener {
            settings.torchMode = when (settings.torchMode) {
                TorchMode.OFF -> TorchMode.ON
                TorchMode.ON -> TorchMode.AUTO
                TorchMode.AUTO -> TorchMode.OFF
            }
            controller.applyLiveControls(settings)
            updateTopBadges()
        }

        binding.btnHdr.setOnClickListener {
            settings.hdrEnabled = !settings.hdrEnabled
            startCamera()
            updateTopBadges()
        }

        binding.btnAspect.setOnClickListener {
            settings.aspectRatio = when (settings.aspectRatio) {
                AspectRatioOption.RATIO_4_3 -> AspectRatioOption.RATIO_16_9
                AspectRatioOption.RATIO_16_9 -> AspectRatioOption.RATIO_1_1
                AspectRatioOption.RATIO_1_1 -> AspectRatioOption.FULL
                AspectRatioOption.FULL -> AspectRatioOption.RATIO_4_3
            }
            startCamera()
            updateTopBadges()
        }

        binding.btnTimer.setOnClickListener {
            settings.timerSeconds = when (settings.timerSeconds) {
                0 -> 3
                3 -> 5
                5 -> 10
                else -> 0
            }
            updateTopBadges()
        }

        binding.btnSensorInfo.setOnClickListener { showSensorInfoDialog() }

        // Tool panel toggles
        binding.btnPanelColor.setOnClickListener { togglePanel("COLOR") }
        binding.btnPanelBeauty.setOnClickListener { togglePanel("BEAUTY") }
        binding.btnPanelBlur.setOnClickListener { togglePanel("BLUR") }
        binding.btnPanelPro.setOnClickListener { togglePanel("PRO") }
        binding.btnPanelVideo.setOnClickListener { togglePanel("VIDEO") }

        binding.btnColorDone.setOnClickListener { togglePanel("COLOR") }
        binding.btnColorReset.setOnClickListener { resetAllColorGrading() }
        binding.wheelTabShadows.setOnClickListener { selectColorWheel(0) }
        binding.wheelTabMidtones.setOnClickListener { selectColorWheel(1) }
        binding.wheelTabHighlights.setOnClickListener { selectColorWheel(2) }
        binding.wheelTabGlobal.setOnClickListener { selectColorWheel(3) }
        binding.colorWheelView.onColorChanged = { hue, sat ->
            val w = getActiveWheel()
            w.hue = hue
            w.sat = sat
            binding.tvWheelHueSat.text = String.format(Locale.US, "Hue %d   Sat %d", hue.toInt(), (sat * 100).toInt())
            applyPreviewColorFilter()
        }
        bindSeek(binding.seekWheelLuminance, 50) { p ->
            val lum = p - 50
            getActiveWheel().luminance = lum
            binding.tvWheelLumVal.text = "$lum"
            applyPreviewColorFilter()
        }
        selectColorWheel(0)
        binding.colorSubTabWheels.setOnClickListener { showColorSubTab(0) }
        binding.colorSubTabMix.setOnClickListener { showColorSubTab(1) }
        binding.colorSubTabBasic.setOnClickListener { showColorSubTab(2) }
        showColorSubTab(0)
        val mixViews = listOf(binding.mixRed, binding.mixOrange, binding.mixYellow, binding.mixGreen, binding.mixAqua, binding.mixBlue, binding.mixPurple, binding.mixMagenta)
        mixViews.forEachIndexed { idx, tv -> tv.setOnClickListener { selectMixChannel(idx) } }
        bindSeek(binding.seekMixHue, 50) { p -> val v = p - 50; settings.colorMix[activeMixChannel].hueShift = v; binding.tvMixHueVal.text = "$v"; applyPreviewColorFilter() }
        bindSeek(binding.seekMixSat, 50) { p -> val v = p - 50; settings.colorMix[activeMixChannel].satShift = v; binding.tvMixSatVal.text = "$v"; applyPreviewColorFilter() }
        bindSeek(binding.seekMixLum, 50) { p -> val v = p - 50; settings.colorMix[activeMixChannel].lumShift = v; binding.tvMixLumVal.text = "$v"; applyPreviewColorFilter() }
        selectMixChannel(0)

        // Color Grading presets & sliders
        binding.chipFilterNatural.setOnClickListener { setFilter(ColorFilterPreset.NATURAL) }
        binding.chipFilterCinematic.setOnClickListener { setFilter(ColorFilterPreset.CINEMATIC) }
        binding.chipFilterTeal.setOnClickListener { setFilter(ColorFilterPreset.TEAL_BLUE) }
        binding.chipFilterWarm.setOnClickListener { setFilter(ColorFilterPreset.WARM_FILM) }

        bindSeek(binding.seekFilterIntensity, settings.filterIntensity) {
            settings.filterIntensity = it
            applyPreviewColorFilter()
        }
        bindSeek(binding.seekBrightness, settings.brightness + 50) {
            settings.brightness = it - 50
            applyPreviewColorFilter()
        }
        bindSeek(binding.seekContrast, settings.contrast + 50) {
            settings.contrast = it - 50
            applyPreviewColorFilter()
        }
        bindSeek(binding.seekSaturation, settings.saturation + 50) {
            settings.saturation = it - 50
            applyPreviewColorFilter()
        }
        bindSeek(binding.seekWarmth, settings.warmth + 50) {
            settings.warmth = it - 50
            applyPreviewColorFilter()
        }
        bindSeek(binding.seekSharpness, settings.sharpness) {
            settings.sharpness = it
        }

        // Face Beauty panel
        binding.switchFaceSmooth.setOnCheckedChangeListener { _, checked ->
            settings.faceSmoothEnabled = checked
        }
        binding.switchPimpleReduction.setOnCheckedChangeListener { _, checked ->
            settings.pimpleReductionEnabled = checked
        }
        bindSeek(binding.seekFaceSmooth, settings.faceSmoothIntensity) {
            settings.faceSmoothIntensity = it
            binding.tvFaceSmoothVal.text = "$it%"
        }
        bindSeek(binding.seekSkinTexture, settings.skinTexturePreserve) {
            settings.skinTexturePreserve = it
            binding.tvSkinTextureVal.text = "$it%"
        }

        // Protect Mode (Blur) panel
        binding.chipBlurOff.setOnClickListener { setBlurPreset(BlurPreset.OFF) }
        binding.chipBlurLow.setOnClickListener { setBlurPreset(BlurPreset.LOW) }
        binding.chipBlurMed.setOnClickListener { setBlurPreset(BlurPreset.MEDIUM) }
        binding.chipBlurHigh.setOnClickListener { setBlurPreset(BlurPreset.HIGH) }
        bindSeek(binding.seekBlurIntensity, settings.blurIntensity) {
            settings.blurIntensity = it
            binding.tvBlurVal.text = "$it%"
        }
        binding.switchSaveOriginal.isChecked = settings.saveOriginalAndEdited
        binding.switchSaveOriginal.setOnCheckedChangeListener { _, checked ->
            settings.saveOriginalAndEdited = checked
            prefs.saveOriginalAndEdited = checked
        }

        // Pro Controls panel
        binding.switchManualFocus.setOnCheckedChangeListener { _, checked ->
            settings.manualFocusEnabled = checked
            controller.applyLiveControls(settings)
        }
        bindSeek(binding.seekManualFocus, (settings.focusDistanceNormalized * 100).toInt()) {
            settings.focusDistanceNormalized = it / 100f
            if (settings.manualFocusEnabled) controller.applyLiveControls(settings)
        }
        binding.btnFocusLock.setOnClickListener {
            settings.focusLocked = !settings.focusLocked
            if (!settings.focusLocked) controller.unlockFocus()
            binding.btnFocusLock.text = if (settings.focusLocked) "AE/AF LOCKED" else "AF LOCK"
        }
        bindSeek(binding.seekExposure, settings.exposureIndex + 6) {
            settings.exposureIndex = it - 6
            controller.applyLiveControls(settings)
        }
        binding.switchManualIso.setOnCheckedChangeListener { _, checked ->
            settings.manualIsoEnabled = checked
            controller.applyLiveControls(settings)
        }
        bindSeek(binding.seekIso, 15) {
            settings.manualIso = 100 + it * 31
            binding.tvIsoVal.text = "ISO ${settings.manualIso}"
            if (settings.manualIsoEnabled) controller.applyLiveControls(settings)
        }
        binding.btnWhiteBalance.setOnClickListener {
            val all = WhiteBalanceOption.values()
            val next = all[(all.indexOf(settings.whiteBalance) + 1) % all.size]
            settings.whiteBalance = next
            binding.btnWhiteBalance.text = "WB: ${next.label}"
            controller.applyLiveControls(settings)
        }
        binding.btnToggleHistogram.setOnClickListener {
            settings.showHistogram = !settings.showHistogram
            binding.overlayView.showHistogram = settings.showHistogram
            prefs.showHistogram = settings.showHistogram
        }
        binding.btnToggleZebra.setOnClickListener {
            settings.showZebra = !settings.showZebra
            binding.overlayView.showZebra = settings.showZebra
            prefs.showZebra = settings.showZebra
        }
        binding.btnToggleGrid.setOnClickListener {
            settings.gridMode = (settings.gridMode + 1) % 4
            binding.overlayView.gridMode = settings.gridMode
            prefs.gridMode = settings.gridMode
        }

        // Video settings panel
        binding.chipRes720.setOnClickListener { setVideoRes(VideoResolutionPreset.HD_720) }
        binding.chipRes1080.setOnClickListener { setVideoRes(VideoResolutionPreset.FHD_1080) }
        binding.chipRes2k.setOnClickListener { setVideoRes(VideoResolutionPreset.QHD_2K) }
        binding.chipRes4k.setOnClickListener { setVideoRes(VideoResolutionPreset.UHD_4K) }

        binding.chipFps30.setOnClickListener { setVideoFps(30) }
        binding.chipFps60.setOnClickListener { setVideoFps(60) }
        binding.chipFps120.setOnClickListener { setVideoFps(120) }

        binding.chipBr4.setOnClickListener { setBitrate(4) }
        binding.chipBr8.setOnClickListener { setBitrate(8) }
        binding.chipBr12.setOnClickListener { setBitrate(12) }
        binding.chipBr20.setOnClickListener { setBitrate(20) }
        binding.chipBr40.setOnClickListener { setBitrate(40) }

        binding.switchStabilization.isChecked = settings.stabilizationEnabled
        binding.switchStabilization.setOnCheckedChangeListener { _, checked ->
            settings.stabilizationEnabled = checked
            if (settings.mode == CameraMode.VIDEO) startCamera()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchGestures() {
        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                currentZoom = (currentZoom + (detector.scaleFactor - 1f) * 0.5f).coerceIn(0f, 1f)
                controller.setLinearZoom(currentZoom)
                return true
            }
        })

        binding.previewView.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_UP && !scaleDetector.isInProgress) {
                binding.overlayView.showFocusRing(event.x, event.y, settings.focusLocked)
                controller.tapToFocus(event.x, event.y, settings.focusLocked)
            }
            true
        }
    }

    private fun switchMode(mode: CameraMode) {
        if (controller.isRecording) return
        settings.mode = mode
        updateModeUI()
        startCamera()
    }

    private fun updateModeUI() {
        val photoActive = settings.mode == CameraMode.PHOTO
        val videoActive = settings.mode == CameraMode.VIDEO
        val protectActive = settings.mode == CameraMode.PROTECT

        binding.tabPhoto.setTextColor(getColor(if (photoActive) R.color.accent_gold else R.color.text_secondary))
        binding.tabVideo.setTextColor(getColor(if (videoActive) R.color.accent_red else R.color.text_secondary))
        binding.tabProtect.setTextColor(getColor(if (protectActive) R.color.accent_cyan else R.color.text_secondary))

        binding.btnShutter.setBackgroundResource(
            when (settings.mode) {
                CameraMode.VIDEO -> R.drawable.bg_shutter_video
                CameraMode.PROTECT -> R.drawable.bg_shutter_protect
                CameraMode.PHOTO -> R.drawable.bg_shutter_photo
            }
        )

        binding.btnPanelVideo.visibility = if (videoActive) View.VISIBLE else View.GONE
        binding.btnPanelBlur.visibility = if (protectActive) View.VISIBLE else View.GONE
        updateTopBadges()
    }

    private fun updateTopBadges() {
        binding.tvFlashLabel.text = settings.flashMode.label
        binding.tvTorchLabel.text = settings.torchMode.label
        binding.btnHdr.setTextColor(getColor(if (settings.hdrEnabled) R.color.accent_gold else R.color.text_secondary))
        binding.btnAspect.text = settings.aspectRatio.label
        binding.btnTimer.text = if (settings.timerSeconds == 0) "TIMER" else "${settings.timerSeconds}s"
        binding.tvModeSpecs.text = when (settings.mode) {
            CameraMode.VIDEO -> "${settings.videoResolution.label} · ${settings.videoFps} FPS · ${settings.videoBitrateMbps} Mbps"
            CameraMode.PROTECT -> "AI BLUR ${settings.blurIntensity}% · ${settings.filterPreset.label}"
            CameraMode.PHOTO -> "${settings.aspectRatio.label} · Q${settings.photoQuality} · ${settings.filterPreset.label}"
        }
    }

    private fun updateStorageBadge() {
        val info = StorageHelper.getStorageInfo()
        binding.tvStorage.text = info.availableLabel
        binding.tvStorage.setTextColor(getColor(if (info.isLowStorage) R.color.accent_red else R.color.text_secondary))
    }

    private fun togglePanel(panelName: String) {
        activePanel = if (activePanel == panelName) null else panelName
        binding.panelColor.visibility = if (activePanel == "COLOR") View.VISIBLE else View.GONE
        binding.panelBeauty.visibility = if (activePanel == "BEAUTY") View.VISIBLE else View.GONE
        binding.panelBlur.visibility = if (activePanel == "BLUR") View.VISIBLE else View.GONE
        binding.panelPro.visibility = if (activePanel == "PRO") View.VISIBLE else View.GONE
        binding.panelVideo.visibility = if (activePanel == "VIDEO") View.VISIBLE else View.GONE
    }

    private fun getActiveWheel(): ColorWheelState = when (activeWheelIndex) {
        0 -> settings.shadowsWheel
        1 -> settings.midtonesWheel
        2 -> settings.highlightsWheel
        else -> settings.globalWheel
    }

    private fun selectColorWheel(index: Int) {
        activeWheelIndex = index
        val tabs = listOf(binding.wheelTabShadows, binding.wheelTabMidtones, binding.wheelTabHighlights, binding.wheelTabGlobal)
        val names = listOf("Shadows", "Midtones", "Highlights", "Global")
        tabs.forEachIndexed { i, tv -> tv.setTextColor(getColor(if (i == index) R.color.accent_gold else R.color.text_secondary)) }
        binding.tvActiveWheelName.text = names[index]
        val w = getActiveWheel()
        binding.colorWheelView.setHueSat(w.hue, w.sat)
        binding.tvWheelHueSat.text = String.format(Locale.US, "Hue %d   Sat %d", w.hue.toInt(), (w.sat * 100).toInt())
        binding.seekWheelLuminance.progress = (w.luminance + 50).coerceIn(0, 100)
        binding.tvWheelLumVal.text = "${w.luminance}"
    }

    private fun resetAllColorGrading() {
        settings.filterPreset = ColorFilterPreset.NATURAL
        settings.filterIntensity = 80
        settings.brightness = 0
        settings.contrast = 0
        settings.saturation = 0
        settings.warmth = 0
        settings.sharpness = 20
        settings.shadowsWheel = ColorWheelState()
        settings.midtonesWheel = ColorWheelState()
        settings.highlightsWheel = ColorWheelState()
        settings.globalWheel = ColorWheelState()
        settings.colorMix = Array(8) { ColorMixChannel() }
        selectMixChannel(activeMixChannel)
        binding.seekFilterIntensity.progress = 80
        binding.seekBrightness.progress = 50
        binding.seekContrast.progress = 50
        binding.seekSaturation.progress = 50
        binding.seekWarmth.progress = 50
        binding.seekSharpness.progress = 20
        selectColorWheel(activeWheelIndex)
        applyPreviewColorFilter()
        updateTopBadges()
        Toast.makeText(this, "Color grading reset to Natural", Toast.LENGTH_SHORT).show()
    }

    private fun showColorSubTab(tab: Int) {
        binding.sectionColorWheels.visibility = if (tab == 0) View.VISIBLE else View.GONE
        binding.sectionColorMix.visibility = if (tab == 1) View.VISIBLE else View.GONE
        binding.sectionColorBasic.visibility = if (tab == 2) View.VISIBLE else View.GONE
        binding.colorSubTabWheels.setTextColor(getColor(if (tab == 0) R.color.accent_gold else R.color.text_secondary))
        binding.colorSubTabMix.setTextColor(getColor(if (tab == 1) R.color.accent_gold else R.color.text_secondary))
        binding.colorSubTabBasic.setTextColor(getColor(if (tab == 2) R.color.accent_gold else R.color.text_secondary))
    }

    private fun selectMixChannel(index: Int) {
        activeMixChannel = index
        val names = listOf("Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "Magenta")
        val dots = listOf(binding.mixRed, binding.mixOrange, binding.mixYellow, binding.mixGreen, binding.mixAqua, binding.mixBlue, binding.mixPurple, binding.mixMagenta)
        dots.forEachIndexed { i, tv -> tv.text = if (i == index) "●" else "○" }
        val ch = settings.colorMix[index]
        binding.tvMixChannelName.text = "${names[index]} — Hue"
        binding.seekMixHue.progress = (ch.hueShift + 50).coerceIn(0, 100)
        binding.seekMixSat.progress = (ch.satShift + 50).coerceIn(0, 100)
        binding.seekMixLum.progress = (ch.lumShift + 50).coerceIn(0, 100)
        binding.tvMixHueVal.text = "${ch.hueShift}"
        binding.tvMixSatVal.text = "${ch.satShift}"
        binding.tvMixLumVal.text = "${ch.lumShift}"
    }

    private fun setFilter(preset: ColorFilterPreset) {
        settings.filterPreset = preset
        applyPreviewColorFilter()
        updateTopBadges()
    }

    private fun setBlurPreset(preset: BlurPreset) {
        settings.blurPreset = preset
        settings.blurIntensity = preset.defaultIntensity
        binding.seekBlurIntensity.progress = preset.defaultIntensity
        binding.tvBlurVal.text = "${preset.defaultIntensity}%"
        updateTopBadges()
    }

    private fun setVideoRes(preset: VideoResolutionPreset) {
        settings.videoResolution = preset
        if (settings.mode == CameraMode.VIDEO) startCamera()
        updateTopBadges()
    }

    private fun setVideoFps(fps: Int) {
        val supported = controller.getSensorProfile()?.supportedFpsList ?: listOf(30)
        val maxFps = supported.maxOrNull() ?: 30
        if (fps > maxFps) {
            Toast.makeText(this, "${fps} FPS not supported by hardware. Max: $maxFps FPS", Toast.LENGTH_SHORT).show()
            settings.videoFps = maxFps
        } else {
            settings.videoFps = fps
        }
        if (settings.mode == CameraMode.VIDEO) startCamera()
        updateTopBadges()
    }

    private fun setBitrate(mbps: Int) {
        settings.videoBitrateMbps = mbps
        prefs.defaultBitrateMbps = mbps
        if (settings.mode == CameraMode.VIDEO) startCamera()
        updateTopBadges()
    }

    private fun applyPreviewColorFilter() {
        val matrix = ColorGradingEngine.buildColorMatrix(settings)
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        binding.previewView.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
    }

    private fun onShutterPressed() {
        if (isProcessing) return
        if (settings.mode == CameraMode.VIDEO) {
            toggleVideoRecording()
            return
        }

        if (settings.timerSeconds > 0) {
            binding.tvCountdown.visibility = View.VISIBLE
            object : CountDownTimer(settings.timerSeconds * 1000L, 1000L) {
                override fun onTick(ms: Long) {
                    binding.tvCountdown.text = ((ms / 1000L) + 1).toString()
                }
                override fun onFinish() {
                    binding.tvCountdown.visibility = View.GONE
                    executePhotoCapture()
                }
            }.start()
        } else {
            executePhotoCapture()
        }
    }

    private fun executePhotoCapture() {
        // Front Screen Flash pulse if enabled
        val useScreenFlash = settings.isFrontCamera && settings.flashMode == FlashModeOption.ON
        if (useScreenFlash) {
            binding.screenFlashOverlay.visibility = View.VISIBLE
        }

        isProcessing = true
        binding.progressCapture.visibility = View.VISIBLE

        controller.capturePhotoBitmap(
            isFrontCamera = settings.isFrontCamera,
            onCaptured = { rawBitmap ->
                if (useScreenFlash) {
                    runOnUiThread { binding.screenFlashOverlay.visibility = View.GONE }
                }
                lifecycleScope.launch(Dispatchers.Default) {
                    try {
                        val cropped = ImageUtils.cropToAspect(rawBitmap, settings.aspectRatio.ratioFloat)
                        if (cropped != rawBitmap) rawBitmap.recycle()

                        val folder = prefs.saveFolder
                        if (settings.saveOriginalAndEdited && settings.mode == CameraMode.PROTECT) {
                            StorageHelper.saveBitmap(this@MainActivity, cropped, settings.photoQuality, folder, "ORIG")
                        }

                        var working = cropped

                        var geminiUsed = false
                        if (settings.mode == CameraMode.PROTECT && prefs.useGeminiProtect && prefs.geminiApiKey.isNotBlank()) {
                            withContext(Dispatchers.Main) {
                                Toast.makeText(this@MainActivity, "Gemini AI editing (${settings.blurIntensity}% blur)...", Toast.LENGTH_SHORT).show()
                            }
                            val res = withContext(Dispatchers.IO) {
                                GeminiImageEditor.editPhoto(working, settings.blurIntensity, prefs.geminiApiKey, prefs.geminiModel)
                            }
                            res.onSuccess { edited ->
                                if (working != cropped) working.recycle()
                                working = edited
                                geminiUsed = true
                            }.onFailure { err ->
                                withContext(Dispatchers.Main) {
                                    Toast.makeText(this@MainActivity, "Gemini unavailable (${err.message?.take(45)}), using offline blur", Toast.LENGTH_LONG).show()
                                }
                            }
                        }

                        if (!geminiUsed && settings.mode == CameraMode.PROTECT && settings.blurIntensity > 0) {
                            val blurred = PortraitBlurProcessor.applyPortraitBlur(working, settings.blurIntensity)
                            if (blurred != working && working != cropped) working.recycle()
                            working = blurred
                        }

                        if (!geminiUsed && (settings.faceSmoothEnabled || settings.pimpleReductionEnabled)) {
                            val beauty = FaceBeautyProcessor.process(
                                working,
                                settings.faceSmoothIntensity,
                                settings.pimpleReductionEnabled,
                                settings.skinTexturePreserve
                            )
                            if (beauty != working && working != cropped) working.recycle()
                            working = beauty
                        }

                        // 3. Live Color Grading & Sharpness
                        val graded = ColorGradingEngine.applyColorGrading(working, settings)
                        val suffix = if (settings.mode == CameraMode.PROTECT) "PORTRAIT_EDIT" else "EDIT"
                        val savedUri = StorageHelper.saveBitmap(this@MainActivity, graded, settings.photoQuality, folder, suffix)

                        if (graded != working && graded != cropped) graded.recycle()
                        if (working != cropped) working.recycle()
                        cropped.recycle()

                        withContext(Dispatchers.Main) {
                            isProcessing = false
                            binding.progressCapture.visibility = View.GONE
                            updateStorageBadge()
                            if (savedUri != null) {
                                Toast.makeText(this@MainActivity, "Saved to $folder", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(this@MainActivity, "Failed to save image", Toast.LENGTH_SHORT).show()
                            }
                        }
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            isProcessing = false
                            binding.progressCapture.visibility = View.GONE
                            Toast.makeText(this@MainActivity, "Processing error: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onCaptureError = { msg ->
                runOnUiThread {
                    if (useScreenFlash) binding.screenFlashOverlay.visibility = View.GONE
                    isProcessing = false
                    binding.progressCapture.visibility = View.GONE
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    private fun toggleVideoRecording() {
        if (controller.isRecording) {
            controller.stopVideoRecording()
            timerHandler.removeCallbacks(recordingTicker)
            binding.tvRecTimer.visibility = View.GONE
            return
        }

        val hasAudio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        recordingSeconds = 0
        binding.tvRecTimer.visibility = View.VISIBLE
        binding.tvRecTimer.text = "REC 00:00"
        timerHandler.postDelayed(recordingTicker, 1000L)

        controller.startVideoRecording(prefs.saveFolder, hasAudio) { event ->
            when (event) {
                is VideoRecordEvent.Finalize -> {
                    timerHandler.removeCallbacks(recordingTicker)
                    binding.tvRecTimer.visibility = View.GONE
                    updateStorageBadge()
                    if (!event.hasError()) {
                        Toast.makeText(this, "Video saved!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Video error: ${event.error}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun showSensorInfoDialog() {
        val profile = controller.getSensorProfile()
            ?: CameraHardwareInfo.queryCameraProfile(this, settings.isFrontCamera)
        val db = DialogSensorInfoBinding.inflate(layoutInflater)
        if (profile != null) {
            db.tvSensorDetails.text = buildString {
                appendLine("Camera: ${profile.facingLabel} (ID ${profile.cameraId})")
                appendLine("Hardware Level: ${profile.hardwareLevel}")
                appendLine("Resolution: ${profile.megapixel}")
                appendLine("Sensor Size: ${profile.sensorSizeMm}")
                appendLine("Aperture: ${profile.apertures}")
                appendLine("Focal Length: ${profile.focalLengthsMm}")
                appendLine("ISO Range: ${profile.isoRange.lower} – ${profile.isoRange.upper}")
                appendLine("OIS: ${if (profile.hasOis) "Supported" else "Not Supported"}")
                appendLine("EIS: ${if (profile.hasEis) "Supported" else "Not Supported"}")
                appendLine("Flash: ${if (profile.hasFlash) "Available" else "None"}")
                appendLine("Supported FPS: ${profile.supportedFpsList.joinToString(", ")}")
                appendLine("Photo Sizes: ${profile.supportedPhotoSizes.take(5).joinToString { "${it.width}x${it.height}" }}")
                appendLine("Video Sizes: ${profile.supportedVideoSizes.take(5).joinToString { "${it.width}x${it.height}" }}")
            }
        } else {
            db.tvSensorDetails.text = "Unable to read camera sensor characteristics."
        }
        AlertDialog.Builder(this, com.google.android.material.R.style.ThemeOverlay_Material3_MaterialAlertDialog_Centered)
            .setTitle("Camera Sensor Information")
            .setView(db.root)
            .setPositiveButton("CLOSE", null)
            .show()
    }

    private fun bindSeek(seek: SeekBar, initial: Int, onChange: (Int) -> Unit) {
        seek.progress = initial.coerceIn(0, seek.max)
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) onChange(progress)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (prefs.volumeButtonShutter &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            onShutterPressed()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER && settings.showLevel) {
            val gx = event.values[0]
            val gy = event.values[1]
            val rollRad = atan2(gx.toDouble(), gy.toDouble())
            binding.levelIndicator.rollDegrees = Math.toDegrees(rollRad).toFloat()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onResume() {
        super.onResume()
        loadPrefsIntoSettings()
        deviceMonitor.start()
        accelerometer?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        updateStorageBadge()
    }

    override fun onPause() {
        super.onPause()
        deviceMonitor.stop()
        sensorManager?.unregisterListener(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        timerHandler.removeCallbacks(recordingTicker)
        controller.release()
    }
}

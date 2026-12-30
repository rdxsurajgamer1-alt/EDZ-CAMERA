package com.rdx.camerapro.camera

data class ColorWheelState(
    var hue: Float = 0f,
    var sat: Float = 0f,
    var luminance: Int = 0
)

data class ColorMixChannel(
    var hueShift: Int = 0,
    var satShift: Int = 0,
    var lumShift: Int = 0
)

data class CameraSettings(
    var mode: CameraMode = CameraMode.PHOTO,
    var isFrontCamera: Boolean = false,
    var aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_4_3,
    var photoQuality: Int = 95,
    var hdrEnabled: Boolean = false,
    var flashMode: FlashModeOption = FlashModeOption.AUTO,
    var torchMode: TorchMode = TorchMode.OFF,
    var timerSeconds: Int = 0,

    var videoResolution: VideoResolutionPreset = VideoResolutionPreset.FHD_1080,
    var customVideoWidth: Int = 1920,
    var customVideoHeight: Int = 1080,
    var videoFps: Int = 30,
    var videoBitrateMbps: Int = 20,
    var stabilizationEnabled: Boolean = true,
    var audioSource: AudioSourceMode = AudioSourceMode.MIC,
    var audioVolumePercent: Int = 100,

    var filterPreset: ColorFilterPreset = ColorFilterPreset.NATURAL,
    var filterIntensity: Int = 80,
    var brightness: Int = 0,
    var contrast: Int = 0,
    var saturation: Int = 0,
    var sharpness: Int = 20,
    var warmth: Int = 0,

    var shadowsWheel: ColorWheelState = ColorWheelState(),
    var midtonesWheel: ColorWheelState = ColorWheelState(),
    var highlightsWheel: ColorWheelState = ColorWheelState(),
    var globalWheel: ColorWheelState = ColorWheelState(),

    var colorMix: Array<ColorMixChannel> = Array(8) { ColorMixChannel() },

    var faceSmoothEnabled: Boolean = false,
    var faceSmoothIntensity: Int = 40,
    var pimpleReductionEnabled: Boolean = false,
    var skinTexturePreserve: Int = 75,

    var blurPreset: BlurPreset = BlurPreset.MEDIUM,
    var blurIntensity: Int = 65,
    var saveOriginalAndEdited: Boolean = true,

    var manualFocusEnabled: Boolean = false,
    var focusDistanceNormalized: Float = 0f,
    var focusLocked: Boolean = false,
    var exposureIndex: Int = 0,
    var manualIsoEnabled: Boolean = false,
    var manualIso: Int = 200,
    var manualShutterNs: Long = 10_000_000L,
    var whiteBalance: WhiteBalanceOption = WhiteBalanceOption.AUTO,

    var gridMode: Int = 1,
    var showHistogram: Boolean = false,
    var showZebra: Boolean = false,
    var showLevel: Boolean = true
)

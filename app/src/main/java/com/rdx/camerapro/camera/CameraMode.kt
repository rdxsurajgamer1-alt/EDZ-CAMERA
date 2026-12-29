package com.rdx.camerapro.camera

enum class CameraMode(val label: String) {
    PHOTO("PHOTO"),
    VIDEO("VIDEO"),
    PROTECT("PROTECT")
}

enum class AspectRatioOption(val label: String, val ratioFloat: Float) {
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_1_1("1:1", 1f),
    FULL("FULL", 0f)
}

enum class ColorFilterPreset(val label: String) {
    NATURAL("Natural"),
    CINEMATIC("Cinematic"),
    TEAL_BLUE("Teal & Blue"),
    WARM_FILM("Warm Film"),
    CUSTOM("Custom")
}

enum class BlurPreset(val label: String, val defaultIntensity: Int) {
    OFF("OFF", 0),
    LOW("Low", 35),
    MEDIUM("Medium", 65),
    HIGH("High", 92)
}

enum class TorchMode(val label: String) {
    OFF("OFF"),
    ON("ON"),
    AUTO("AUTO")
}

enum class FlashModeOption(val label: String) {
    OFF("OFF"),
    ON("ON"),
    AUTO("AUTO")
}

enum class WhiteBalanceOption(val label: String, val camera2Mode: Int) {
    AUTO("AUTO", 1),
    INCANDESCENT("TUNG", 2),
    FLUORESCENT("FLUO", 3),
    DAYLIGHT("DAY", 5),
    CLOUDY("CLOUD", 6),
    SHADE("SHADE", 8)
}

enum class AudioSourceMode(val label: String) {
    MIC("Microphone"),
    INTERNAL("Internal Audio"),
    MIX("Mic + Internal")
}

enum class VideoResolutionPreset(val label: String, val width: Int, val height: Int) {
    HD_720("720p", 1280, 720),
    FHD_1080("1080p", 1920, 1080),
    QHD_2K("2K", 2560, 1440),
    UHD_4K("4K", 3840, 2160)
}

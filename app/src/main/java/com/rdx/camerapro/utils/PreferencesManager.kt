package com.rdx.camerapro.utils

import android.content.Context
import android.content.SharedPreferences

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("rdx_camera_prefs", Context.MODE_PRIVATE)

    var photoQuality: Int
        get() = prefs.getInt("photo_quality", 95)
        set(value) = prefs.edit().putInt("photo_quality", value.coerceIn(50, 100)).apply()

    var saveOriginalAndEdited: Boolean
        get() = prefs.getBoolean("save_orig_edited", true)
        set(value) = prefs.edit().putBoolean("save_orig_edited", value).apply()

    var saveFolder: String
        get() = prefs.getString("save_folder", "DCIM/RDXCameraPro") ?: "DCIM/RDXCameraPro"
        set(value) = prefs.edit().putString("save_folder", value).apply()

    var volumeButtonShutter: Boolean
        get() = prefs.getBoolean("volume_shutter", true)
        set(value) = prefs.edit().putBoolean("volume_shutter", value).apply()

    var defaultBitrateMbps: Int
        get() = prefs.getInt("video_bitrate_mbps", 20)
        set(value) = prefs.edit().putInt("video_bitrate_mbps", value).apply()

    var gridMode: Int
        get() = prefs.getInt("grid_mode", 1) // 0=Off, 1=3x3, 2=Golden, 3=Crosshair
        set(value) = prefs.edit().putInt("grid_mode", value).apply()

    var showHistogram: Boolean
        get() = prefs.getBoolean("show_histogram", false)
        set(value) = prefs.edit().putBoolean("show_histogram", value).apply()

    var showZebra: Boolean
        get() = prefs.getBoolean("show_zebra", false)
        set(value) = prefs.edit().putBoolean("show_zebra", value).apply()

    var showLevel: Boolean
        get() = prefs.getBoolean("show_level", true)
        set(value) = prefs.edit().putBoolean("show_level", value).apply()

    var geminiApiKey: String
        get() = prefs.getString("gemini_api_key", "") ?: ""
        set(value) = prefs.edit().putString("gemini_api_key", value.trim()).apply()

    var useGeminiProtect: Boolean
        get() = prefs.getBoolean("use_gemini_protect", false)
        set(value) = prefs.edit().putBoolean("use_gemini_protect", value).apply()

    var geminiModel: String
        get() = prefs.getString("gemini_model", "gemini-nano-banana-2.1") ?: "gemini-nano-banana-2.1"
        set(value) = prefs.edit().putString("gemini_model", value.trim()).apply()
}

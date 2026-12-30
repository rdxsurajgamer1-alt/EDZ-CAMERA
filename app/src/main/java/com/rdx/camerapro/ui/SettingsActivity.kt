package com.rdx.camerapro.ui

import android.os.Bundle
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.rdx.camerapro.databinding.ActivitySettingsBinding
import com.rdx.camerapro.storage.StorageHelper
import com.rdx.camerapro.utils.PreferencesManager
import com.rdx.camerapro.utils.RdxCrashHandler

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var prefs: PreferencesManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        prefs = PreferencesManager(this)

        binding.btnBack.setOnClickListener { finish() }

        binding.seekQuality.progress = (prefs.photoQuality - 50).coerceIn(0, 50)
        binding.tvQualityVal.text = "${prefs.photoQuality}%"
        binding.seekQuality.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                val q = 50 + p
                binding.tvQualityVal.text = "$q%"
                if (fromUser) prefs.photoQuality = q
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        binding.switchVolumeShutter.isChecked = prefs.volumeButtonShutter
        binding.switchVolumeShutter.setOnCheckedChangeListener { _, checked ->
            prefs.volumeButtonShutter = checked
        }

        binding.switchSaveOriginal.isChecked = prefs.saveOriginalAndEdited
        binding.switchSaveOriginal.setOnCheckedChangeListener { _, checked ->
            prefs.saveOriginalAndEdited = checked
        }

        binding.switchLevel.isChecked = prefs.showLevel
        binding.switchLevel.setOnCheckedChangeListener { _, checked ->
            prefs.showLevel = checked
        }

        binding.tvSaveFolder.text = prefs.saveFolder
        binding.btnToggleFolder.setOnClickListener {
            prefs.saveFolder = if (prefs.saveFolder.startsWith("DCIM")) {
                "Pictures/RDXCameraPro"
            } else {
                "DCIM/RDXCameraPro"
            }
            binding.tvSaveFolder.text = prefs.saveFolder
        }

        val info = StorageHelper.getStorageInfo()
        binding.tvStorageStatus.text = if (info.isLowStorage) {
            "WARNING: Low Storage (${info.availableLabel})"
        } else {
            "Available Storage: ${info.availableLabel}"
        }

        binding.switchGeminiProtect.isChecked = prefs.useGeminiProtect
        binding.switchGeminiProtect.setOnCheckedChangeListener { _, checked -> prefs.useGeminiProtect = checked }
        binding.etGeminiApiKey.setText(prefs.geminiApiKey)
        binding.btnSaveGeminiKey.setOnClickListener {
            val key = binding.etGeminiApiKey.text.toString().trim()
            prefs.geminiApiKey = key
            Toast.makeText(this, if (key.isEmpty()) "API Key cleared" else "Gemini API Key saved on phone!", Toast.LENGTH_SHORT).show()
        }

        val lastCrash = RdxCrashHandler.getLastCrashLog(this)
        binding.tvCrashStatus.text = if (lastCrash == null) {
            "Crash Protection: Active (No crashes recorded)"
        } else {
            "Last crash captured safely in cache."
        }
    }
}

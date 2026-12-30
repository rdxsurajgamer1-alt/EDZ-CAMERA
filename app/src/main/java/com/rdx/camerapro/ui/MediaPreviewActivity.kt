package com.rdx.camerapro.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.MediaController
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.rdx.camerapro.R
import com.rdx.camerapro.databinding.ActivityMediaPreviewBinding
import com.rdx.camerapro.processing.ImageUtils
import com.rdx.camerapro.processing.PortraitBlurProcessor
import com.rdx.camerapro.storage.MediaRepository
import com.rdx.camerapro.storage.StorageHelper
import com.rdx.camerapro.utils.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MediaPreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMediaPreviewBinding
    private lateinit var mediaUri: Uri
    private var isVideo = false
    private var originalBitmap: Bitmap? = null
    private var currentBitmap: Bitmap? = null
    private var activeTool = -1
    private val toolValues = intArrayOf(0, 0, 0, 0)
    private var isBusy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMediaPreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val uriStr = intent.getStringExtra("uri") ?: run { finish(); return }
        mediaUri = Uri.parse(uriStr)
        isVideo = intent.getBooleanExtra("isVideo", false)
        binding.tvTitle.text = intent.getStringExtra("name") ?: "RDX Media"

        if (isVideo) {
            binding.ivPreview.visibility = View.GONE
            binding.editorBar.visibility = View.GONE
            binding.btnSaveEdit.visibility = View.GONE
            binding.videoView.visibility = View.VISIBLE
            binding.videoView.setMediaController(MediaController(this))
            binding.videoView.setVideoURI(mediaUri)
            binding.videoView.start()
        } else {
            binding.videoView.visibility = View.GONE
            binding.ivPreview.visibility = View.VISIBLE
            binding.editorBar.visibility = View.VISIBLE
            binding.btnSaveEdit.visibility = View.VISIBLE
            Glide.with(this).load(mediaUri).into(binding.ivPreview)
            loadEditableBitmap()
            setupEditorControls()
        }

        binding.btnBack.setOnClickListener { finish() }

        binding.btnSaveEdit.setOnClickListener {
            val bmp = currentBitmap ?: run {
                Toast.makeText(this, "No edits to save", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val prefs = PreferencesManager(this)
            val saved = StorageHelper.saveBitmap(this, bmp, prefs.photoQuality, prefs.saveFolder, "EDITED")
            Toast.makeText(this, if (saved != null) "Saved edited photo!" else "Failed to save", Toast.LENGTH_SHORT).show()
        }

        binding.btnShare.setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = if (isVideo) "video/mp4" else "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, mediaUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Share"))
        }

        binding.btnDelete.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Delete file?")
                .setMessage("This will permanently remove the selected photo/video.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete") { _, _ ->
                    if (MediaRepository.deleteMedia(this, mediaUri)) {
                        Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
                .show()
        }
    }

    private fun loadEditableBitmap() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                contentResolver.openInputStream(mediaUri)?.use { stream ->
                    val raw = BitmapFactory.decodeStream(stream)
                    if (raw != null) {
                        val maxSide = 1600
                        val m = maxOf(raw.width, raw.height)
                        originalBitmap = if (m > maxSide) {
                            val ratio = maxSide.toFloat() / m
                            Bitmap.createScaledBitmap(raw, (raw.width * ratio).toInt().coerceAtLeast(1), (raw.height * ratio).toInt().coerceAtLeast(1), true).also { raw.recycle() }
                        } else raw
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private fun setupEditorControls() {
        binding.toolPortraitBlur.setOnClickListener { selectTool(0, "Portrait Blur") }
        binding.toolPop.setOnClickListener { selectTool(1, "Pop") }
        binding.toolSharpen.setOnClickListener { selectTool(2, "Sharpen") }
        binding.toolDenoise.setOnClickListener { selectTool(3, "Denoise") }
        binding.toolReset.setOnClickListener {
            for (i in toolValues.indices) toolValues[i] = 0
            binding.seekToolValue.progress = 0
            binding.tvToolValue.text = "0"
            currentBitmap = null
            originalBitmap?.let { binding.ivPreview.setImageBitmap(it) }
            Toast.makeText(this, "Reset to original", Toast.LENGTH_SHORT).show()
        }
        binding.seekToolValue.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                binding.tvToolValue.text = "$progress"
                if (activeTool in 0..3) toolValues[activeTool] = progress
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { applyAllEdits() }
        })
    }

    private fun selectTool(index: Int, label: String) {
        activeTool = index
        binding.sliderRow.visibility = View.VISIBLE
        binding.tvToolLabel.text = label
        binding.seekToolValue.progress = toolValues[index]
        binding.tvToolValue.text = "${toolValues[index]}"
        listOf(binding.toolPortraitBlur, binding.toolPop, binding.toolSharpen, binding.toolDenoise)
            .forEachIndexed { i, tv -> tv.setTextColor(getColor(if (i == index) R.color.accent_cyan else R.color.text_primary)) }
    }

    private fun applyAllEdits() {
        val base = originalBitmap ?: return
        if (isBusy) return
        val blur = toolValues[0]; val pop = toolValues[1]; val sharpen = toolValues[2]; val denoise = toolValues[3]
        if (blur == 0 && pop == 0 && sharpen == 0 && denoise == 0) {
            currentBitmap = null; binding.ivPreview.setImageBitmap(base); return
        }
        isBusy = true
        binding.progressEdit.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.Default) {
            var work = base.copy(Bitmap.Config.ARGB_8888, true)
            if (denoise > 0) { val n = ImageUtils.applyDenoise(work, denoise); if (n != work) work.recycle(); work = n }
            if (blur > 0) { val n = PortraitBlurProcessor.applyPortraitBlur(work, blur); if (n != work) work.recycle(); work = n }
            if (pop > 0) { val n = ImageUtils.applyPop(work, pop); if (n != work) work.recycle(); work = n }
            if (sharpen > 0) { val n = ImageUtils.applySharpness(work, sharpen); if (n != work) work.recycle(); work = n }
            withContext(Dispatchers.Main) {
                currentBitmap = work
                binding.ivPreview.setImageBitmap(work)
                binding.progressEdit.visibility = View.GONE
                isBusy = false
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        originalBitmap?.recycle()
        originalBitmap = null
    }
}

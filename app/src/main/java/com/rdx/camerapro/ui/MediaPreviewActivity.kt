package com.rdx.camerapro.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.MediaController
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide
import com.rdx.camerapro.databinding.ActivityMediaPreviewBinding
import com.rdx.camerapro.storage.MediaRepository

class MediaPreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMediaPreviewBinding
    private lateinit var mediaUri: Uri
    private var isVideo = false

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
            binding.videoView.visibility = View.VISIBLE
            binding.videoView.setMediaController(MediaController(this))
            binding.videoView.setVideoURI(mediaUri)
            binding.videoView.start()
        } else {
            binding.videoView.visibility = View.GONE
            binding.ivPreview.visibility = View.VISIBLE
            Glide.with(this).load(mediaUri).into(binding.ivPreview)
        }

        binding.btnBack.setOnClickListener { finish() }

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
                    } else {
                        Toast.makeText(this, "Could not delete file", Toast.LENGTH_SHORT).show()
                    }
                }
                .show()
        }
    }
}

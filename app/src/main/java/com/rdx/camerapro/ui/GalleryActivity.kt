package com.rdx.camerapro.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import com.rdx.camerapro.R
import com.rdx.camerapro.databinding.ActivityGalleryBinding
import com.rdx.camerapro.storage.MediaRepository
import com.rdx.camerapro.storage.StorageHelper
import com.rdx.camerapro.ui.adapters.MediaAdapter

class GalleryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGalleryBinding
    private lateinit var adapter: MediaAdapter
    private var showingVideos = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGalleryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = MediaAdapter { item ->
            val intent = Intent(this, MediaPreviewActivity::class.java).apply {
                putExtra("uri", item.uri.toString())
                putExtra("isVideo", item.isVideo)
                putExtra("name", item.displayName)
            }
            startActivity(intent)
        }

        binding.rvMedia.layoutManager = GridLayoutManager(this, 3)
        binding.rvMedia.adapter = adapter

        binding.btnBack.setOnClickListener { finish() }
        binding.tabPhotos.setOnClickListener {
            showingVideos = false
            loadItems()
        }
        binding.tabVideos.setOnClickListener {
            showingVideos = true
            loadItems()
        }
    }

    private fun loadItems() {
        val items = MediaRepository.loadMedia(this, showingVideos)
        adapter.submitList(items)
        binding.tabPhotos.setTextColor(getColor(if (!showingVideos) R.color.accent_gold else R.color.text_secondary))
        binding.tabVideos.setTextColor(getColor(if (showingVideos) R.color.accent_red else R.color.text_secondary))
        val storage = StorageHelper.getStorageInfo()
        binding.tvStorageInfo.text = storage.availableLabel
    }

    override fun onResume() {
        super.onResume()
        loadItems()
    }
}

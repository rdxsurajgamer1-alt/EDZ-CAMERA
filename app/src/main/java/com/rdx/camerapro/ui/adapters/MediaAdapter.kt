package com.rdx.camerapro.ui.adapters

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.rdx.camerapro.databinding.ItemMediaBinding
import com.rdx.camerapro.storage.MediaItem

class MediaAdapter(
    private val onClick: (MediaItem) -> Unit
) : RecyclerView.Adapter<MediaAdapter.MediaVH>() {

    private val items = mutableListOf<MediaItem>()

    fun submitList(list: List<MediaItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MediaVH {
        val binding = ItemMediaBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MediaVH(binding)
    }

    override fun onBindViewHolder(holder: MediaVH, position: Int) {
        val item = items[position]
        Glide.with(holder.binding.ivThumb.context)
            .load(item.uri)
            .centerCrop()
            .into(holder.binding.ivThumb)

        holder.binding.ivVideoBadge.visibility = if (item.isVideo) View.VISIBLE else View.GONE
        holder.binding.tvTag.visibility = if (!item.isVideo) View.VISIBLE else View.GONE
        holder.binding.tvTag.text = if (item.isOriginal) "ORIG" else "EDIT"
        holder.binding.root.setOnClickListener { onClick(item) }
    }

    override fun getItemCount(): Int = items.size

    class MediaVH(val binding: ItemMediaBinding) : RecyclerView.ViewHolder(binding.root)
}

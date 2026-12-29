package com.rdx.camerapro.storage

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StorageInfo(
    val availableBytes: Long,
    val totalBytes: Long,
    val availableLabel: String,
    val isLowStorage: Boolean
)

object StorageHelper {

    fun getStorageInfo(): StorageInfo {
        return try {
            val stat = StatFs(Environment.getExternalStorageDirectory().path)
            val avail = stat.availableBlocksLong * stat.blockSizeLong
            val total = stat.blockCountLong * stat.blockSizeLong
            val gb = avail / (1024.0 * 1024.0 * 1024.0)
            val label = if (gb >= 1.0) String.format(Locale.US, "%.1f GB Free", gb)
            else String.format(Locale.US, "%.0f MB Free", avail / (1024.0 * 1024.0))
            StorageInfo(
                availableBytes = avail,
                totalBytes = total,
                availableLabel = label,
                isLowStorage = avail < 500L * 1024L * 1024L // < 500 MB warning
            )
        } catch (_: Exception) {
            StorageInfo(0L, 0L, "N/A", false)
        }
    }

    fun saveBitmap(
        context: Context,
        bitmap: Bitmap,
        quality: Int,
        folder: String,
        suffix: String
    ): Uri? {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val filename = "RDX_${timestamp}_${suffix}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, folder)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ) ?: return null

        return try {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
            }
            uri
        } catch (_: Exception) {
            context.contentResolver.delete(uri, null, null)
            null
        }
    }
}

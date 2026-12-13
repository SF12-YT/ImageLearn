package com.sf12.imagelearn.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Creates small, app-private previews. The original image remains in its document provider;
 * thumbnails are disposable cache files and can always be regenerated while the URI is readable.
 */
class ThumbnailStore(private val context: Context) {
    private val directory: File
        get() = File(context.filesDir, "imagelearn/thumbnails")

    fun thumbnailFile(imageId: String): File = File(directory, "$imageId.jpg")

    suspend fun create(imageId: String, source: Uri, replaceExisting: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val target = thumbnailFile(imageId)
        if (!replaceExisting && target.isFile && target.length() > 0L) return@withContext true

        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsInput = context.contentResolver.openInputStream(source)
                ?: return@withContext false
            boundsInput.use { BitmapFactory.decodeStream(it, null, bounds) }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false

            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_EDGE)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bitmap = context.contentResolver.openInputStream(source)?.use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: return@withContext false

            try {
                if (!directory.exists() && !directory.mkdirs()) return@withContext false
                val temporary = File(directory, "$imageId.tmp")
                val written = temporary.outputStream().buffered().use { output ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
                }
                if (!written) {
                    temporary.delete()
                    return@withContext false
                }
                if (target.exists()) target.delete()
                val moved = temporary.renameTo(target)
                if (!moved) temporary.delete()
                moved
            } finally {
                bitmap.recycle()
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun sampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > maxEdge) {
            sample *= 2
        }
        return sample
    }

    private companion object {
        const val MAX_EDGE = 640
        const val JPEG_QUALITY = 86
    }
}

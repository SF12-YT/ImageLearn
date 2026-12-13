package com.sf12.imagelearn.data

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID

data class ImportResult(val imported: Int, val duplicates: Int, val failed: Int)

class ImageImportRepository(private val context: Context, private val dao: ImageLearnDao) {
    private val thumbnails = ThumbnailStore(context)
    suspend fun importUris(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        var imported = 0
        var duplicates = 0
        var failed = 0
        for (uri in uris) {
            try {
                try {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                    // A provider may grant temporary access only.
                }
                val mimeType = context.contentResolver.getType(uri) ?: "image/*"
                require(mimeType.startsWith("image/")) { "Selected file is not an image" }
                val bounds = readBounds(uri)
                val width = bounds.first
                val height = bounds.second
                require(width != null && height != null) { "Image format could not be decoded" }
                require(width.toLong() * height.toLong() <= MAX_PIXEL_COUNT) {
                    "Image dimensions exceed the import safety limit"
                }
                val metadata = readMetadata(uri)
                val hash = sha256(uri)
                if (dao.findImageByHash(hash) != null) {
                    duplicates++
                    continue
                }
                val imageId = UUID.randomUUID().toString()
                dao.insertImage(
                    ImageAsset(
                        id = imageId,
                        contentUri = uri.toString(),
                        sha256 = hash,
                        displayName = metadata.first,
                        mimeType = mimeType,
                        width = width,
                        height = height,
                        sizeBytes = metadata.second,
                        importedAt = System.currentTimeMillis(),
                        datasetSplit = splitForHash(hash)
                    )
                )
                // A preview is optional: keep the original import even if thumbnail decoding fails.
                thumbnails.create(imageId, uri)
                imported++
            } catch (_: Exception) {
                failed++
            }
        }
        ImportResult(imported, duplicates, failed)
    }

    suspend fun relinkImage(imageId: String, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Continue if the provider only grants temporary access.
            }
            val mimeType = context.contentResolver.getType(uri) ?: "image/*"
            require(mimeType.startsWith("image/")) { "Selected file is not an image" }
            val candidateHash = sha256(uri)
            val stored = dao.findImageById(imageId) ?: return@withContext false
            if (!candidateHash.equals(stored.sha256, ignoreCase = true)) return@withContext false
            dao.updateContentUri(imageId, uri.toString())
            thumbnails.create(imageId, uri, replaceExisting = true)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun splitForHash(hash: String): String {
        val bucket = hash.take(8).toLong(16) % 100
        return when {
            bucket < 80 -> "TRAIN"
            bucket < 90 -> "VALIDATION"
            else -> "TEST"
        }
    }

    private fun readMetadata(uri: Uri): Pair<String, Long?> {
        var name = uri.lastPathSegment ?: "image"
        var size: Long? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val ni = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) name = cursor.getString(ni) ?: name
                    if (si >= 0 && !cursor.isNull(si)) size = cursor.getLong(si)
                }
            }
        return name to size
    }

    private fun sha256(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        } ?: throw IllegalArgumentException("Could not open selected image")
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readBounds(uri: Uri): Pair<Int?, Int?> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        return options.outWidth.takeIf { it > 0 } to options.outHeight.takeIf { it > 0 }
    }

    private companion object {
        const val MAX_PIXEL_COUNT = 150_000_000L
    }
}

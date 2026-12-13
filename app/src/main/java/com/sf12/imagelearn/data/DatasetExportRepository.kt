package com.sf12.imagelearn.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DatasetExportResult(val imageCount: Int, val conceptCount: Int, val labelCount: Int)

/**
 * Writes a portable ZIP backup containing original image bytes and a versioned JSON manifest.
 * The export fails rather than silently producing a backup with missing or changed source files.
 */
class DatasetExportRepository(
    private val context: Context,
    private val dao: ImageLearnDao
) {
    suspend fun export(destination: Uri): DatasetExportResult {
        val images = dao.getAllImagesWithLabels()
        val concepts = dao.getAllConcepts()
        val labelRefs = dao.getAllImageConceptRefs()
        val conceptFeedback = dao.getAllConceptFeedback()
        val refsByImage = labelRefs.groupBy { it.imageId }
        val conceptById = concepts.associateBy { it.id }

        val temporaryArchive = File.createTempFile("imagelearn-export-", ".zip", context.cacheDir)
        try {
        ZipOutputStream(BufferedOutputStream(temporaryArchive.outputStream())).use { zip ->
            val imageManifest = JSONArray()
            for (item in images) {
                val image = item.image
                val safeName = image.displayName
                    .substringAfterLast('/')
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    .take(100)
                    .ifBlank { "image" }
                val archivePath = "images/${image.id}_$safeName"
                val digest = MessageDigest.getInstance("SHA-256")
                val source = context.contentResolver.openInputStream(Uri.parse(image.contentUri))
                    ?: throw IllegalStateException("Original image is unavailable: ${image.displayName}")

                zip.putNextEntry(ZipEntry(archivePath))
                source.use { input ->
                    BufferedInputStream(input).use { buffered ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = buffered.read(buffer)
                            if (count < 0) break
                            digest.update(buffer, 0, count)
                            zip.write(buffer, 0, count)
                        }
                    }
                }
                zip.closeEntry()

                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                check(actualHash.equals(image.sha256, ignoreCase = true)) {
                    "Image content changed or no longer matches its recorded hash: ${image.displayName}"
                }

                val imageLabels = JSONArray()
                refsByImage[image.id].orEmpty().forEach { ref ->
                    val concept = conceptById[ref.conceptId]
                    imageLabels.put(
                        JSONObject()
                            .put("conceptId", ref.conceptId)
                            .put("conceptName", concept?.name ?: JSONObject.NULL)
                            .put("source", ref.source)
                            .put("reviewStatus", ref.reviewStatus)
                            .put("createdAt", ref.createdAt)
                    )
                }

                imageManifest.put(
                    JSONObject()
                        .put("id", image.id)
                        .put("file", archivePath)
                        .put("sha256", image.sha256)
                        .put("displayName", image.displayName)
                        .put("mimeType", image.mimeType)
                        .put("width", image.width ?: JSONObject.NULL)
                        .put("height", image.height ?: JSONObject.NULL)
                        .put("sizeBytes", image.sizeBytes ?: JSONObject.NULL)
                        .put("importedAt", image.importedAt)
                        .put("datasetSplit", image.datasetSplit)
                        .put("labels", imageLabels)
                )
            }

            val conceptManifest = JSONArray()
            concepts.forEach { concept ->
                conceptManifest.put(
                    JSONObject()
                        .put("id", concept.id)
                        .put("name", concept.name)
                        .put("createdAt", concept.createdAt)
                )
            }

            val feedbackManifest = JSONArray()
            conceptFeedback.forEach { annotation ->
                feedbackManifest.put(
                    JSONObject()
                        .put("imageId", annotation.imageId)
                        .put("conceptId", annotation.conceptId)
                        .put("isPositive", annotation.isPositive)
                        .put("createdAt", annotation.createdAt)
                )
            }

            val manifest = JSONObject()
                .put("format", "ImageLearnDataset")
                .put("formatVersion", 1)
                .put("exportedAt", System.currentTimeMillis())
                .put("imageCount", images.size)
                .put("conceptCount", concepts.size)
                .put("labelCount", labelRefs.size)
                .put("conceptFeedbackCount", conceptFeedback.size)
                .put("conceptFeedback", feedbackManifest)
                .put("concepts", conceptManifest)
                .put("images", imageManifest)

            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }

        val output = context.contentResolver.openOutputStream(destination, "w")
            ?: throw IllegalStateException("Could not open the selected export destination")
        output.use { destinationStream ->
            FileInputStream(temporaryArchive).buffered().use { source ->
                source.copyTo(destinationStream, 64 * 1024)
            }
        }
        return DatasetExportResult(images.size, concepts.size, labelRefs.size)
        } finally {
            temporaryArchive.delete()
        }
    }
}

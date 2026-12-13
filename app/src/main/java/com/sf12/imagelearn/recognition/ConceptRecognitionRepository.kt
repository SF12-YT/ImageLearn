package com.sf12.imagelearn.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.sqrt

data class ConceptMatch(val concept: String, val similarity: Float)

class ConceptRecognitionRepository(context: Context) {
    private val app = context.applicationContext
    private val modelDir = File(app.filesDir, "models/mobileclip2-s0")
    private val revision = "9971c65"
    private val baseUrl = "https://huggingface.co/AX1Y2JP/MobileCLIP2-S0-ONNX/resolve/$revision"

    suspend fun recognise(uri: Uri, concepts: List<String>): List<ConceptMatch> = withContext(Dispatchers.IO) {
        val names = concepts.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        require(names.isNotEmpty()) { "Create at least one concept before recognition." }
        ensureModelFiles()
        val bitmap = app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: error("The selected image could not be opened.")
        try { runModel(bitmap, names) } finally { bitmap.recycle() }
    }

    private fun ensureModelFiles() {
        if (!modelDir.exists()) modelDir.mkdirs()
        downloadIfMissing("vision_model_fp16.onnx", "$baseUrl/onnx/vision_model_fp16.onnx")
        downloadIfMissing("text_model_int8.onnx", "$baseUrl/onnx/text_model_int8.onnx")
        downloadIfMissing("vocab.json", "$baseUrl/vocab.json")
        downloadIfMissing("merges.txt", "$baseUrl/merges.txt")
    }

    private fun downloadIfMissing(name: String, url: String) {
        val target = File(modelDir, name)
        if (target.exists() && target.length() > 0L) return
        val temp = File(modelDir, "$name.part")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ImageLearn-Android")
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) { "Model download failed: " + connection.responseCode }
            connection.inputStream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
            check(temp.length() > 0L) { "Downloaded model file was empty." }
            if (target.exists()) target.delete()
            check(temp.renameTo(target)) { "Could not install downloaded model file." }
        } finally {
            connection.disconnect()
            if (temp.exists()) temp.delete()
        }
    }

    private fun runModel(bitmap: Bitmap, concepts: List<String>): List<ConceptMatch> {
        val tokenizer = ClipBpeTokenizer(File(modelDir, "vocab.json").readText(), File(modelDir, "merges.txt").readText())
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
        val vision = env.createSession(File(modelDir, "vision_model_fp16.onnx").absolutePath, options)
        val text = env.createSession(File(modelDir, "text_model_int8.onnx").absolutePath, options)
        try {
            val imageTensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(preprocess(bitmap)), longArrayOf(1, 3, 256, 256))
            val tokenData = LongArray(concepts.size * 77)
            concepts.forEachIndexed { index, name ->
                tokenizer.encode("a photo of $name").copyInto(tokenData, index * 77, 0, 77)
            }
            val textTensor = OnnxTensor.createTensor(env, LongBuffer.wrap(tokenData), longArrayOf(concepts.size.toLong(), 77))
            try {
                val imageResult = vision.run(mapOf("pixel_values" to imageTensor))
                val textResult = text.run(mapOf("input_ids" to textTensor))
                try {
                    val imageVector = firstVector(imageResult[0].value)
                    val textVectors = matrix(textResult[0].value)
                    return concepts.mapIndexed { index, name -> ConceptMatch(name, cosine(imageVector, textVectors[index])) }
                        .sortedByDescending { it.similarity }
                } finally {
                    imageResult.close()
                    textResult.close()
                }
            } finally {
                imageTensor.close()
                textTensor.close()
            }
        } finally {
            vision.close()
            text.close()
            options.close()
        }
    }

    private fun firstVector(value: Any): FloatArray = when (value) {
        is Array<*> -> value.firstOrNull() as? FloatArray ?: error("Image encoder returned an unexpected embedding.")
        is FloatArray -> value
        else -> error("Unexpected image embedding output.")
    }

    private fun matrix(value: Any): List<FloatArray> = when (value) {
        is Array<*> -> value.map { it as? FloatArray ?: error("Unexpected text embedding format.") }
        is FloatArray -> listOf(value)
        else -> error("Unexpected text embedding output.")
    }

    private fun cosine(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Image and concept embeddings have different dimensions." }
        var dot = 0.0; var aa = 0.0; var bb = 0.0
        for (i in a.indices) { dot += a[i] * b[i]; aa += a[i] * a[i]; bb += b[i] * b[i] }
        return (dot / (sqrt(aa) * sqrt(bb))).toFloat()
    }

    private fun preprocess(source: Bitmap): FloatArray {
        val scale = 256f / minOf(source.width, source.height)
        val width = (source.width * scale).toInt().coerceAtLeast(256)
        val height = (source.height * scale).toInt().coerceAtLeast(256)
        val scaled = Bitmap.createScaledBitmap(source, width, height, true)
        val pixels = IntArray(256 * 256)
        scaled.getPixels(pixels, 0, 256, (width - 256) / 2, (height - 256) / 2, 256, 256)
        if (scaled !== source) scaled.recycle()
        val plane = 256 * 256
        val output = FloatArray(plane * 3)
        for (i in pixels.indices) {
            val p = pixels[i]
            output[i] = ((p shr 16) and 255) / 255f
            output[plane + i] = ((p shr 8) and 255) / 255f
            output[plane * 2 + i] = (p and 255) / 255f
        }
        return output
    }
}

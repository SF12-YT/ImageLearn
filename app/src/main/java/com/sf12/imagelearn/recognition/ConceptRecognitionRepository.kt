package com.sf12.imagelearn.recognition

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.sf12.imagelearn.data.Concept
import com.sf12.imagelearn.data.ConceptFeedback
import com.sf12.imagelearn.data.ImageAssetWithLabels
import com.sf12.imagelearn.data.ImageEmbedding
import com.sf12.imagelearn.data.ImageLearnDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

data class ConceptMatch(val concept: String, val similarity: Float)
data class ImageSearchMatch(val image: ImageAssetWithLabels, val similarityPercent: Int)
data class IndexProgress(val completed: Int, val total: Int)

data class ConceptEvaluationResult(
    val concept: String,
    val validationPositive: Int,
    val validationNegative: Int,
    val testPositive: Int,
    val testNegative: Int,
    val threshold: Float?,
    val truePositive: Int = 0,
    val falsePositive: Int = 0,
    val falseNegative: Int = 0,
    val trueNegative: Int = 0,
    val precision: Float? = null,
    val recall: Float? = null,
    val f1: Float? = null,
    val message: String? = null
)

class ConceptRecognitionRepository(context: Context) {
    private val app = context.applicationContext
    private val modelDir = File(app.filesDir, "models/mobileclip2-s0")
    private val revision = "9971c65"
    private val baseUrl = "https://huggingface.co/AX1Y2JP/MobileCLIP2-S0-ONNX/resolve/$revision"
    private val env: OrtEnvironment by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { OrtEnvironment.getEnvironment() }
    private val sessionOptions by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        OrtSession.SessionOptions().apply { setIntraOpNumThreads(2); setInterOpNumThreads(1) }
    }
    private val visionSession: OrtSession by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ensureModelFiles()
        env.createSession(File(modelDir, "vision_model_fp16.onnx").absolutePath, sessionOptions)
    }
    private val textSession: OrtSession by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ensureModelFiles()
        env.createSession(File(modelDir, "text_model_int8.onnx").absolutePath, sessionOptions)
    }
    private val tokenizer: ClipBpeTokenizer by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ensureModelFiles()
        ClipBpeTokenizer(File(modelDir, "vocab.json").readText(), File(modelDir, "merges.txt").readText())
    }
    private val textEmbeddingCache = HashMap<String, FloatArray>()

    suspend fun indexMissingImages(
        dao: ImageLearnDao,
        images: List<ImageAssetWithLabels>,
        onProgress: (IndexProgress) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        ensureModelFiles()
        // Initialise once; the sessions are retained for the lifetime of this repository.
        visionSession
        textSession
        val cachedById = dao.getImageEmbeddingMetadata().associateBy { it.imageId }
        val missing = images.filter { image ->
            val cached = cachedById[image.image.id]
            cached == null || cached.sourceSha256 != image.image.sha256 || cached.modelRevision != revision
        }
        val completed = AtomicInteger(0)
        val nextIndex = AtomicInteger(0)
        coroutineScope {
            repeat(minOf(INDEX_WORKERS, missing.size)) {
                launch(Dispatchers.IO) {
                    val pending = ArrayList<ImageEmbedding>(EMBEDDING_BATCH_SIZE)
                    while (true) {
                        val index = nextIndex.getAndIncrement()
                        if (index >= missing.size) break
                        val item = missing[index]
                        val bitmap = decodeBitmap(Uri.parse(item.image.contentUri))
                            ?: error("Could not open ${item.image.displayName}")
                        val vector = try { encodeImage(bitmap) } finally { bitmap.recycle() }
                        pending += ImageEmbedding(
                            imageId = item.image.id,
                            sourceSha256 = item.image.sha256,
                            vector = vector.toByteArray(),
                            dimensions = vector.size,
                            modelRevision = revision,
                            createdAt = System.currentTimeMillis()
                        )
                        onProgress(IndexProgress(completed.incrementAndGet(), missing.size))
                        if (pending.size >= EMBEDDING_BATCH_SIZE) {
                            dao.saveImageEmbeddings(pending.toList())
                            pending.clear()
                        }
                    }
                    if (pending.isNotEmpty()) dao.saveImageEmbeddings(pending)
                }
            }
        }
    }

    suspend fun searchGallery(
        query: String,
        dao: ImageLearnDao,
        images: List<ImageAssetWithLabels>,
        onProgress: (IndexProgress) -> Unit = {}
    ): List<ImageSearchMatch> = withContext(Dispatchers.IO) {
        require(query.isNotBlank()) { "Enter something to search for." }
        indexMissingImages(dao, images, onProgress)
        val queryVector = encodeText(query.trim())
        val imagesById = images.associateBy { it.image.id }
        val bestMatches = java.util.PriorityQueue<ImageSearchMatch>(
            MAX_SEARCH_RESULTS,
            compareBy { it.similarityPercent }
        )
        var afterImageId = ""
        while (true) {
            val page = dao.getImageEmbeddingsPage(afterImageId, SEARCH_PAGE_SIZE)
            if (page.isEmpty()) break
            for (cached in page) {
                afterImageId = cached.imageId
                val item = imagesById[cached.imageId] ?: continue
                if (cached.sourceSha256 != item.image.sha256 || cached.modelRevision != revision) continue
                val vector = cached.vector.toFloatArray(cached.dimensions)
                val match = ImageSearchMatch(
                    item,
                    (cosine(queryVector, vector).coerceIn(-1f, 1f).plus(1f) * 50f).toInt()
                )
                if (bestMatches.size < MAX_SEARCH_RESULTS) {
                    bestMatches.add(match)
                } else if (match.similarityPercent > bestMatches.peek().similarityPercent) {
                    bestMatches.poll()
                    bestMatches.add(match)
                }
            }
            if (page.size < SEARCH_PAGE_SIZE) break
        }
        bestMatches.sortedByDescending { it.similarityPercent }
    }

    /**
     * Evaluates the frozen MobileCLIP2 text/image similarity baseline.
     * Thresholds are selected only from explicitly annotated VALIDATION pairs;
     * the reported metrics use only explicitly annotated TEST pairs.
     * Unmarked image/concept pairs are deliberately excluded.
     */
    suspend fun evaluateConcepts(
        dao: ImageLearnDao,
        images: List<ImageAssetWithLabels>,
        concepts: List<Concept>,
        feedback: List<ConceptFeedback>,
        onProgress: (IndexProgress) -> Unit = {}
    ): List<ConceptEvaluationResult> = withContext(Dispatchers.IO) {
        if (concepts.isEmpty()) return@withContext emptyList()

        val feedbackByConcept = feedback.groupBy { it.conceptId }
        val annotationsByConcept = concepts.associate { concept ->
            val annotations = LinkedHashMap<String, Boolean>()
            feedbackByConcept[concept.id].orEmpty().forEach { annotation ->
                annotations[annotation.imageId] = annotation.isPositive
            }
            // Older confirmed labels predate explicit feedback. Preserve them as positives.
            images.forEach { item ->
                if (item.labels.any { it.id == concept.id } && !annotations.containsKey(item.image.id)) {
                    annotations[item.image.id] = true
                }
            }
            concept.id to annotations
        }

        val allImagesById = images.associateBy { it.image.id }
        val annotatedImageIds = annotationsByConcept.values.flatMap { it.keys }.toSet()
        val annotatedImages = images.filter {
            it.image.id in annotatedImageIds && it.image.datasetSplit in setOf("VALIDATION", "TEST")
        }
        if (annotatedImages.isEmpty()) {
            return@withContext concepts.map { concept ->
                ConceptEvaluationResult(
                    concept.name, 0, 0, 0, 0, null,
                    message = "No annotated Validation or Test examples yet."
                )
            }
        }

        indexMissingImages(dao, annotatedImages, onProgress)
        val vectorsByImageId = HashMap<String, FloatArray>(annotatedImages.size)
        annotatedImages.forEach { item ->
            val embedding = dao.getImageEmbedding(item.image.id) ?: return@forEach
            if (embedding.sourceSha256 == item.image.sha256 && embedding.modelRevision == revision) {
                vectorsByImageId[item.image.id] = embedding.vector.toFloatArray(embedding.dimensions)
            }
        }

        concepts.map { concept ->
            val annotated = annotationsByConcept[concept.id].orEmpty()
            val samples = annotated.mapNotNull { (imageId, isPositive) ->
                val item = allImagesById[imageId] ?: return@mapNotNull null
                if (item.image.datasetSplit !in setOf("VALIDATION", "TEST")) return@mapNotNull null
                val vector = vectorsByImageId[imageId] ?: return@mapNotNull null
                EvaluationSample(item.image.datasetSplit, isPositive, vector)
            }
            val validation = samples.filter { it.split == "VALIDATION" }
            val test = samples.filter { it.split == "TEST" }
            val validationPositive = validation.count { it.isPositive }
            val validationNegative = validation.size - validationPositive
            val testPositive = test.count { it.isPositive }
            val testNegative = test.size - testPositive

            if (validationPositive == 0 || validationNegative == 0 || testPositive == 0 || testNegative == 0) {
                return@map ConceptEvaluationResult(
                    concept = concept.name,
                    validationPositive = validationPositive,
                    validationNegative = validationNegative,
                    testPositive = testPositive,
                    testNegative = testNegative,
                    threshold = null,
                    message = "Add explicit Present and Not present examples to both Validation and Test."
                )
            }

            val textVector = encodeText(concept.name)
            val validationScores = validation.map { cosine(textVector, it.vector) to it.isPositive }
            val testScores = test.map { cosine(textVector, it.vector) to it.isPositive }
            val (threshold, _) = chooseEvaluationThreshold(validationScores)
            val metrics = calculateConfusion(testScores, threshold)

            ConceptEvaluationResult(
                concept = concept.name,
                validationPositive = validationPositive,
                validationNegative = validationNegative,
                testPositive = testPositive,
                testNegative = testNegative,
                threshold = threshold,
                truePositive = metrics.truePositive,
                falsePositive = metrics.falsePositive,
                falseNegative = metrics.falseNegative,
                trueNegative = metrics.trueNegative,
                precision = metrics.precision,
                recall = metrics.recall,
                f1 = metrics.f1
            )
        }
    }

    private data class EvaluationSample(
        val split: String,
        val isPositive: Boolean,
        val vector: FloatArray
    )

    private data class ConfusionMetrics(
        val truePositive: Int,
        val falsePositive: Int,
        val falseNegative: Int,
        val trueNegative: Int
    ) {
        val precision: Float = if (truePositive + falsePositive == 0) 0f
            else truePositive.toFloat() / (truePositive + falsePositive)
        val recall: Float = if (truePositive + falseNegative == 0) 0f
            else truePositive.toFloat() / (truePositive + falseNegative)
        val f1: Float = if (precision + recall == 0f) 0f
            else 2f * precision * recall / (precision + recall)
    }

    private fun calculateConfusion(scores: List<Pair<Float, Boolean>>, threshold: Float): ConfusionMetrics {
        var tp = 0
        var fp = 0
        var fn = 0
        var tn = 0
        scores.forEach { (score, actual) ->
            val predicted = score >= threshold
            when {
                predicted && actual -> tp++
                predicted && !actual -> fp++
                !predicted && actual -> fn++
                else -> tn++
            }
        }
        return ConfusionMetrics(tp, fp, fn, tn)
    }

    private fun chooseEvaluationThreshold(scores: List<Pair<Float, Boolean>>): Pair<Float, ConfusionMetrics> {
        val sorted = scores.map { it.first }.distinct().sorted()
        val candidates = ArrayList<Float>(sorted.size + 1)
        candidates += sorted.first() - 0.0001f
        sorted.zipWithNext().forEach { (lower, upper) -> candidates += (lower + upper) / 2f }
        candidates += sorted.last() + 0.0001f

        return candidates.distinct()
            .map { threshold -> threshold to calculateConfusion(scores, threshold) }
            .maxWithOrNull(
                compareBy<Pair<Float, ConfusionMetrics>> { it.second.f1 }
                    .thenBy { it.second.precision }
                    .thenBy { it.first }
            ) ?: error("Could not select a validation threshold.")
    }

    suspend fun recognise(uri: Uri, concepts: List<String>, fallbackUri: Uri? = null): List<ConceptMatch> = withContext(Dispatchers.IO) {
        val names = concepts.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        require(names.isNotEmpty()) { "Create at least one concept before recognition." }
        ensureModelFiles()
        val bitmap = try {
            decodeBitmap(uri)
        } catch (_: Exception) {
            null
        } ?: fallbackUri?.let { fallback ->
            try { decodeBitmap(fallback) } catch (_: Exception) { null }
        } ?: error("The selected image and its cached preview could not be opened.")
        try {
            val imageVector = encodeImage(bitmap)
            val vectors = encodeTexts(names)
            names.mapIndexed { index, name -> ConceptMatch(name, cosine(imageVector, vectors[index])) }
                .sortedByDescending { it.similarity }
        } finally { bitmap.recycle() }
    }

    private fun decodeBitmap(uri: Uri): Bitmap? {
        // Dataset previews are cached as local files, while Android's document picker
        // returns content:// URIs. Read each URI using the matching access mechanism.
        fun decode(options: BitmapFactory.Options): Bitmap? = when (uri.scheme) {
            "file" -> uri.path?.let { path ->
                File(path).inputStream().use { BitmapFactory.decodeStream(it, null, options) }
            }
            else -> app.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, options)
            }
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // BitmapFactory intentionally returns null during an inJustDecodeBounds pass.
        // The dimensions are the result; treating the null bitmap as a decode failure
        // rejects every valid image before the real bitmap decode can run.
        decode(bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
        return decode(options)
    }

    private fun encodeImage(bitmap: Bitmap): FloatArray {
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(preprocess(bitmap)), longArrayOf(1, 3, 256, 256))
        try {
            val result = visionSession.run(mapOf("pixel_values" to tensor))
            try { return firstVector(result[0].value) } finally { result.close() }
        } finally { tensor.close() }
    }

    private fun encodeText(text: String): FloatArray = synchronized(textEmbeddingCache) {
        textEmbeddingCache[text.lowercase()]?.copyOf() ?: encodeTexts(listOf(text)).single().also {
            textEmbeddingCache[text.lowercase()] = it.copyOf()
        }
    }

    private fun encodeTexts(texts: List<String>): List<FloatArray> {
        val tokenData = LongArray(texts.size * 77)
        texts.forEachIndexed { index, value ->
            tokenizer.encode("a photo of $value").copyInto(tokenData, index * 77, 0, 77)
        }
        val tensor = OnnxTensor.createTensor(env, LongBuffer.wrap(tokenData), longArrayOf(texts.size.toLong(), 77))
        try {
            val result = textSession.run(mapOf("input_ids" to tensor))
            try { return matrix(result[0].value) } finally { result.close() }
        } finally { tensor.close() }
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

    private fun ensureModelFiles() {
        synchronized(modelDir) {
            if (!modelDir.exists()) modelDir.mkdirs()
            downloadIfMissing("vision_model_fp16.onnx", "$baseUrl/onnx/vision_model_fp16.onnx")
            downloadIfMissing("text_model_int8.onnx", "$baseUrl/onnx/text_model_int8.onnx")
            downloadIfMissing("vocab.json", "$baseUrl/vocab.json")
            downloadIfMissing("merges.txt", "$baseUrl/merges.txt")
        }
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

    private fun cosine(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Image and text embedding dimensions differ." }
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

    private fun FloatArray.toByteArray(): ByteArray {
        val buffer = ByteBuffer.allocate(size * 4).order(ByteOrder.LITTLE_ENDIAN)
        forEach { buffer.putFloat(it) }
        return buffer.array()
    }

    private fun ByteArray.toFloatArray(count: Int): FloatArray {
        require(size == count * 4) { "Cached embedding is damaged." }
        val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(count) { buffer.float }
    }

    private companion object {
        const val INDEX_WORKERS = 2
        const val EMBEDDING_BATCH_SIZE = 16
        const val SEARCH_PAGE_SIZE = 256
        const val MAX_SEARCH_RESULTS = 50
    }
}

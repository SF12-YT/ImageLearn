package com.sf12.imagelearn.recognition

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.tasks.await

data class RecognitionSuggestion(
    val label: String,
    val confidence: Float
)

class ImageRecognitionRepository(context: Context) {
    private val appContext = context.applicationContext

    suspend fun recognise(uri: Uri): List<RecognitionSuggestion> {
        val image = InputImage.fromFilePath(appContext, uri)
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        return try {
            labeler.process(image).await()
                .sortedByDescending { it.confidence }
                .take(15)
                .map { RecognitionSuggestion(it.text, it.confidence.coerceIn(0f, 1f)) }
        } finally {
            labeler.close()
        }
    }
}

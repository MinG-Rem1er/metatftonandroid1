package com.ming.tftmeta.ocr

import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import java.util.concurrent.TimeUnit

/** ML Kit Latin-script recognizer (supports Vietnamese diacritics and English). */
object OcrEngine {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun recognize(bitmap: Bitmap, scale: Float = 1f): List<RecognizedText> = withContext(Dispatchers.Default) {
        val bmp = if (scale != 1f) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt(), true)
        } else bitmap
        try {
            runCatching {
                val image = InputImage.fromBitmap(bmp, 0)
                val result = Tasks.await(recognizer.process(image), 6, TimeUnit.SECONDS)
                result.textBlocks.flatMap { block ->
                    block.lines.mapNotNull { line ->
                        val text = line.text.trim()
                        val box = line.boundingBox ?: block.boundingBox
                        if (text.isEmpty() || box == null) null else RecognizedText(text, box)
                    }
                }
            }.getOrDefault(emptyList())
        } finally {
            if (scale != 1f) bmp.recycle()
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}

package com.ming.tftmeta.ocr

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** ML Kit Latin-script recognizer (supports Vietnamese diacritics and English). */
object OcrEngine {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /**
     * Recognizes [bitmap]. Large frames are downscaled to 1600px width for speed;
     * returned bounding boxes are always mapped back to the ORIGINAL coordinates.
     */
    suspend fun recognize(bitmap: Bitmap): List<RecognizedText> = withContext(Dispatchers.Default) {
        val factor = if (bitmap.width > 1600) 1600f / bitmap.width else 1f
        val bmp = if (factor != 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * factor).roundToInt(),
                (bitmap.height * factor).roundToInt(),
                true
            )
        } else bitmap
        try {
            runCatching {
                val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), 12, TimeUnit.SECONDS)
                result.textBlocks.flatMap { block ->
                    block.lines.mapNotNull { line ->
                        val text = line.text.trim()
                        val box = line.boundingBox ?: block.boundingBox
                        if (text.isEmpty() || box == null) null else {
                            val mapped = if (factor == 1f) box else Rect(
                                (box.left / factor).roundToInt(),
                                (box.top / factor).roundToInt(),
                                (box.right / factor).roundToInt(),
                                (box.bottom / factor).roundToInt()
                            )
                            RecognizedText(text, mapped)
                        }
                    }
                }
            }.getOrDefault(emptyList())
        } finally {
            if (bmp !== bitmap) bmp.recycle()
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}

package com.gormeasistani.perception.ocr

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PhotoTextResult(val text: String, val candidates: List<String>, val elapsedMs: Long)

/** Paketli model; ağ, canlı kamera ve transit verisine bağımlı değildir. */
class PhotoTextReader(private val context: Context) {
    suspend fun read(uri: Uri): PhotoTextResult = withContext(Dispatchers.IO) {
        val started = SystemClock.elapsedRealtime()
        val image = InputImage.fromFilePath(context, uri)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val text = suspendCancellableCoroutine<String> { continuation ->
            try {
                recognizer.process(image).addOnCompleteListener { task ->
                    recognizer.close()
                    if (continuation.isActive) {
                        if (task.isSuccessful) continuation.resume(task.result.text)
                        else continuation.resumeWithException(task.exception ?: IllegalStateException("OCR task failed"))
                    }
                }
            } catch (error: Exception) {
                recognizer.close()
                if (continuation.isActive) continuation.resumeWithException(error)
            }
        }
        PhotoTextResult(text, LineNumberCandidates.extract(text), SystemClock.elapsedRealtime() - started)
    }
}

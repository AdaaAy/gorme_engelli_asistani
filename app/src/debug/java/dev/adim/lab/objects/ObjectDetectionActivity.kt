package dev.adim.lab.objects

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.adim.core.objects.*
import dev.adim.lab.R
import kotlinx.coroutines.*
import kotlin.math.roundToInt

/** Semantik oturumdan bağımsız, yalnız Debug sürümünde fotoğraf deneyi. */
class ObjectDetectionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface { ObjectPhotoExperiment() } } }
    }
}

@Composable
private fun ObjectPhotoExperiment() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var frame by remember { mutableStateOf<ObjectFrame?>(null) }
    var result by remember { mutableStateOf<ObjectResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var sequence by remember { mutableLongStateOf(0) }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true
            failed = false
            bitmap = null
            frame = null
            result = null
            scope.launch {
                try {
                    val image = withContext(Dispatchers.IO) {
                        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            val scale = minOf(1.0, 1280.0 / maxOf(info.size.width, info.size.height))
                            decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1),
                                (info.size.height * scale).roundToInt().coerceAtLeast(1))
                        }
                    }
                    sequence++
                    val key = ObjectFrame(sequence, SystemClock.elapsedRealtimeNanos(), image.width, image.height)
                    bitmap = image
                    frame = key
                    result = withContext(Dispatchers.Default) {
                        V3ObjectDetector.open(context).use { it.detect(image, key) }
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed = true }
                catch (_: LinkageError) { failed = true }
                finally { busy = false }
            }
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.object_experiment_title), style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.object_experiment_explanation))
        Button(onClick = { choose.launch(arrayOf("image/*")) }, enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(R.string.object_choose_photo))
        }
        if (busy) Text(stringResource(R.string.object_processing))
        if (failed) Text(stringResource(R.string.object_model_error), color = MaterialTheme.colorScheme.error)
        val image = bitmap
        val key = frame
        if (image != null && key != null) {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                Image(image.asImageBitmap(), stringResource(R.string.object_selected_photo),
                    Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                ObjectOverlay(key, result, Modifier.fillMaxSize())
            }
        }
        result?.let { output ->
            Text(stringResource(R.string.object_result_count, output.detections.size))
            Text(stringResource(R.string.object_inference_time, output.inferenceNs / 1_000_000))
            for (obj in output.detections) {
                Text(stringResource(R.string.object_detection_label, stringResource(obj.label.labelResource()),
                    (obj.confidence * 100).toInt()))
            }
        }
        Text(stringResource(R.string.object_no_guidance))
    }
}

package com.gormeasistani.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gormeasistani.AppContainer
import com.gormeasistani.BuildConfig
import com.gormeasistani.R
import com.gormeasistani.perception.ocr.PhotoTextResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

/** Tek fotoğrafta aday çıkarma deneyi; hiçbir sonuç biniş teyidi değildir. */
@Composable
fun PhotoOcrScreen(container: AppContainer, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var sampleId by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<PhotoTextResult?>(null) }
    var expected by remember { mutableStateOf("") }
    var sampleName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var readFailed by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var rows by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var exportSnapshot by rememberSaveable { mutableStateOf("") }
    var exportState by remember { mutableStateOf<Int?>(null) }

    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-ndjson"),
    ) { destination ->
        if (destination != null) scope.launch {
            busy = true
            exportState = null
            val snapshot = exportSnapshot
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(destination, "wt"))
                        .bufferedWriter(Charsets.UTF_8).use { it.write(snapshot) }
                }
                exportState = R.string.ocr_export_success
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                exportState = R.string.ocr_export_failed
            } finally {
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { selected ->
        if (selected != null) {
            uri = selected
            sampleId = UUID.randomUUID().toString()
            result = null
            expected = ""
            sampleName = ""
            saved = false
            readFailed = false
            exportState = null
        }
    }
    LaunchedEffect(sampleId) {
        val image = uri ?: return@LaunchedEffect
        busy = true
        try {
            result = container.photoTextReader.read(image)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            readFailed = true
        } finally {
            busy = false
        }
    }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.ocr_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.ocr_explanation))
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.ocr_back))
            }
            Button(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
            ) { Text(stringResource(R.string.ocr_pick)) }
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                if (busy) Text(stringResource(R.string.ocr_busy))
                if (readFailed) Text(stringResource(R.string.ocr_failed))
                exportState?.let { Text(stringResource(it)) }
            }
            result?.let { current ->
                Text(stringResource(R.string.ocr_raw_text, current.text.ifBlank { stringResource(R.string.ocr_empty) }))
                Text(stringResource(R.string.ocr_candidates, current.candidates.joinToString().ifBlank { stringResource(R.string.ocr_empty) }))
                Text(stringResource(R.string.ocr_elapsed, current.elapsedMs))
                OutlinedTextField(
                    value = sampleName,
                    onValueChange = { sampleName = it.take(80) },
                    label = { Text(stringResource(R.string.ocr_sample_name)) },
                    enabled = !saved && !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = expected,
                    onValueChange = { if (it.length <= 4 && it.all { char -> char in '0'..'9' }) expected = it },
                    label = { Text(stringResource(R.string.ocr_expected)) },
                    supportingText = { Text(stringResource(R.string.ocr_expected_help)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = !saved && !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = expected.isNotEmpty() && sampleName.isNotBlank() && !saved && !busy &&
                        rows.none { JSONObject(it).getString("sample_name") == sampleName.trim() },
                    onClick = {
                        val outcome = when {
                            current.candidates.isEmpty() -> "NO_CANDIDATE"
                            current.candidates.size > 1 -> "AMBIGUOUS"
                            current.candidates.single() == expected -> "EXACT_MATCH"
                            else -> "MISMATCH"
                        }
                        val row = JSONObject().apply {
                            put("schema_version", 1)
                            put("sample_id", sampleId)
                            put("sample_name", sampleName.trim())
                            put("recorded_at_epoch_ms", System.currentTimeMillis())
                            put("source_commit", BuildConfig.SOURCE_COMMIT)
                            put("source_dirty", BuildConfig.SOURCE_DIRTY)
                            put("app_version", BuildConfig.VERSION_NAME)
                            put("device", android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL)
                            put("android_api", android.os.Build.VERSION.SDK_INT)
                            put("ocr_model", "mlkit-latin-bundled")
                            put("ocr_library_version", BuildConfig.OCR_LIBRARY_VERSION)
                            put("raw_text", current.text)
                            put("candidates", org.json.JSONArray(current.candidates))
                            put("expected_line", expected)
                            put("outcome", outcome)
                            put("photo_read_elapsed_ms", current.elapsedMs)
                        }.toString()
                        rows = ArrayList(rows).apply { add(row) }
                        saved = true
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(if (saved) R.string.ocr_saved else R.string.ocr_save)) }
            }
            val matches = rows.count { JSONObject(it).getString("outcome") == "EXACT_MATCH" }
            Text(stringResource(R.string.ocr_summary, rows.size, matches))
            Button(
                enabled = rows.isNotEmpty() && !busy,
                onClick = {
                    exportSnapshot = rows.joinToString("\n", postfix = "\n")
                    export.launch("eshot-ocr-${System.currentTimeMillis()}.jsonl")
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(stringResource(R.string.ocr_export)) }
            Text(stringResource(R.string.ocr_export_help))
        }
    }
}

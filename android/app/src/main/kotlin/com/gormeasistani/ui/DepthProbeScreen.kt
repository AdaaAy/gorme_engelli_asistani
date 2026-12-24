package com.gormeasistani.ui

import android.graphics.Bitmap
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.repeatOnLifecycle
import com.gormeasistani.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gormeasistani.R
import com.gormeasistani.perception.arcore.ArCoreDepthProbeView
import com.gormeasistani.perception.arcore.DepthProbeState

/**
 * ARCore derinlik testi: kamera görüntüsü, ortada bir artı işareti ve işaretin gösterdiği
 * noktanın ölçülen mesafesi. Şerit metreyle kıyaslama içindir (ADR 0001).
 */
@Composable
fun DepthProbeScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val probeView = remember { ArCoreDepthProbeView(context) }
    val state by probeView.state.collectAsStateWithLifecycle()
    var experiment by remember { mutableStateOf(false) }
    var measurement by remember { mutableStateOf<ObjectDepthMeasurement?>(null) }
    var experimentFailed by remember { mutableStateOf(false) }

    LaunchedEffect(experiment, lifecycleOwner, probeView) {
        measurement = null
        experimentFailed = false
        if (!experiment) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                flow {
                    container.createDetector(extended = true).use { detector ->
                        probeView.objectFrames.collect { frame ->
                            val bitmap = Bitmap.createBitmap(frame.colors, frame.width, frame.height, Bitmap.Config.ARGB_8888)
                            val detections = try {
                                detector.detectBitmap(bitmap, frame.capturedAtNs).detections.filter { it.confidence >= .35f }
                            } finally {
                                bitmap.recycle()
                            }
                            val items = detections.sortedByDescending { it.confidence }.take(4).map {
                                it.modelLabel to frame.distanceMeters(it.box)
                            }
                            emit(ObjectDepthMeasurement(
                                items,
                                (container.clock.nowNanos() - frame.capturedAtNs) / 1_000_000,
                            ))
                        }
                    }
                }.flowOn(Dispatchers.Default).collect { measurement = it }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                android.util.Log.e("GormeAsistani", "ARCore nesne deneyi", error)
                experimentFailed = true
            }
        }
    }

    BackHandler(onBack = onBack)

    // GLSurfaceView ve ARCore oturumu ekranın yaşam döngüsüne bağlanır.
    DisposableEffect(lifecycleOwner, probeView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> probeView.onResume()
                Lifecycle.Event.ON_PAUSE -> probeView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            probeView.release()
        }
    }

    val viewDescription = stringResource(R.string.depth_probe_view_description)

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    factory = { probeView },
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = viewDescription },
                )
                // Ölçülen nokta: görüntünün tam merkezi.
                Text(text = "+", style = MaterialTheme.typography.displayMedium)
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = describe(state), style = MaterialTheme.typography.headlineSmall)
                (state as? DepthProbeState.Running)?.let { running ->
                    Text(
                        text = stringResource(
                            R.string.depth_probe_valid_ratio,
                            (running.validRatio * PERCENT).toInt(),
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                Button(onClick = { experiment = !experiment }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(if (experiment) R.string.arcore_object_stop else R.string.arcore_object_start))
                }
                if (experiment) {
                    val measured = measurement
                    when {
                        experimentFailed -> Text(stringResource(R.string.arcore_object_error))
                        measured == null -> Text(stringResource(R.string.perception_depth_waiting))
                        else -> {
                            Text(stringResource(R.string.arcore_object_latency, measured.ms))
                            if (measured.items.isEmpty()) Text(stringResource(R.string.perception_detection_summary, 0))
                            for ((rawLabel, distance) in measured.items) {
                                val label = if (rawLabel == "chair") stringResource(R.string.perception_label_chair) else rawLabel
                                Text(if (distance == null) stringResource(R.string.arcore_object_unknown, label)
                                    else stringResource(R.string.arcore_object_distance, label, distance))
                            }
                        }
                    }
                }
                Button(
                    onClick = onBack,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp),
                ) {
                    Text(
                        text = stringResource(R.string.depth_probe_back_button),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun describe(state: DepthProbeState): String = when (state) {
    DepthProbeState.Starting -> stringResource(R.string.depth_probe_starting)
    is DepthProbeState.Running -> state.distance
        ?.let { stringResource(R.string.depth_probe_distance, it.value) }
        ?: stringResource(R.string.depth_probe_unmeasurable)
    is DepthProbeState.Failed -> stringResource(
        when (state.reason) {
            DepthProbeState.Failed.Reason.CAMERA_UNAVAILABLE -> R.string.depth_probe_error_camera
            DepthProbeState.Failed.Reason.DEPTH_NOT_SUPPORTED -> R.string.depth_probe_error_depth
            DepthProbeState.Failed.Reason.SESSION_FAILED -> R.string.depth_probe_error_session
        },
    )
}

private const val PERCENT = 100
private data class ObjectDepthMeasurement(val items: List<Pair<String, Double?>>, val ms: Long)

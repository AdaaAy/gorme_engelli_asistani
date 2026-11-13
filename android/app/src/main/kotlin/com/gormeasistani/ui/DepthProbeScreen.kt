package com.gormeasistani.ui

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
fun DepthProbeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val probeView = remember { ArCoreDepthProbeView(context) }
    val state by probeView.state.collectAsStateWithLifecycle()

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

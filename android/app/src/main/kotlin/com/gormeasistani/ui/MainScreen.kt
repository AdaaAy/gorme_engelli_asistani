package com.gormeasistani.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.gormeasistani.perception.pipeline.PerceptionPipeline.DepthStatus
import com.gormeasistani.AppContainer
import com.gormeasistani.BuildConfig
import com.gormeasistani.R
import com.gormeasistani.audio.SpeechPriority
import com.gormeasistani.audio.SpeechState
import com.gormeasistani.perception.camera.CameraSession
import com.gormeasistani.perception.depth.Availability
import com.gormeasistani.perception.arcore.ArCoreFrameSource
import com.gormeasistani.perception.arcore.ArCoreDepthProbeView
import com.gormeasistani.perception.arcore.DepthProbeState
import com.gormeasistani.core.safety.Guidance

@Composable
fun MainScreen(container: AppContainer) {
    var obstacleScreenOpen by rememberSaveable { mutableStateOf(false) }
    if (obstacleScreenOpen) {
        ObstacleWarningScreen(container, onStop = { obstacleScreenOpen = false })
        return
    }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding)
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            Button(
                onClick = { obstacleScreenOpen = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
            ) {
                Text(
                    text = stringResource(R.string.obstacle_warning_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
    }
}

@Composable
private fun ObstacleWarningScreen(container: AppContainer, onStop: () -> Unit) {
    BackHandler(onBack = onStop)
    val context = LocalContext.current
    var showPhotoOcr by rememberSaveable { mutableStateOf(false) }
    if (BuildConfig.DEBUG && showPhotoOcr) {
        BackHandler { showPhotoOcr = false }
        PhotoOcrScreen(container, onBack = { showPhotoOcr = false })
        return
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasCameraPermission = granted }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    val speechState by container.speech.state.collectAsStateWithLifecycle()
    var extendedDetector by rememberSaveable { mutableStateOf(true) }
    var depthComputationEnabled by rememberSaveable { mutableStateOf(BuildConfig.DEBUG) }

    // ARCore yalnızca bilgi amaçlı sorgulanır; desteklenmese de uygulama normal çalışır.
    // ARCore oturumu açmak kamera izni ister: izin verilmeden sorarsak SecurityException alırız.
    // Bu yüzden izin gelene kadar bekler (satırda "kontrol ediliyor" görünür), izin gelince sorar.
    var arCoreAvailability by remember { mutableStateOf<Availability?>(null) }
    LaunchedEffect(hasCameraPermission) {
        if (hasCameraPermission) {
            arCoreAvailability = container.arCoreDepth.availability()
        }
    }

    // ARCore ve CameraX aynı kamerayı paylaşamaz: test ekranı açıkken önizleme ekrandan kalkar
    // (CameraSession kamerayı bırakır), geri dönünce yeniden bağlanır.
    var showDepthProbe by remember { mutableStateOf(false) }
    if (showDepthProbe) {
        BackHandler { showDepthProbe = false }
        DepthProbeScreen(container, onBack = { showDepthProbe = false })
        return
    }

    var showTools by rememberSaveable { mutableStateOf(false) }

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
                if (hasCameraPermission) {
                    if (arCoreAvailability == null) {
                        Text(stringResource(R.string.perception_loading))
                    } else {
                        CameraPreview(
                            container, extendedDetector, depthComputationEnabled,
                            arCoreAvailability, showTools, Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    PermissionPrompt(
                        onRequest = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    )
                }
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.obstacle_warning_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Button(
                    onClick = onStop,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                ) {
                    Text(
                        text = stringResource(R.string.obstacle_warning_stop),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                if (BuildConfig.DEBUG) OutlinedButton(
                    onClick = { showTools = !showTools },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(stringResource(if (showTools) R.string.main_tools_hide else R.string.main_tools_show))
                }
                if (BuildConfig.DEBUG && showTools) {
                    Column(
                        modifier = Modifier.heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = when (val s = speechState) {
                                SpeechState.Initializing -> stringResource(R.string.tts_initializing)
                                SpeechState.Ready -> stringResource(R.string.tts_ready)
                                is SpeechState.Error -> s.message
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = when (val a = arCoreAvailability) {
                                null -> stringResource(R.string.arcore_checking)
                                Availability.Supported -> stringResource(R.string.arcore_supported)
                                is Availability.Unsupported -> stringResource(R.string.arcore_unsupported, a.reason)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )

                        val hello = stringResource(R.string.tts_hello)
                        if (BuildConfig.DEBUG) {
                            Button(
                                onClick = { showPhotoOcr = true },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) { Text(stringResource(R.string.ocr_open)) }
                        }
                        if (BuildConfig.DEBUG && hasCameraPermission) {
                            Button(
                                onClick = { depthComputationEnabled = !depthComputationEnabled },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(if (depthComputationEnabled) R.string.perception_depth_computation_on
                                    else R.string.perception_depth_computation_off))
                            }
                        }
                        if (BuildConfig.DEBUG && hasCameraPermission) {
                            Button(
                                onClick = { extendedDetector = !extendedDetector },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(if (extendedDetector) R.string.perception_model_extended
                                    else R.string.perception_model_baseline))
                            }
                        }
                        Button(
                            onClick = { container.speech.speak(hello, SpeechPriority.CRITICAL) },
                            enabled = speechState is SpeechState.Ready,
                            // Büyük dokunma alanı: hedefi görmeden bulmak kolay olsun.
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 72.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.tts_test_button),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }

                        // Test yalnızca ARCore derinliği destekleyen cihazda gösterilir.
                        if (arCoreAvailability == Availability.Supported) {
                            Button(
                                onClick = { showDepthProbe = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 72.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.depth_probe_open_button),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPreview(
    container: AppContainer,
    extendedDetector: Boolean,
    depthComputationEnabled: Boolean,
    arCoreAvailability: Availability?,
    showDiagnostics: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var arCoreFailed by remember(arCoreAvailability, depthComputationEnabled) { mutableStateOf(false) }
    val source = remember(arCoreAvailability, depthComputationEnabled, arCoreFailed) {
        container.createFrameSource(arCoreAvailability, depthComputationEnabled && !arCoreFailed)
    }
    val cameraSession = source as? CameraSession
    val arCoreSource = source as? ArCoreFrameSource
    val arCoreView = remember(arCoreSource) {
        arCoreSource?.let { ArCoreDepthProbeView(context, it, container.clock) }
    }
    val surfaceRequest = cameraSession?.surfaceRequest?.collectAsStateWithLifecycle()?.value
    var guidance by remember { mutableStateOf<Guidance?>(null) }
    val detections = remember { MutableStateFlow<List<DetectionRow>?>(null) }
    val depth = remember { MutableStateFlow<DepthStatus?>(null) }
    val detectionSummary by detections.collectAsStateWithLifecycle()
    val depthStatus by depth.collectAsStateWithLifecycle()

    // Ekrandan çıkınca bu coroutine iptal olur ve CameraSession kamerayı bırakır.
    LaunchedEffect(lifecycleOwner, cameraSession) {
        if (cameraSession == null) return@LaunchedEffect
        try {
            cameraSession.bind(context, lifecycleOwner)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            android.util.Log.e("GormeAsistani", "Kamera açılamadı", error)
        }
    }
    DisposableEffect(lifecycleOwner, arCoreView) {
        val view = arCoreView
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view?.onResume()
                Lifecycle.Event.ON_PAUSE -> view?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            view?.release()
        }
    }
    LaunchedEffect(arCoreView) {
        arCoreView?.state?.collect { if (it is DepthProbeState.Failed) arCoreFailed = true }
    }
    LaunchedEffect(lifecycleOwner, source, extendedDetector, depthComputationEnabled) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            guidance = null
            detections.value = null
            depth.value = null
            val tracker = DetectionListTracker()
            container.runPerception(
                source, extendedDetector,
                depthComputationEnabled = depthComputationEnabled,
                onDetection = { result -> tracker.update(result)?.let { detections.value = it } },
                onDepth = { depth.value = it },
            ) { guidance = it }
        }
    }

    val speechState by container.speech.state.collectAsStateWithLifecycle()
    val startedMessage = stringResource(R.string.obstacle_warning_started)
    var announcedStart by remember { mutableStateOf(false) }
    val canAnnounceStart = guidance is Guidance.Clear && speechState is SpeechState.Ready
    LaunchedEffect(canAnnounceStart) {
        if (canAnnounceStart && !announcedStart) {
            announcedStart = true
            container.speech.speak(startedMessage, SpeechPriority.NORMAL)
        }
    }

    val description = stringResource(R.string.camera_preview_description)
    Box(modifier) {
        arCoreView?.let { view ->
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize().semantics {
                contentDescription = description
            })
        }
        surfaceRequest?.let { request ->
            CameraXViewfinder(
                surfaceRequest = request,
                modifier = Modifier.fillMaxSize().semantics { contentDescription = description },
            )
        }
        val current = guidance
        val status = when (current) {
            null -> R.string.perception_loading
            is Guidance.Clear -> R.string.perception_active
            is Guidance.Warn -> R.string.perception_obstacle
            is Guidance.StopAndScan -> R.string.perception_stop
        }
        androidx.compose.material3.Surface(modifier = Modifier.align(Alignment.TopCenter)) {
            Column(Modifier.padding(8.dp)) {
                if (arCoreSource != null) Text(stringResource(R.string.perception_depth_source_arcore))
                if (arCoreFailed) Text(stringResource(R.string.perception_arcore_fallback))
                val messages = remember(context) {
                    com.gormeasistani.audio.guidance.ResourceGuidanceMessages(context)
                }
                Text(current?.let(messages::describe) ?: stringResource(status))
                if (showDiagnostics) {
                    surfaceRequest?.resolution?.let {
                        Text(stringResource(R.string.perception_preview_resolution, it.width, it.height))
                    }
                    detectionSummary?.let { detected ->
                        Text(stringResource(R.string.perception_detection_summary, detected.size))
                        if (detected.isNotEmpty()) {
                            LazyColumn(Modifier.heightIn(max = 96.dp)) {
                                items(detected, key = { it.id }) { item ->
                                    val label = when (item.label) {
                                        "chair" -> stringResource(R.string.perception_label_chair)
                                        "person" -> stringResource(R.string.perception_label_person)
                                        "bottle" -> stringResource(R.string.perception_label_bottle)
                                        else -> item.label
                                    }
                                    Text(stringResource(R.string.perception_detection_item, label,
                                        item.confidence))
                                }
                            }
                        }
                    }
                    val depthText = if (!depthComputationEnabled) R.string.perception_depth_disabled else when (depthStatus) {
                        null -> R.string.perception_depth_waiting
                        DepthStatus.FAILED -> R.string.perception_depth_failed
                        DepthStatus.STALE -> R.string.perception_depth_stale
                        DepthStatus.FRAME_CHANGED -> R.string.perception_depth_frame_changed
                        DepthStatus.NO_RELIABLE_DISTANCE -> R.string.perception_depth_unreliable
                        DepthStatus.ACCEPTED -> R.string.perception_depth_accepted
                    }
                    Text(stringResource(depthText))
                }
            }
        }
    }
}

@Composable
private fun PermissionPrompt(onRequest: () -> Unit) {
    Column(
        modifier = Modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.camera_permission_needed),
            style = MaterialTheme.typography.titleMedium,
        )
        Button(
            onClick = onRequest,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp),
        ) {
            Text(stringResource(R.string.grant_camera_permission))
        }
    }
}

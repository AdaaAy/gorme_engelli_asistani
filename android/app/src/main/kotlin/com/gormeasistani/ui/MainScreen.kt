package com.gormeasistani.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gormeasistani.AppContainer
import com.gormeasistani.R
import com.gormeasistani.audio.SpeechPriority
import com.gormeasistani.audio.SpeechState
import com.gormeasistani.perception.camera.CameraSession
import com.gormeasistani.perception.depth.Availability

/**
 * İskelet ekranı: kamera önizlemesi + TTS testi + ARCore derinlik desteği bilgisi.
 * Compose'da UI, durumun (state) bir fonksiyonudur; React'teki function component gibi
 * düşünebilirsin. `remember` ≈ useState/useRef, `LaunchedEffect` ≈ useEffect.
 */
@Composable
fun MainScreen(container: AppContainer) {
    val context = LocalContext.current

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
        DepthProbeScreen(onBack = { showDepthProbe = false })
        return
    }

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
                    CameraPreview(container, Modifier.fillMaxSize())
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

@Composable
private fun CameraPreview(container: AppContainer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraSession = remember { CameraSession(container.clock) }
    val surfaceRequest by cameraSession.surfaceRequest.collectAsStateWithLifecycle()

    // Ekrandan çıkınca bu coroutine iptal olur ve CameraSession kamerayı bırakır.
    LaunchedEffect(lifecycleOwner) {
        cameraSession.bind(context, lifecycleOwner)
    }

    val description = stringResource(R.string.camera_preview_description)
    surfaceRequest?.let { request ->
        CameraXViewfinder(
            surfaceRequest = request,
            modifier = modifier.semantics { contentDescription = description },
        )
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

package com.gormeasistani.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.gormeasistani.AppContainer
import com.gormeasistani.R
import com.gormeasistani.audio.SpeechPriority
import com.gormeasistani.transit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

/** Diyalog kamera bileşenini kaldırmaz; engel uyarısı akışı bağımsız çalışmaya devam eder. */
@Composable
fun TransitTrackingDialog(container: AppContainer, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val routeResult = remember { runCatching { container.transitRoute } }
    val route = routeResult.getOrNull()
    var boarding by remember { mutableIntStateOf(0) }
    var target by remember { mutableIntStateOf((route?.stops?.lastIndex ?: 1)) }
    var tracker by remember { mutableStateOf<StopTracker?>(null) }
    var state by remember { mutableStateOf<StopTrackingState?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true && route != null) {
            permissionDenied = false
            tracker = StopTracker(route, boarding, target)
        } else permissionDenied = true
    }
    LaunchedEffect(tracker, lifecycle) {
        val current = tracker ?: return@LaunchedEffect
        var lastSpokenKey: String? = null
        fun publish(next: StopTrackingState) {
            state = next
            // Bekleyen yolculuk metni kritik algı uyarısının arkasına tekrar tekrar eklenmez.
            val key = if (next.phase == TrackingPhase.PAUSED) "PAUSED" else "${next.phase}:${next.lastConfirmedIndex}"
            if (key != lastSpokenKey && !container.speech.isSpeaking) {
                val text = transitStateText(context, next, route!!)
                if (container.speech.speak(text, SpeechPriority.NORMAL)) lastSpokenKey = key
            }
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            publish(current.unavailable())
            try {
                launch {
                    container.transitLocation.events().collect { event ->
                        publish(when (event) {
                            is TransitLocationEvent.Fix -> current.update(event.value, container.transitClock.nowNanos())
                            TransitLocationEvent.Unavailable -> current.unavailable()
                        })
                    }
                }
                launch {
                    while (true) {
                        delay(1_000)
                        publish(current.state(container.transitClock.nowNanos()))
                    }
                }
                awaitCancellation()
            } finally { state = current.unavailable() }
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.transit_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.transit_experimental))
                if (route == null) Text(stringResource(R.string.transit_data_error)) else {
                    Text(stringResource(R.string.transit_source, route.retrievedOn))
                    StopSelector(stringResource(R.string.transit_boarding), route, boarding, tracker == null) { boarding = it }
                    StopSelector(stringResource(R.string.transit_target), route, target, tracker == null) { target = it }
                    if (permissionDenied) Text(stringResource(R.string.transit_permission_denied))
                    state?.let { Text(transitStateText(context, it, route), style = MaterialTheme.typography.bodyLarge) }
                    if (tracker == null) {
                        Button(onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                                permissionDenied = false
                                tracker = StopTracker(route, boarding, target)
                            } else permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        }, enabled = target > boarding, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.transit_start))
                        }
                        if (target <= boarding) Text(stringResource(R.string.transit_invalid_selection))
                    } else {
                        Button(onClick = { tracker = null; state = null }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.transit_stop))
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.transit_close))
                }
            }
        }
    }
}

@Composable
private fun StopSelector(label: String, route: TransitRoute, selected: Int, enabled: Boolean, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("$label: ${route.stops[selected].name} (${route.stops[selected].id.value})")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            route.stops.forEachIndexed { i, stop ->
                DropdownMenuItem(text = { Text("${stop.name} (${stop.id.value})") },
                    onClick = { expanded = false; onSelect(i) }, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
    }
}

private fun transitStateText(context: android.content.Context, state: StopTrackingState, route: TransitRoute): String {
    val target = route.stops[state.targetIndex].name
    return when (state.phase) {
        TrackingPhase.PAUSED -> context.getString(when (state.problem) {
            TrackingProblem.MISSED_STOP, TrackingProblem.IMPLAUSIBLE_JUMP -> R.string.transit_restart_required
            TrackingProblem.OFF_ROUTE -> R.string.transit_off_route
            TrackingProblem.AMBIGUOUS_STOP -> R.string.transit_ambiguous
            else -> R.string.transit_location_uncertain
        })
        TrackingPhase.WAITING_FOR_BOARDING -> context.getString(R.string.transit_waiting_boarding)
        TrackingPhase.TRACKING -> context.getString(R.string.transit_progress, route.stops[state.lastConfirmedIndex!!].name, state.remainingStops!!)
        TrackingPhase.PREPARE_TO_ALIGHT -> context.getString(R.string.transit_prepare, target)
        TrackingPhase.AT_TARGET -> context.getString(R.string.transit_at_target, target)
    }
}

package dev.adim.lab.route

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.adim.core.*
import dev.adim.lab.*
import dev.adim.lab.R
import dev.adim.lab.model.now
import kotlinx.coroutines.delay

internal enum class BoardingState { LOCATING, NO_FIX, FAR, NEAR }

/** Yeni konum ancak biniş iznini değiştiriyorsa ekranı günceller.
 * Onay anında en son ölçümün hâlâ geçerli olması gerekir. */
internal class BoardingWatch(private val trip:Trip) {
    var state by mutableStateOf(if(trip.demo) BoardingState.NEAR else BoardingState.LOCATING)
        private set
    var late by mutableStateOf(false)
        private set
    var manual by mutableStateOf(false)
        private set
    fun confirmStation() { if(state==BoardingState.NO_FIX && trip.vehicle!=null) manual=true }
    private var last:Fix?=null
    private var started=0L
    fun reset(t:Long) {
        started=t; last=null; manual=false
        state=if(trip.demo) BoardingState.NEAR else BoardingState.LOCATING
    }
    fun point(t:Long)=last?.takeIf { it.usable(t) }?.point
    fun update(f:Fix?,t:Long) {
        last=f
        val p=point(t)
        if(p!=null) manual=false
        state=when {
            trip.demo -> BoardingState.NEAR
            p==null && t-started<4_000_000_000L -> BoardingState.LOCATING
            p==null -> BoardingState.NO_FIX
            trip.vehicle!=null -> if(trip.canConfirmBoard(p,false)) BoardingState.NEAR else BoardingState.FAR
            p.distance(requireNotNull(trip.ride).start.point)<=85 -> BoardingState.NEAR
            else -> BoardingState.FAR
        }
    }
    fun check(t:Long) {
        update(last,t)
        val departure=trip.vehicle?.departure ?: trip.ride?.departure ?: return
        late=java.time.Instant.now().epochSecond>departure
    }
    val enabled get()=state==BoardingState.NEAR || state==BoardingState.NO_FIX &&
        trip.vehicle!=null && (trip.stationConfirmed || manual)
    fun verify(t:Long):Boolean { check(t); return enabled }
}

@Composable internal fun rememberBoarding(trip:Trip):BoardingWatch {
    val ctx=LocalContext.current
    val watch=remember(trip) { BoardingWatch(trip) }
    var active by remember(trip) { mutableStateOf(false) }
    if(!trip.demo) {
        LifecycleStartEffect(trip) {
            watch.reset(now())
            val source=Gps(ctx) { watch.update(it,now()) }
            source.start(ctx)
            active=true
            onStopOrDispose { active=false; source.close(); watch.reset(now()) }
        }
        LaunchedEffect(active) {
            while(active) { watch.check(now()); delay(750) }
        }
    }
    return watch
}

@Composable internal fun BoardAction(trip:Trip,prefs:Preferences,watch:BoardingWatch,question:String,
    confirm:Boolean,setConfirm:(Boolean)->Unit,change:(Trip)->Unit,replan:(Geo)->Unit) {
    val ctx=LocalContext.current
    var warning by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    val available=watch.enabled && !starting
    Zone(stringResource(if(trip.vehicle!=null) R.string.g_boarded else R.string.bus_boarded),
        filled=available,enabled=available) {
        if(watch.verify(now())) setConfirm(true)
    }
    if(!trip.demo) {
        if(warning) Body(stringResource(R.string.bus_track_error),color=tactile)
        when(watch.state) {
            BoardingState.LOCATING -> Body(stringResource(R.string.boarding_locating))
            BoardingState.FAR -> Body(stringResource(if(trip.stationConfirmed) R.string.g_far_transfer else R.string.bus_board_gps),color=tactile)
            BoardingState.NO_FIX -> {
                Body(stringResource(R.string.g_no_fix))
                if(trip.vehicle!=null && !trip.stationConfirmed && !watch.manual)
                    Zone(stringResource(R.string.g_manual),min=72.dp) { watch.confirmStation() }
            }
            BoardingState.NEAR -> Body(stringResource(if(trip.stationConfirmed) R.string.g_checked else R.string.boarding_near))
        }
        if(watch.late) Body(stringResource(R.string.bus_late),color=tactile)
        Zone(stringResource(R.string.bus_retry_plan),min=72.dp,
            enabled=watch.state==BoardingState.NEAR || watch.state==BoardingState.FAR) {
            watch.point(now())?.let(replan)
        }
    }
    fun begin() {
        val riding=trip.copy(leg=Leg.RIDE)
        if(trip.demo || RideService.begin(ctx,riding)) change(riding)
        else { warning=true; starting=false }
    }
    val notify=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    if(confirm) ConfirmTravel(question,prefs,available,{setConfirm(false)}) {
        if(!starting && watch.verify(now())) {
            starting=true
            setConfirm(false)
            if(!trip.demo && Build.VERSION.SDK_INT>=33 &&
                ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                notify.launch(Manifest.permission.POST_NOTIFICATIONS)
            else begin()
        }
    }
}

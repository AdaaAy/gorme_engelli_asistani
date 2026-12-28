package dev.adim.lab.route

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.adim.core.*
import dev.adim.lab.*
import dev.adim.lab.R
import dev.adim.lab.model.now
import java.time.Instant
import kotlinx.coroutines.*
import kotlin.math.roundToInt

@Composable internal fun JourneyScreen(trip:Trip,prefs:Preferences,ar:ArStatus,error:String?,
                                       change:(Trip)->Unit,finish:()->Unit,auto:Boolean,started:()->Unit,launchWalk:(FootRoute)->Unit) {
    val ctx=LocalContext.current
    var replan by remember(trip) { mutableStateOf<Geo?>(null) }
    val from=replan
    if(from!=null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            BusOffer(from,trip.target,null,prefs.copy(routing=trip.replanWith(prefs.routing)),{replan=null},change,replan=true)
        }
        return
    }
    var cancel by remember { mutableStateOf(false) }
    BackHandler { cancel=true }
    if(cancel) AlertDialog(onDismissRequest={cancel=false},title={ Text(stringResource(R.string.bus_end_question)) },
        confirmButton={ TextButton(onClick={ RideService.end(ctx); finish() }) { Text(stringResource(R.string.bus_end)) } },
        dismissButton={ TextButton(onClick={cancel=false}) { Text(stringResource(R.string.bus_continue)) } })
    key(trip) {
        val r=trip.ride
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if(trip.demo) Text(stringResource(R.string.bus_simulation),color=tactile)
            Text(trip.target.title,style=MaterialTheme.typography.titleLarge)
            if(error!=null) Body(error,color=MaterialTheme.colorScheme.error)
            val vehicle=trip.vehicle
            if(trip.network!=null || trip.path?.google==true) {
                if(vehicle!=null && trip.leg!=Leg.LAST_WALK) Body(vehicle.title(),color=tactile)
                if(trip.index>0 && trip.leg==Leg.TO_STOP) Body(stringResource(R.string.g_change))
                GoogleCredit()
            }
            if(r!=null && trip.leg!=Leg.LAST_WALK) {
                Body(stringResource(R.string.bus_line,r.line,r.direction),color=tactile)
                if(trip.index>0) Body(stringResource(R.string.bus_change))
            }
            when(trip.leg) {
                Leg.TO_STOP,Leg.LAST_WALK,Leg.GPS_WALK -> WalkLeg(trip,ar,prefs,auto,started,launchWalk,change,finish) { replan=it }
                Leg.WAIT -> if(vehicle!=null) VehicleWait(trip,prefs,change) { replan=it }
                    else Waiting(trip,prefs,change) { replan=it }
                Leg.RIDE -> if(vehicle!=null) VehicleRide(trip,prefs,change) else OnBus(trip,prefs,change)
            }
            Line()
            Zone(stringResource(R.string.bus_end),min=72.dp) { cancel=true }
        }
    }
}

@Composable private fun WalkLeg(trip:Trip,ar:ArStatus,prefs:Preferences,auto:Boolean,started:()->Unit,launchWalk:(FootRoute)->Unit,
                                change:(Trip)->Unit,finish:()->Unit,replan:(Geo)->Unit) {
    val ctx=LocalContext.current
    val stop=trip.leg==Leg.TO_STOP
    val ride=trip.ride
    val vehicle=trip.vehicle
    val google=trip.network!=null || trip.path?.google==true
    val label=if(stop) vehicle?.board?.name ?: stringResource(R.string.bus_stop_label,ride!!.start.name,ride.start.code) else trip.target.title
    val heading=stringResource(when {
        trip.checkBoard || trip.checkExit -> R.string.g_transfer_stop
        stop -> R.string.bus_to_stop
        else -> R.string.bus_to_target
    },label)
    BigTitle(heading)
    if(stop && vehicle!=null) Body(vehicle.description(ctx))
    if(stop && ride!=null) {
        Body(stringResource(R.string.bus_board_note,ride.time(ride.departure),ride.end.name))
        if(!trip.demo && Instant.now().epochSecond>ride.departure) Body(stringResource(R.string.bus_late),color=tactile)
    }
    var fix by remember { mutableStateOf<Fix?>(null) }
    var tick by remember { mutableLongStateOf(now()) }
    var path by remember { mutableStateOf(trip.path) }
    var refresh by remember { mutableIntStateOf(0) }
    var failedNotice by remember { mutableStateOf<Int?>(null) }
    var manual by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(trip.leg==Leg.GPS_WALK) }
    var hint by remember { mutableStateOf(RouteHint(RouteState.FIX)) }
    var resumed by remember { mutableStateOf(false) }
    var gps by remember { mutableStateOf<Gps?>(null) }
    val destination=trip.destination
    val here=fix?.takeIf { it.usable(tick) }
    val distance=here?.point?.distance(destination)
    if(!trip.demo) {
        LifecycleStartEffect(path,active) {
            val source=Gps(ctx,path.takeIf { active }) { fix=it; tick=now() }
            gps=source
            source.start(ctx)
            resumed=true
            onStopOrDispose { source.close(); gps=null; resumed=false; fix=null }
        }
        LaunchedEffect(resumed,active) {
            if(resumed) {
                val voice=if(active && prefs.speech) Reader(ctx,prefs.rate) else null
                val turns=RouteVoice()
                try {
                    while(isActive) {
                        tick=now()
                        if(active) {
                            hint=gps?.hint(tick) ?: RouteHint(RouteState.FIX)
                            val text=turns.next(tick,hint,NearState.WATCH)
                            if(text!=null && voice?.say(text)==true) { turns.started(); turns.finished() }
                        }
                        delay(500)
                    }
                } finally { voice?.close() }
            }
        }
        LaunchedEffect(here!=null,resumed,problem,distance!=null && distance<25,refresh) {
            if((if(google) refresh>0 else path==null) && resumed && !problem && here!=null && distance!=null && distance>=25) {
                pending=true
                try {
                    delay(1600)
                    val start=fix?.takeIf { it.usable(now()) }?.point ?: return@LaunchedEffect
                    val replacement=withContext(Dispatchers.IO) {
                        if(google) RouteAccess.walk(start,destination,finalWalk=!stop && !active)
                        else FootService.fetch(start,destination,nearbyEndpoint=trip.leg==Leg.LAST_WALK)
                    }
                    if(google) {
                        // Commit only a complete replacement, retaining the original on error or cancellation.
                        refresh=0
                        change(trip.copy(path=replacement))
                    } else path=replacement
                } catch(e:CancellationException) { throw e }
                catch(e:RouteProblem) { failedNotice=e.notice; problem=true }
                catch(_:Exception) { problem=true }
                finally { pending=false }
            }
        }
        if(distance==null) Body(stringResource(R.string.gps_wait))
        else Body(stringResource(R.string.bus_distance,distance.roundToInt()))
        if(pending) LinearProgressIndicator(Modifier.fillMaxWidth())
        if(problem) Body(stringResource(failedNotice ?: R.string.bus_path_fail),
            Modifier.semantics { liveRegion=LiveRegionMode.Polite },color=tactile)
        val walk=path
        val gap=walk?.line?.last()?.distance(destination) ?: 0.0
        val stale=walk!=null && here!=null && here.point.distance(walk.line.first())>25
        val exitUnknown=trip.checkExit && !active && (here==null || stale)
        val note=when {
            trip.checkBoard -> stringResource(R.string.g_board_gap,label)
            gap>25 -> stringResource(R.string.bus_gap,gap.roundToInt())
            else -> null
        }
        if(exitUnknown) Body(stringResource(R.string.g_exit_gap),color=tactile)
        if(note!=null) Body(note,color=tactile)
        if(active) {
            Body(stringResource(R.string.bus_no_ar),color=tactile)
            Body(hint.turn?.takeIf { hint.state==RouteState.FOLLOW }?.prompt ?: hint.label)
            hint.remaining?.let { Body(stringResource(R.string.route_left,it)) }
        } else if(walk!=null && here!=null && here.point.distance(walk.line.first())<=25) {
            // Once for each walking leg, and never where the path or the boarding point still has to be checked.
            if(auto && !exitUnknown && !trip.checkBoard && note==null) LaunchedEffect(Unit) {
                started()
                if(ar!=ArStatus.CAMERA) launchWalk(walk) else active=true
            }
            Body(stringResource(R.string.route_summary,if(note!=null) stringResource(R.string.bus_map_end) else label,walk.length.roundToInt()))
            if(ar!=ArStatus.CAMERA) Zone(stringResource(R.string.bus_ar_walk),note=stringResource(R.string.bus_ar_return),
                filled=true) { launchWalk(walk) }
            Zone(stringResource(R.string.bus_gps_walk),note=stringResource(R.string.bus_no_ar),
                filled=ar==ArStatus.CAMERA) { active=true }
        }
        if(google && !active && !exitUnknown && !trip.checkBoard && (walk==null || stale))
            Body(stringResource(R.string.g_verify_path),color=tactile)
        if(!pending && (!google || (distance ?: 0.0)>=25) && (problem || walk!=null && (active || stale) || google && walk==null))
            Zone(stringResource(R.string.bus_new_path),min=70.dp) {
                if(google) refresh++ else { path=null; active=false }
                problem=false
                failedNotice=null
            }
        val departure=ride?.departure ?: vehicle?.departure
        val short=stop && walk!=null && departure!=null &&
            Instant.now().epochSecond+walk.length.toLong()+45>departure
        if(short) Body(stringResource(R.string.bus_time_gap),color=tactile)
        if((stop || trip.network!=null) && here!=null && !active)
            Zone(stringResource(R.string.bus_retry_plan),min=72.dp) { replan(here.point) }
        if(!active) Announce(when {
            problem -> stringResource(failedNotice ?: R.string.bus_path_fail)
            exitUnknown -> stringResource(R.string.g_exit_gap)
            trip.checkBoard -> stringResource(R.string.g_board_gap,label)
            google && (walk==null || stale) -> stringResource(R.string.g_verify_path)
            note!=null -> note
            short -> stringResource(R.string.bus_time_gap)
            else -> heading
        },prefs)
    } else Body(stringResource(R.string.bus_sim_walk))
    if(trip.checkBoard) {
        TransferCheck(label,prefs,trip.nearTransfer(here?.point)) { change(trip.atStop(confirmed=true)) }
        return
    }
    if(google && stop && distance==null) {
        Body(stringResource(R.string.g_no_fix))
        Zone(stringResource(R.string.g_manual),min=72.dp) { manual=true }
    }
    val close=trip.demo || distance!=null && distance<65 || google && distance==null && manual
    if(stop) {
        Zone(stringResource(R.string.bus_at_stop),enabled=close,filled=close,note=stringResource(R.string.bus_at_note)) {
            change(trip.atStop())
        }
        if(!close) Body(stringResource(R.string.bus_too_far))
    } else Zone(stringResource(R.string.bus_done),go=finish)
    if(!trip.demo && !google) Attribution()
}

@Composable private fun Waiting(trip:Trip,prefs:Preferences,change:(Trip)->Unit,replan:(Geo)->Unit) {
    val ctx=LocalContext.current
    val ride=requireNotNull(trip.ride)
    val resources=LocalResources.current
    val riding=trip.copy(leg=Leg.RIDE)
    var warning by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf<String?>(null) }
    var resumed by remember { mutableStateOf(false) }
    var cameraDenied by remember { mutableStateOf(false) }
    var scan by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var fix by remember { mutableStateOf<Fix?>(null) }
    var tick by remember { mutableLongStateOf(now()) }
    fun begin() {
        if(trip.demo || RideService.begin(ctx,riding)) change(riding) else warning=true
    }
    val notify=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { scan=it; cameraDenied=!it }
    BigTitle(stringResource(R.string.bus_wait,ride.start.name,ride.start.code))
    Body(stringResource(R.string.bus_board_note,ride.time(ride.departure),ride.end.name))
    if(!trip.demo) {
        LifecycleStartEffect(Unit) {
            val source=Gps(ctx) { fix=it }
            source.start(ctx)
            resumed=true
            onStopOrDispose { resumed=false; source.close(); fix=null }
        }
        LaunchedEffect(resumed) {
            if(resumed) while(isActive) { tick=now(); delay(1000) }
        }
        LaunchedEffect(resumed,scan) {
            if(resumed && !scan) while(isActive) {
                live=try {
                    val d=withContext(Dispatchers.IO) { BusData.approaching(ride) }
                    when {
                        d==null -> resources.getString(R.string.bus_no_live)
                        d<=250 -> resources.getString(R.string.bus_close,ride.line)
                        else -> resources.getString(R.string.bus_live,ride.line,d)
                    }
                } catch(e:CancellationException) { throw e }
                catch(_:Exception) { resources.getString(R.string.bus_offline) }
                delay(25000)
            }
        }
        if(!scan) {
            val text=live
            Body(text ?: stringResource(R.string.bus_checking),color=tactile)
            if(!confirm && resumed) {
                val waiting=stringResource(R.string.bus_wait_announce,ride.start.name,ride.line,ride.direction)
                Announce(if(text==resources.getString(R.string.bus_close,ride.line)) text else waiting,prefs)
            }
            if(cameraDenied) Body(stringResource(R.string.bus_permissions),color=tactile)
            Zone(stringResource(R.string.bus_scan),min=80.dp) { camera.launch(Manifest.permission.CAMERA) }
        } else BusScan(ride.line,prefs) { scan=false }
        if(Instant.now().epochSecond>ride.departure) Body(stringResource(R.string.bus_late),color=tactile)
    }
    Body(stringResource(R.string.bus_verify))
    if(warning) Body(stringResource(R.string.bus_track_error),color=tactile)
    val near=trip.demo || fix?.let { it.usable(tick) && it.point.distance(ride.start.point)<=85 }==true
    if(!near) Body(stringResource(R.string.bus_board_gps),color=tactile)
    if(!scan) Zone(stringResource(R.string.bus_boarded),filled=near,enabled=near) { confirm=true }
    if(!trip.demo && !scan) fix?.takeIf { it.usable(tick) }?.let { here ->
        Zone(stringResource(R.string.bus_retry_plan),min=72.dp) { replan(here.point) }
    }
    if(confirm) ConfirmTravel(stringResource(R.string.bus_board_confirm,ride.line,ride.direction),prefs,near,{ confirm=false }) {
        confirm=false
        if(!trip.demo && Build.VERSION.SDK_INT>=33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        else begin()
    }
}

@Composable internal fun ConfirmTravel(text:String,prefs:Preferences,allowed:Boolean,back:()->Unit,spoken:String=text,yes:()->Unit) {
    var done by remember { mutableStateOf(false) }
    val currentAllowed by rememberUpdatedState(allowed)
    val action by rememberUpdatedState(yes)
    if(!done && prefs.ask && prefs.speech && allowed)
        AskWalk(prefs.rate,{ done=true },spoken,back) { if(currentAllowed) action() }
    AlertDialog(onDismissRequest=back,text={ Text(text,Modifier.verticalScroll(rememberScrollState())) },confirmButton={
        TextButton(enabled=allowed,onClick=yes,modifier=Modifier.heightIn(min=52.dp)) { Text(stringResource(R.string.bus_confirm)) }
    },dismissButton={TextButton(onClick=back,modifier=Modifier.heightIn(min=52.dp)) { Text(stringResource(R.string.bus_cancel)) }})
}

@Composable private fun OnBus(trip:Trip,prefs:Preferences,change:(Trip)->Unit) {
    val ctx=LocalContext.current
    val ride=requireNotNull(trip.ride)
    var confirm by remember { mutableStateOf(false) }
    val real by RideService.progress.collectAsState()
    var sample by remember { mutableIntStateOf(0) }
    val progress=if(trip.demo) RideProgress(sample,when(ride.stops.lastIndex-sample) {
        0 -> RideStatus.NEAR_TARGET
        1 -> RideStatus.PREPARE
        else -> RideStatus.TRACKING
    }) else real
    BigTitle(stringResource(R.string.bus_alight,ride.end.name))
    if(progress==null) {
        Body(stringResource(R.string.bus_track_error),color=tactile)
        Zone(stringResource(R.string.bus_return_stop)) { change(trip.copy(leg=Leg.WAIT)) }
    } else {
        val text=rideMessage(ctx,ride,progress)
        Body(text,Modifier.semantics { liveRegion=LiveRegionMode.Polite },tactile)
        if(trip.demo) {
            if(!confirm) Announce(text,prefs)
            if(sample<ride.stops.lastIndex) Zone(stringResource(R.string.bus_next_sample),min=76.dp) {
                sample=if(sample==0) maxOf(1,ride.stops.lastIndex-3) else sample+1
            }
        }
        Body(stringResource(R.string.bus_ride_limits))
        Body(ride.stops.drop(progress.index+1).take(3).joinToString(" → ") { it.name })
    }
    Zone(stringResource(R.string.bus_left),min=96.dp) { confirm=true }
    if(confirm) ConfirmTravel(stringResource(R.string.bus_left_confirm,ride.end.name),prefs,true,{confirm=false}) {
        if(!trip.demo) RideService.end(ctx)
        change(trip.alighted())
    }
}

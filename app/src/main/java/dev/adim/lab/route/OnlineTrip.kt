package dev.adim.lab.route

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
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
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val clock=DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT).withZone(izmirZone)
private fun time(s:Long)=clock.format(Instant.ofEpochSecond(s))
internal fun VehicleLeg.title()=listOf(vehicle,line).filter { it.isNotBlank() }.joinToString(" ")
internal fun VehicleLeg.description(ctx:Context):String {
    val direction=direction.ifBlank { ctx.getString(R.string.g_unknown) }
    return ctx.getString(R.string.g_board_line,title(),direction,board.name,time(departure),exit.name,time(arrival))+
        (count?.let { ctx.getString(R.string.g_count,it) } ?: "")
}

@Composable internal fun OnlineOptions(routes:List<TransitRoute>,target:Destination,prefs:Preferences,choose:(Trip)->Unit) {
    val ctx=LocalContext.current
    val resources=LocalResources.current
    // The first option is asked about at once. The spoken form is short; the full one stays on screen.
    var confirm by remember(routes) { mutableStateOf(routes.firstOrNull().takeIf { prefs.ask && prefs.speech }) }
    GoogleCredit()
    Body(stringResource(R.string.g_estimates),Modifier.padding(horizontal=22.dp,vertical=8.dp))
    for((i,route) in routes.withIndex()) {
        val label=route.vehicles.joinToString(" → ") { it.title() }
        val summary=buildList {
            for((j,v) in route.vehicles.withIndex()) {
                val walk=v.approach
                if(route.exitGap(j)) add(resources.getString(R.string.g_exit_gap))
                if(walk!=null) add(resources.getString(if(j==0) R.string.g_first_walk else R.string.g_transfer,walk.length.roundToInt()))
                else if(j>0) add(resources.getString(R.string.g_nearby))
                if(walk?.partial==true) add(resources.getString(R.string.g_board_gap,v.board.name))
                add(v.description(ctx))
            }
            route.lastWalk?.let {
                add(resources.getString(R.string.g_last_walk,it.length.roundToInt()))
                if(it.partial) add(resources.getString(R.string.bus_gap,it.line.last().distance(target.point).roundToInt()))
            }
            addAll(route.warnings)
        }.joinToString("\n")
        val first=route.vehicles.first()
        val brief=resources.getString(R.string.g_brief,label,first.board.name,time(first.departure),
            first.approach?.length?.roundToInt() ?: 0)
        if(i==0 && confirm==null) {
            Announce(resources.getString(R.string.bus_best,brief),prefs)
            if(prefs.ask && prefs.speech) Zone(stringResource(R.string.bus_ask_voice),min=72.dp) { confirm=route }
        }
        Zone(label,note=summary,filled=i==0) { confirm=route }
        val ask=stringResource(R.string.bus_plan_question)
        if(confirm===route) ConfirmTravel(summary+" "+ask,prefs,true,{confirm=null},spoken=brief+" "+ask) {
            choose(Trip.start(target,route))
        }
        val agencies=route.vehicles.flatMap { it.agencies }.distinct().filter(String::isNotBlank)
        if(agencies.isNotEmpty()) Body(agencies.joinToString("\n"),Modifier.padding(horizontal=22.dp))
        Line()
    }
}

@Composable internal fun TransferCheck(station:String,prefs:Preferences,allowed:Boolean,onConfirmed:()->Unit) {
    var ask by remember(station) { mutableStateOf(false) }
    Zone(stringResource(R.string.g_check_board),enabled=allowed,note=stringResource(R.string.g_check_board_note),min=72.dp) { ask=true }
    if(!allowed) Body(stringResource(R.string.g_far_transfer),color=tactile)
    if(ask) ConfirmTravel(stringResource(R.string.g_check_board_question,station),prefs,allowed,{ask=false},yes=onConfirmed)
}

@Composable internal fun VehicleWait(trip:Trip,prefs:Preferences,change:(Trip)->Unit,replan:(Geo)->Unit) {
    val ctx=LocalContext.current
    val vehicle=requireNotNull(trip.vehicle)
    var fix by remember { mutableStateOf<Fix?>(null) }
    var tick by remember { mutableLongStateOf(now()) }
    var confirm by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    LifecycleStartEffect(Unit) {
        val source=Gps(ctx) { fix=it }
        source.start(ctx)
        onStopOrDispose { source.close(); fix=null }
    }
    LaunchedEffect(Unit) { while(true) { tick=now(); delay(750) } }
    val here=fix?.takeIf { it.usable(tick) }
    val info=vehicle.description(ctx)
    BigTitle(vehicle.board.name)
    Body(info)
    if(!confirm) Announce(info,prefs)
    Body(stringResource(R.string.g_check))
    if(Instant.now().epochSecond>vehicle.departure) Body(stringResource(R.string.bus_late),color=tactile)
    val allowed=trip.canConfirmBoard(here?.point,manual)
    if(trip.stationConfirmed) {
        Body(stringResource(if(allowed) R.string.g_checked else R.string.g_far_transfer),color=tactile)
    } else if(here==null) {
        Body(stringResource(R.string.g_no_fix))
        Zone(stringResource(R.string.g_manual),min=72.dp) { manual=true }
    } else if(!allowed) Body(stringResource(R.string.bus_board_gps),color=tactile)
    fun begin() {
        val riding=trip.copy(leg=Leg.RIDE)
        if(RideService.begin(ctx,riding)) change(riding) else warning=true
    }
    val notify=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    if(warning) Body(stringResource(R.string.bus_track_error),color=tactile)
    Zone(stringResource(R.string.g_boarded),filled=allowed,enabled=allowed) { confirm=true }
    if(here!=null) Zone(stringResource(R.string.bus_retry_plan),min=72.dp) { replan(here.point) }
    if(confirm) ConfirmTravel(stringResource(R.string.g_confirm,info),prefs,allowed,{confirm=false}) {
        confirm=false
        if(Build.VERSION.SDK_INT>=33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else begin()
    }
}

@Composable internal fun VehicleRide(trip:Trip,prefs:Preferences,change:(Trip)->Unit) {
    val ctx=LocalContext.current
    val v=requireNotNull(trip.vehicle)
    val status by RideService.progress.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    BigTitle(stringResource(R.string.bus_alight,v.exit.name))
    Body(vehicleMessage(ctx,v,status),Modifier.semantics { liveRegion=LiveRegionMode.Polite },tactile)
    Body(stringResource(R.string.g_limits))
    if(status==null) Zone(stringResource(R.string.bus_return_stop)) { change(trip.copy(leg=Leg.WAIT)) }
    Zone(stringResource(R.string.g_left),min=92.dp) { confirm=true }
    if(confirm) ConfirmTravel(stringResource(R.string.g_left_confirm,v.exit.name),prefs,true,{confirm=false}) {
        RideService.end(ctx)
        change(trip.alighted())
    }
}

internal fun vehicleMessage(ctx:Context,v:VehicleLeg,status:RideProgress?):String=when(status?.status) {
    null -> ctx.getString(R.string.bus_track_error)
    RideStatus.UNCERTAIN -> ctx.getString(R.string.ride_unsure)
    RideStatus.NEAR_TARGET -> ctx.getString(R.string.g_near,v.exit.name)
    RideStatus.PREPARE -> ctx.getString(R.string.g_prepare,v.exit.name)
    else -> ctx.getString(R.string.g_tracking,v.title(),v.exit.name,time(v.arrival))
}

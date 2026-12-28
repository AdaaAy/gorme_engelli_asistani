package dev.adim.lab.route

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.adim.core.*
import dev.adim.lab.*
import dev.adim.lab.R
import dev.adim.lab.model.now
import kotlinx.coroutines.*
import kotlin.math.roundToInt

internal enum class RouteStep { PERMISSION, ASK, PICK, READY }

/** One question per screen: where to, which one, start. GPX and the sketch stay in the developer tools. */
@Composable internal fun RouteSteps(leave:()->Unit,prefs:Preferences,ar:ArStatus,journey:(Trip)->Unit,start:(FootRoute,Boolean)->Unit) {
    val ctx=LocalContext.current
    val resources=LocalResources.current
    val scope=rememberCoroutineScope()
    val table=remember { BusData.available(ctx) }
    var allowed by remember { mutableStateOf(hasGpsPermission(ctx)) }
    var fix by remember { mutableStateOf<Fix?>(null) }
    var ticks by remember { mutableLongStateOf(now()) }
    var retry by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var stopsOnly by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Destination>>(emptyList()) }
    var target by remember { mutableStateOf<Destination?>(null) }
    var offer by remember { mutableStateOf(false) }
    var originPoint by remember { mutableStateOf<Geo?>(null) }
    var route by remember { mutableStateOf<FootRoute?>(null) }
    var fallback by remember { mutableStateOf<Int?>(null) }
    var reroute by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val failed=stringResource(R.string.route_failed); val none=stringResource(R.string.route_none)
    val denied=stringResource(R.string.gps_denied); val off=stringResource(R.string.gps_off); val prompt=stringResource(R.string.say_prompt); val noSpeech=stringResource(R.string.no_dictation)
    // By voice: where to, then "buraya mı?" for one result at a time, then the walk starts by itself.
    val voice=prefs.ask && prefs.speech
    var listened by remember { mutableStateOf(false) }
    var misses by remember { mutableIntStateOf(0) }
    var choice by remember { mutableIntStateOf(0) }
    var walking by remember { mutableStateOf(false) }
    val where=stringResource(R.string.ask_target)
    var question by remember { mutableStateOf(where) }
    fun work(block:suspend ()->Unit) {
        if(job!=null) return
        problem=null
        job=scope.launch {
            try { block() } catch(e:CancellationException) { throw e }
            catch(e:RouteProblem) { problem=resources.getString(e.notice) }
            catch(e:Exception) { problem=(e as? IllegalArgumentException ?: e as? IllegalStateException)?.message?.takeIf { it.length<100 } ?: failed }
            finally { job=null }
        }
    }
    fun search(text:String,local:Boolean=false) = work {
        val user=fix?.point
        val found=withContext(Dispatchers.IO) {
            if(local) BusData.places(ctx,text,user)
            else destinations(ctx,text)
        }
        if(found.isEmpty()) problem=none else { stopsOnly=local; choice=0; results=found }
    }
    fun choose(place:Destination) {
        val origin=fix?.takeIf { it.usable(now()) }
        if(origin!=null) work {
            fallback=null
            val found=try {
                val result=withContext(Dispatchers.IO) {
                    plan(prefs.routing,{RouteAccess.walk(origin.point,place.point)},
                        {FootService.fetch(origin.point,place.point)})
                }
                fallback=result.fallback
                result.result
            }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                if(!prefs.routing.transit || !offerTransit(origin.point.distance(place.point))) throw e
                fallback=(e as? RouteProblem)?.notice
                null
            }
            originPoint=origin.point
            target=place
            route=found
            offer=prefs.routing.transit && (found==null || offerTransit(found.length))
        }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed=hasGpsPermission(ctx)
        problem=if(allowed) null else denied
    }
    val dictation=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        if(answer.resultCode==Activity.RESULT_OK)
            answer.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query=it.take(180); search(query) }
    }
    if(allowed) {
        LifecycleStartEffect(retry) {
            val gps=Gps(ctx) { fix=it; ticks=now() }
            if(!gps.start(ctx)) problem=off
            onStopOrDispose { gps.close(); fix=null }
        }
        LaunchedEffect(Unit) { while(isActive) { ticks=now(); delay(500) } }
    }
    val here=fix?.takeIf { it.usable(ticks) }
    LaunchedEffect(job,problem) {
        val failure=problem
        if(voice && listened && job==null && failure!=null && results.isEmpty() && route==null && misses<2) {
            misses++
            question=failure+" "+where
            query=""
            problem=null
            listened=false
        }
    }
    fun begin(path:FootRoute) {
        if(ar==ArStatus.CAMERA) journey(Trip(requireNotNull(target),null,Leg.GPS_WALK,path=path)) else start(path,reroute)
    }
    if(offer) {
        BusOffer(requireNotNull(originPoint),requireNotNull(target),route,prefs,
            decline={ offer=false; if(route==null) target=null },choose=journey,walkFallback=fallback)
        return
    }
    val step=when { !allowed -> RouteStep.PERMISSION; route!=null -> RouteStep.READY; results.isNotEmpty() -> RouteStep.PICK; else -> RouteStep.ASK }
    BackHandler {
        problem=null
        if(job!=null) { job?.cancel(); job=null }
        else when(step) { RouteStep.READY -> { route=null; target=null; reroute=false }; RouteStep.PICK -> results=emptyList(); else -> leave() }
    }
    val pad=Modifier.padding(horizontal=24.dp)
    if(step==RouteStep.PERMISSION || step==RouteStep.ASK) {
        Body(stringResource(R.string.g_selected,stringResource(prefs.routing.title)),pad)
        if(prefs.routing.transit && table) BusDemo(prefs,journey)
    }
    Column(verticalArrangement=Arrangement.spacedBy(16.dp)) {
        BigTitle(stringResource(when(step) { RouteStep.PERMISSION -> R.string.route_permission; RouteStep.ASK -> R.string.route_where
            RouteStep.PICK -> R.string.route_which; RouteStep.READY -> R.string.route_ready }),pad)
        problem?.let { Body(it,pad.semantics { liveRegion=LiveRegionMode.Polite },MaterialTheme.colorScheme.error) }
        if(step!=RouteStep.PERMISSION && here==null) {
            Body(stringResource(R.string.gps_wait),pad.semantics { liveRegion=LiveRegionMode.Polite })
            if(problem!=null) { Line(); Zone(stringResource(R.string.gps_retry)) { problem=null; retry++ } }
        }
        if(job!=null) { Body(stringResource(R.string.route_searching),pad.semantics { liveRegion=LiveRegionMode.Polite }); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        when(step) {
            RouteStep.PERMISSION -> {
                Body(stringResource(R.string.gps_why),pad)
                Zone(stringResource(R.string.gps_allow),filled=true,min=170.dp) {
                    permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
            RouteStep.ASK -> {
                if(voice && !listened && query.isBlank() && job==null) AskPlace(prefs.rate,question) { text ->
                    listened=true
                    if(text!=null) { query=text.take(180); search(query) }
                }
                Zone(stringResource(R.string.say_target),filled=true,min=170.dp,enabled=job==null) {
                    runCatching { dictation.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"tr-TR").putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT,prompt)) }.onFailure { problem=noSpeech }
                }
                OutlinedTextField(query,{ query=it.take(180) },pad.fillMaxWidth(),enabled=job==null,singleLine=true,
                    textStyle=LocalTextStyle.current.copy(fontSize=22.sp),label={ Text(stringResource(R.string.type_target)) })
                if(query.isNotBlank()) { Line(); Zone(stringResource(R.string.find_target),enabled=job==null) { search(query) } }
                if(table && query.isNotBlank()) Zone(stringResource(R.string.bus_stops),enabled=job==null,min=84.dp) { search(query,true) }
                Body(stringResource(R.string.search_notice),pad)
            }
            RouteStep.PICK -> {
                if(stopsOnly) Body(stringResource(R.string.bus_stop_results),pad)
                Body(stringResource(if(prefs.routing.network) R.string.g_consent else R.string.pick_notice),pad)
                if(voice && here!=null && job==null && problem==null) results.getOrNull(choice)?.let { place ->
                    val name=place.title.split(",").take(3).joinToString(",")
                    key(choice,place) {
                        AskWalk(prefs.rate,{},stringResource(R.string.ask_here,name),decline={
                            if(choice<results.lastIndex) choice++ else { results=emptyList(); query=""; question=where; listened=false }
                        }) { choose(place) }
                    }
                } else if(prefs.speech && job==null) Announce(problem ?: results.joinToString(". ") { it.title },prefs)
                Column { for(place in results) {
                    Line()
                    Zone(place.title,enabled=here!=null && job==null) { choose(place) }
                } }
            }
            RouteStep.READY -> route?.let { path ->
                fallback?.let {
                    val notice=stringResource(R.string.g_walk_fallback,stringResource(it))
                    Body(notice,pad.semantics { liveRegion=LiveRegionMode.Polite })
                    Announce(notice,prefs)
                }
                val near=here!=null && here.point.distance(path.line.first())<=25
                val label=if(path.partial) stringResource(R.string.bus_map_end) else target?.title.orEmpty()
                Body(stringResource(R.string.route_summary,label,path.length.roundToInt()),pad)
                if(path.partial) {
                    val gap=path.line.last().distance(requireNotNull(target).point).roundToInt()
                    val warning=stringResource(R.string.bus_gap,gap)
                    Body(warning,pad.semantics { liveRegion=LiveRegionMode.Polite },color=tactile)
                    Announce(warning,prefs)
                }
                if(here!=null && !near) Body(stringResource(R.string.route_far),pad)
                // Like a car navigator: once the route starts where the user stands, no further tap is asked for.
                LaunchedEffect(near,path) {
                    if(near && !path.partial && !walking) { walking=true; begin(path) }
                }
                if(prefs.routing.transit && offerTransit(path.length))
                    Zone(stringResource(if(prefs.routing.network) R.string.g_options else R.string.bus_options),min=84.dp) { offer=true }
                if(ar==ArStatus.CAMERA) {
                    Zone(stringResource(R.string.bus_gps_walk),filled=near,enabled=near,note=stringResource(R.string.bus_no_ar)) {
                        journey(Trip(requireNotNull(target),null,Leg.GPS_WALK,path=path))
                    }
                } else Zone(stringResource(R.string.walk),filled=near,enabled=near,min=200.dp,note=stringResource(R.string.route_turns)) { start(path,reroute) }
                if(ar!=ArStatus.CAMERA && path.onlineTarget!=null) Switcher(stringResource(R.string.reroute),stringResource(R.string.reroute_note),reroute) { reroute=it }
            }
        }
        if(step!=RouteStep.PERMISSION && (!prefs.routing.network || route!=null)) Row(pad) { Attribution(route?.google==true) }
    }
}

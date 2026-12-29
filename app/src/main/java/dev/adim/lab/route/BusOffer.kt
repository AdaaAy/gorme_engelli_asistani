package dev.adim.lab.route

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.adim.core.*
import dev.adim.lab.*
import dev.adim.lab.R
import java.time.*
import kotlinx.coroutines.*
import kotlin.math.roundToInt

@Composable internal fun Announce(text:String,prefs:Preferences) {
    val ctx=LocalContext.current
    DisposableEffect(text,prefs.speech) {
        val voice=if(prefs.speech) Reader(ctx,prefs.rate).also { it.read(text) } else null
        onDispose { voice?.close() }
    }
}

@Composable internal fun BusDemo(prefs:Preferences,choose:(Trip)->Unit) {
    var demo by remember { mutableStateOf(false) }
    if(!demo) {
        TextButton(onClick={demo=true},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {
            Text(stringResource(R.string.bus_demo))
        }
    } else {
        androidx.compose.ui.window.Dialog(onDismissRequest={ demo=false }) {
            Surface {
                val state=androidx.compose.foundation.rememberScrollState()
                Column(Modifier.verticalScroll(state).padding(vertical=16.dp)) {
                    BusOffer(Geo(38.388201,27.172700),Destination(Geo(38.4189,27.1287),
                        stringResource(R.string.bus_example)),null,prefs,{ demo=false },choose,true)
                }
            }
        }
    }
}

@Composable internal fun BusOffer(origin:Geo,target:Destination,foot:FootRoute?,prefs:Preferences,
                                 decline:()->Unit,choose:(Trip)->Unit,demo:Boolean=false,replan:Boolean=false,
                                 walkFallback:Int?=null,
                                 remote:(Geo,Geo)->List<TransitRoute> = RouteAccess::transit) {
    val ctx=LocalContext.current
    val resources=LocalResources.current
    val table=remember { BusData.available(ctx) }
    val pad=Modifier.padding(horizontal=22.dp)
    var agreed by remember { mutableStateOf(demo || replan) }
    var asked by remember { mutableStateOf(false) }
    var confirmPlan by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var options by remember { mutableStateOf<List<BusPlan>?>(null) }
    var network by remember { mutableStateOf<List<TransitRoute>?>(null) }
    var fallback by remember { mutableStateOf<Int?>(null) }
    val provider=if(demo) Routing.LOCAL else prefs.routing
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack=decline)
    val question=when {
        demo -> stringResource(R.string.bus_simulation)
        provider.network && foot!=null -> stringResource(R.string.g_ask,target.title,foot.length.roundToInt())
        provider.network -> stringResource(R.string.g_ask_no_walk)
        foot!=null -> stringResource(R.string.bus_ask,target.title,foot.length.roundToInt())
        else -> stringResource(R.string.bus_ask_no_walk,target.title)
    } + if(foot?.partial==true) " "+stringResource(R.string.bus_gap,
        foot.line.last().distance(target.point).roundToInt()) else ""
    // Asked for while the question is still being read, so that the options are ready after the answer.
    val scope=rememberCoroutineScope()
    val early=remember { if(provider.network && !demo) scope.async(Dispatchers.IO) { runCatching { remote(origin,target.point) } } else null }
    LaunchedEffect(attempt,agreed) {
        if(!agreed) return@LaunchedEffect
        options=null
        network=null
        fallback=null
        confirmPlan=false
        error=null
        try {
            if(provider.network) {
                val selected=withContext(Dispatchers.IO) {
                    plan<List<TransitRoute>?>(provider,{
                        ((if(attempt==0) early?.await()?.getOrThrow() else null) ?: remote(origin,target.point)).also { if(it.isEmpty()) throw RouteProblem(R.string.g_no_transit) }
                    },{ null })
                }
                fallback=selected.fallback
                network=selected.result
                if(network!=null) return@LaunchedEffect
                if(!table) {
                    fallback=null
                    error=resources.getString(selected.fallback ?: R.string.g_no_transit)
                    return@LaunchedEffect
                }
            }
            val time=if(demo) LocalDateTime.of(2026,12,28,8,0).atZone(izmirZone) else ZonedDateTime.now(izmirZone)
            val feed=withContext(Dispatchers.IO) { BusData.load(ctx.applicationContext) }
            if(!feed.covers(time.toLocalDate())) error=resources.getString(R.string.bus_expired)
            else {
                val found=withContext(Dispatchers.Default) { feed.plans(origin,target.point,time.toEpochSecond()) }
                options=found
                if(found.isEmpty()) error=resources.getString(R.string.bus_none)
            }
        } catch(e:CancellationException) { throw e }
        catch(e:RouteProblem) { error=resources.getString(e.notice) }
        catch(_:Exception) { error=resources.getString(R.string.bus_unavailable) }
    }
    if(!agreed) {
        var buttonsOnly by remember { mutableStateOf(!prefs.ask) }
        if(!asked && prefs.speech) {
            if(buttonsOnly) Announce(question,prefs)
            else AskWalk(prefs.rate,{asked=true},question,decline,unavailable={buttonsOnly=true}) { agreed=true }
        }
        BigTitle(question,pad)
        walkFallback?.let { Body(if(foot!=null) stringResource(R.string.g_walk_fallback,stringResource(it)) else stringResource(it),pad) }
        Zone(stringResource(if(provider.network) R.string.g_yes else R.string.bus_yes),filled=true) { agreed=true }
        Zone(stringResource(if(foot!=null) R.string.bus_no else R.string.bus_cancel),go=decline)
        Body(stringResource(if(provider.network) R.string.g_consent else R.string.bus_privacy),pad)
        if(foot?.google==true) GoogleCredit()
        return
    }
    val plans=options
    if(demo) Body(question,pad)
    BigTitle(stringResource(R.string.trip_recommendation),pad)
    val notice=fallback?.let { stringResource(R.string.g_fallback,stringResource(it)) }
    if(notice!=null) Body(notice,pad.semantics { liveRegion=LiveRegionMode.Polite })
    when {
        error!=null -> {
            Body(error!!,pad)
            Announce(listOfNotNull(notice,error).joinToString(" "),prefs)
        }
        network!=null -> OnlineOptions(network!!.take(1),target,prefs,choose)
        plans==null -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Body(stringResource(R.string.bus_loading),pad) }
        else -> {
            Body(stringResource(R.string.bus_estimates),pad)
            if(!demo) {
                Body(stringResource(R.string.bus_walk_consent),pad)
                if(prefs.speech && prefs.ask && !confirmPlan)
                    Zone(stringResource(R.string.bus_ask_voice),min=76.dp) { confirmPlan=true }
            }
            plans.take(1).forEach { plan ->
                val header=plan.rides.joinToString(" → ") { it.line }
                val rows=plan.rides.joinToString("\n") {
                    resources.getString(R.string.bus_plan,it.time(it.departure),it.start.name,it.start.code,it.line,it.direction,it.end.name,it.time(it.arrival))
                }
                val detail=resources.getString(R.string.bus_legs,plan.before,rows,plan.after)
                if(!confirmPlan) Announce(listOfNotNull(notice,resources.getString(R.string.bus_best,detail)).joinToString(" "),prefs)
                if(confirmPlan) {
                    val question=resources.getString(R.string.bus_best,detail)+" "+stringResource(R.string.bus_plan_question)
                    AskWalk(prefs.rate,{ confirmPlan=false },question,{ confirmPlan=false }) {
                        choose(Trip(target,plan,Leg.TO_STOP))
                    }
                }
                Zone(header,note=detail,filled=true,min=110.dp) {
                    choose(Trip(target,plan,Leg.TO_STOP,demo=demo))
                }
                Line()
            }
        }
    }
    if(!demo && (error!=null || plans!=null || network!=null)) Zone(stringResource(R.string.bus_retry),min=76.dp) { attempt++ }
    Zone(stringResource(if(foot!=null) R.string.bus_back_walk else R.string.bus_cancel),min=90.dp,go=decline)
    if(!provider.network || fallback!=null) Body(stringResource(R.string.bus_sources),pad)
}

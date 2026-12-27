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
                                 decline:()->Unit,choose:(Trip)->Unit,demo:Boolean=false,replan:Boolean=false) {
    val ctx=LocalContext.current
    val resources=LocalResources.current
    val pad=Modifier.padding(horizontal=22.dp)
    var agreed by remember { mutableStateOf(demo || replan) }
    var asked by remember { mutableStateOf(false) }
    var confirmPlan by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var options by remember { mutableStateOf<List<BusPlan>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler(onBack=decline)
    val question=when {
        demo -> stringResource(R.string.bus_simulation)
        foot!=null -> stringResource(R.string.bus_ask,target.title,foot.length.roundToInt())
        else -> stringResource(R.string.bus_ask_no_walk,target.title)
    }
    if(!agreed) {
        if(!asked && prefs.ask && prefs.speech) AskWalk(prefs.rate,{asked=true},question,decline) { agreed=true }
        BigTitle(question,pad)
        Zone(stringResource(R.string.bus_yes),filled=true) { agreed=true }
        Zone(stringResource(if(foot!=null) R.string.bus_no else R.string.bus_cancel),go=decline)
        Body(stringResource(R.string.bus_privacy),pad)
        return
    }
    LaunchedEffect(attempt) {
        options=null
        error=null
        try {
            val time=if(demo) LocalDateTime.of(2026,12,28,8,0).atZone(izmirZone) else ZonedDateTime.now(izmirZone)
            val table=withContext(Dispatchers.IO) { BusData.load(ctx.applicationContext) }
            if(!table.covers(time.toLocalDate())) error=resources.getString(R.string.bus_expired)
            else {
                val found=withContext(Dispatchers.Default) { table.plans(origin,target.point,time.toEpochSecond()) }
                options=found
                if(found.isEmpty()) error=resources.getString(R.string.bus_none)
            }
        } catch(e:CancellationException) { throw e }
        catch(_:Exception) { error=resources.getString(R.string.bus_unavailable) }
    }
    val plans=options
    if(demo) Body(question,pad)
    BigTitle(stringResource(R.string.bus_options),pad)
    when {
        error!=null -> {
            Body(error!!,pad)
            Announce(error!!,prefs)
        }
        plans==null -> { LinearProgressIndicator(Modifier.fillMaxWidth()); Body(stringResource(R.string.bus_loading),pad) }
        else -> {
            Body(stringResource(R.string.bus_estimates),pad)
            if(!demo) {
                Body(stringResource(R.string.bus_walk_consent),pad)
                if(prefs.speech && prefs.ask && !confirmPlan)
                    Zone(stringResource(R.string.bus_ask_voice),min=76.dp) { confirmPlan=true }
            }
            plans.forEachIndexed { i,plan ->
                val header=plan.rides.joinToString(" → ") { it.line }
                val rows=plan.rides.joinToString("\n") {
                    resources.getString(R.string.bus_plan,it.time(it.departure),it.start.name,it.start.code,it.line,it.direction,it.end.name,it.time(it.arrival))
                }
                val detail=resources.getString(R.string.bus_legs,plan.before,rows,plan.after)
                if(i==0 && !confirmPlan) Announce(resources.getString(R.string.bus_best,detail),prefs)
                if(i==0 && confirmPlan) {
                    val question=resources.getString(R.string.bus_best,detail)+" "+stringResource(R.string.bus_plan_question)
                    AskWalk(prefs.rate,{ confirmPlan=false },question,{ confirmPlan=false }) {
                        choose(Trip(target,plan,Leg.TO_STOP))
                    }
                }
                Zone(header,note=detail,filled=i==0,min=110.dp) {
                    choose(Trip(target,plan,Leg.TO_STOP,demo=demo))
                }
                Line()
            }
        }
    }
    if(!demo && (error!=null || plans!=null)) Zone(stringResource(R.string.bus_retry),min=76.dp) { attempt++ }
    Zone(stringResource(if(foot!=null) R.string.bus_back_walk else R.string.bus_cancel),min=90.dp,go=decline)
    Body(stringResource(R.string.bus_sources),pad)
}

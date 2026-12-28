package dev.adim.lab

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.*
import dev.adim.lab.route.Attribution
import kotlinx.coroutines.delay

/** What the walking screen shows. Every state has its own word and pattern, none depends on colour alone. */
internal enum class Face(@param:StringRes val word:Int,val pattern:Pattern) {
    PREPARING(R.string.face_preparing,Pattern.BROKEN), MEASURING(R.string.face_measuring,Pattern.OUTLINE),
    NEAR(R.string.face_near,Pattern.DOTS), STOP(R.string.face_stop,Pattern.FULL), BLIND(R.string.face_blind,Pattern.BROKEN)
}

/** The same state that beeps and speaks, so the screen cannot disagree with the sound. */
internal fun face(ui:Ui)=when(ui.near) {
    NearState.NEAR -> if(ui.nearStop) Face.STOP else Face.NEAR
    NearState.WATCH -> Face.MEASURING
    // The hint is said once, then the missing data is named after six seconds.
    else -> if(!ui.nearReady && ui.elapsed<6) Face.PREPARING else Face.BLIND
}

/** 0 for the slowest beep, 1 for the fastest. */
internal fun closeness(paceMs:Long?):Float {
    val slow=NearGuard.pace(1.5f); val fast=NearGuard.pace(0f)
    return ((slow-(paceMs ?: slow)).toFloat()/(slow-fast)).coerceIn(0f,1f)
}

internal data class Note(@param:StringRes val res:Int?=null,val text:String?=null)

/** The one extra sentence. It uses the texts that are also spoken, the most important one first. */
internal fun note(ui:Ui,face:Face=face(ui)):Note? = when(face) {
    Face.STOP -> Note(R.string.note_stop)
    Face.NEAR -> Note(R.string.note_near)
    Face.PREPARING -> Note(R.string.note_preparing)
    Face.BLIND -> Note(if(ui.loss==Loss.DARK) R.string.dark_blind else R.string.prototype_stop_scan)
    Face.MEASURING -> {
        val r=ui.route
        val route=when {
            r.refresh==Refresh.REQUEST -> Note(R.string.route_searching)
            r.state==RouteState.LOCAL -> null
            r.state==RouteState.FOLLOW -> r.turn?.let { Note(text=it.prompt) }
            else -> Note(text=r.label)
        }
        when {
            ui.ground!=null -> Note(text=ui.ground.text)
            ui.loss==Loss.DARK -> Note(R.string.dark_surface)
            ui.loss==Loss.STOPPED -> Note(R.string.surface_stopped)
            ui.tooLow -> Note(text=TiltGuide.MESSAGE)
            ui.quiet -> Note(R.string.low_volume_note)
            route!=null -> route
            ui.routed && r.state==RouteState.LOCAL -> Note(R.string.prototype_gps_waiting)
            ui.named!=null -> Note(text=ui.named)
            else -> null
        }
    }
}

/** The whole area above "Bitir" answers what is around, so it is found without looking. */
@Composable internal fun WalkScreen(ui:Ui,describe:()->Unit={},stop:()->Unit) {
    val face=face(ui)
    val note=note(ui,face)
    val alarm=face==Face.STOP
    Column(Modifier.fillMaxSize().background(ink)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val limit=maxHeight*.7f
            // No live region: the app speaks these sentences itself.
            // A tap names what is ahead; a long press listens for a command.
            val touch=if(ui.names) Modifier.combinedClickable(onClickLabel=stringResource(R.string.describe),onLongClickLabel=stringResource(R.string.voice_listening),
                role=Role.Button,onLongClick={ Commands.ask() },onClick=describe)
                else Modifier.pointerInput(Unit) { detectTapGestures(onLongPress={ Commands.ask() }) }
            Column(Modifier.fillMaxSize().then(touch)
                .semantics(mergeDescendants=true) {}) {
                Tile(face.pattern,if(face==Face.BLIND || face==Face.PREPARING) Color.White else tactile,
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal=20.dp,vertical=20.dp),closeness(ui.nearPace))
                Column(Modifier.fillMaxWidth().heightIn(max=limit).background(if(alarm) tactile else ink).verticalScroll(rememberScrollState())
                    .padding(horizontal=24.dp,vertical=18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Word(stringResource(face.word),if(alarm) ink else if(face==Face.NEAR) tactile else Color.White,max=if(alarm) 200 else 110)
                    note?.let { Text(it.res?.let { id -> stringResource(id) } ?: it.text.orEmpty(),color=if(alarm) ink else Color.White,
                        fontSize=26.sp,lineHeight=33.sp,fontWeight=Bold) }
                    if(face==Face.MEASURING) Body(stringResource(R.string.silence_note))
                    if(face==Face.MEASURING && ui.names) Body(stringResource(R.string.describe_note))
                    if(face==Face.MEASURING) ui.route.remaining?.let { Body(stringResource(R.string.route_left,it)) }
                    // Without a Turkish voice the two sign tones have to be explained.
                    if(ui.feedback==stringResource(R.string.no_voice) && face!=Face.STOP && face!=Face.NEAR) Body(ui.feedback)
                    if(ui.routed) Attribution(ui.google)
                }
            }
        }
        Line()
        EndZone(128.dp,stop)
    }
}

/** A hand on the lower edge must not end the warnings, because ending them on purpose is silent. */
@Composable internal fun EndZone(min:Dp,stop:()->Unit) {
    var armed by remember { mutableStateOf(false) }
    fun end() { if(armed) stop() else armed=true }
    LaunchedEffect(armed) { if(armed) { delay(15000); armed=false } }
    BackHandler { end() }
    Sayable(stringResource(R.string.end),run=::end)
    Zone(stringResource(if(armed) R.string.end_again else R.string.end),filled=armed,min=min,live=armed,
        note=if(armed) stringResource(R.string.end_running) else null,go=::end)
}

@Composable internal fun EndScreen(ui:Ui,again:()->Unit,home:()->Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) { val h=maxHeight; Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.heightIn(min=h*.5f).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Tile(if(ui.cut) Pattern.BROKEN else Pattern.BARS,if(ui.cut) Color.White else tactile,Modifier.fillMaxWidth().height(h*.28f))
            BigTitle(stringResource(if(ui.cut) R.string.cut_title else R.string.end_title))
            if(ui.cut) Body(stringResource(if(ui.error==null) R.string.cut_left else R.string.cut_error))
            ui.error?.let { Body(it) }
            if(ui.saving) Body(stringResource(R.string.saving))
        }
        Zone(stringResource(if(ui.routed) R.string.route_again else R.string.walk_again),filled=!ui.saving,enabled=!ui.saving,min=h*.3f,go=again)
        Line()
        Zone(stringResource(R.string.home),enabled=!ui.saving,min=h*.2f-3.dp,go=home)
    } }
}

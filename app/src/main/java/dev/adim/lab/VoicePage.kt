package dev.adim.lab

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.lab.feedback.*

/** Every offline Turkish voice of every engine. A touch picks it and says a sentence with it. */
@Composable internal fun VoicePage(rate:Float) {
    val ctx=LocalContext.current
    var choice by remember { mutableStateOf(VoiceChoice.load(ctx)) }
    var found by remember { mutableStateOf<Map<String,List<String>>>(emptyMap()) }
    val engines=remember { engines(ctx) }
    DisposableEffect(Unit) {
        val open=ArrayList<TextToSpeech>()
        for((engine,_) in engines) {
            var tts:TextToSpeech?=null
            tts=TextToSpeech(ctx.applicationContext,{ status ->
                if(status==TextToSpeech.SUCCESS) tts?.let { t -> found=found+(engine to runCatching { offlineTurkish(t).map { it.name } }.getOrDefault(emptyList())) }
            },engine)
            open+=tts
        }
        onDispose { open.forEach { it.shutdown() } }
    }
    val reader=remember { mutableStateOf<Reader?>(null) }
    DisposableEffect(Unit) { onDispose { reader.value?.close() } }
    val sample=stringResource(R.string.rate_sample)
    val all=listOf(VoiceChoice())+engines.flatMap { (e,_) -> found[e].orEmpty().map { VoiceChoice(e,it) } }
    Column {
        all.forEachIndexed { i,v ->
            val label=if(v.engine.isEmpty()) stringResource(R.string.voice_default)
                else stringResource(R.string.voice_name,i,engines.firstOrNull { it.first==v.engine }?.second.orEmpty())
            val on=v==choice
            Box(Modifier.fillMaxWidth().heightIn(min=80.dp).background(if(on) tactile else ink)
                .selectable(on,role=Role.RadioButton) {
                    choice=v; v.save(ctx)
                    reader.value?.close()
                    reader.value=Reader(ctx,rate,v).also { it.say(sample) }
                }.padding(horizontal=24.dp,vertical=20.dp)) {
                Text(label,color=if(on) ink else tactile,fontWeight=Bold,fontSize=24.sp,lineHeight=30.sp)
            }
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        }
        if(all.size==1) Body(stringResource(R.string.voice_none),Modifier.padding(24.dp))
        Body(stringResource(R.string.voice_add),Modifier.padding(24.dp))
    }
}

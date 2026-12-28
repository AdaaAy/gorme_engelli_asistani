package dev.adim.lab

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.Model

internal enum class Screen(val title:String) {
    HOME("Ana ekran"), HISTORY("Sonuçlar"), SETTINGS("Ayarlar"), WELCOME("Sesler ve tutuş"), END("Yürüyüş bitti"), PLAN("Rota deneyi"),
    ROUTE("Hedefe git"), AUDIO("Yön sesi"), STUDY("Kişisel ses deneyi"),
    TOOLS("Geliştirici araçları"), EXPERIMENT("İşlem deneyleri"), WALK("Rota ve tarama denemesi"), RECEIPT("Sonuç"), OBJECTS("İnsan ve araç tanıma"), VOICE("Ses seç"), READ("Yazı oku")
}

/** A row of the settings and of the developer tools: the whole width is the button. */
@Composable internal fun MenuLink(label:String,note:String,go:()->Unit) {
    Column(Modifier.fillMaxWidth().clickable(role=Role.Button,onClick=go).heightIn(min=80.dp).padding(horizontal=24.dp,vertical=14.dp),
        verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Text(label,fontWeight=Bold,fontSize=24.sp,lineHeight=30.sp,color=MaterialTheme.colorScheme.primary)
        Text(note,fontSize=20.sp,lineHeight=26.sp)
    }
    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
}

/** Says "Açık" or "Kapalı" in words. */
@Composable internal fun Switcher(title:String,note:String,on:Boolean,change:(Boolean)->Unit) {
    val state=stringResource(if(on) R.string.on else R.string.off)
    Row(Modifier.fillMaxWidth().toggleable(on,role=Role.Switch,onValueChange=change).semantics { stateDescription=state }
        .heightIn(min=80.dp).padding(horizontal=24.dp,vertical=14.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Text(title,fontWeight=Bold,fontSize=24.sp,lineHeight=30.sp)
            Text(note,fontSize=20.sp,lineHeight=26.sp)
        }
        Text(state,Modifier.padding(start=16.dp).background(if(on) tactile else ink).border(3.dp,tactile).padding(horizontal=14.dp,vertical=10.dp)
            .clearAndSetSemantics {},color=if(on) ink else tactile,fontWeight=Bold,fontSize=20.sp)
    }
    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
}

/** Research tools only. Live screens always use Model.LIVE (ADR 0014). */
@Composable internal fun ModelPicker(model:Model,onPick:(Model)->Unit) {
    val c=MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))
            .border(1.dp,c.outline,RoundedCornerShape(4.dp))
            .clickable(role=Role.Button,onClickLabel="Model değiştir") { open=true }
            .padding(horizontal=16.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.Layers,null,tint=c.primary)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text("Araştırma modeli",fontSize=13.sp,color=c.onSurfaceVariant)
                Text(model.title,fontWeight=Bold,fontSize=18.sp,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
            }
            Icon(Icons.Rounded.ExpandMore,null,tint=c.primary)
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false},containerColor=c.surface,shape=RoundedCornerShape(4.dp)) {
            Model.entries.forEach { m ->
                DropdownMenuItem(text={Column {
                    Text(m.title,fontWeight=Bold)
                    Text("SANPO · ${m.trained}",fontSize=13.sp,color=c.onSurfaceVariant)
                }},onClick={open=false; onPick(m)},modifier=Modifier.heightIn(min=64.dp).semantics { selected=m==model },
                    trailingIcon={if(m==model) Icon(Icons.Rounded.Check,null,tint=c.primary)})
            }
        }
    }
}

/** Four areas fill the screen: walk, go somewhere, read, settings. Reading needs no depth, so every device has it. */
@Composable internal fun Home(ar:ArStatus,problem:String?,walk:()->Unit,route:()->Unit,read:()->Unit,settings:()->Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val h=maxHeight
    val works=ar!=ArStatus.CAMERA
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        problem?.let { Body(it,Modifier.padding(horizontal=24.dp,vertical=16.dp).semantics { liveRegion=LiveRegionMode.Polite },MaterialTheme.colorScheme.error) }
        if(works) {
            Sayable(stringResource(R.string.walk),run=walk)
            Column(Modifier.fillMaxWidth().background(tactile).clickable(role=Role.Button,onClick=walk).heightIn(min=h*.49f)
                .padding(horizontal=24.dp).padding(bottom=20.dp)) {
                Tile(Pattern.BARS,ink,Modifier.fillMaxWidth().height(h*.2f))
                Spacer(Modifier.height(10.dp))
                Word(stringResource(R.string.walk),ink,max=130)
                Text(stringResource(R.string.walk_note),color=ink,fontSize=22.sp,lineHeight=29.sp,fontWeight=Bold)
            }
            Zone(stringResource(R.string.go_to),min=h*.17f,note=stringResource(R.string.go_to_note),
                mark={ Tile(Pattern.BARS,tactile,Modifier.fillMaxSize()) },go=route)
            Line()
        } else {
            Column(Modifier.fillMaxWidth().heightIn(min=h*.53f).padding(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                Tile(Pattern.BROKEN,Color.White,Modifier.fillMaxWidth().height(h*.11f))
                BigTitle(stringResource(R.string.no_warnings))
                Body(stringResource(R.string.no_warnings_note))
            }
            Line()
            Zone(stringResource(R.string.bus_gps),filled=true,note=stringResource(R.string.bus_no_ar),go=route)
            Line()
        }
        Zone(stringResource(R.string.read),min=h*.17f,note=stringResource(R.string.read_note),go=read)
        Line()
        Zone(stringResource(R.string.settings),min=h*.17f-6.dp,go=settings)
    }
}

@Composable internal fun CaptureDialog(ar:ArStatus,cancel:()->Unit,start:(Boolean)->Unit) {
    // Freeze the choice while consent is on screen, even if AR availability changes.
    var depth by remember { mutableStateOf(ar==ArStatus.READY) }
    AlertDialog(onDismissRequest=cancel,title={Text(stringResource(R.string.compare_models_button))},
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.compare_instructions))
            if(ar==ArStatus.CAMERA) Text("Yalnız kamera kullanılacak. Derinlik ölçülmez.",color=MaterialTheme.colorScheme.primary)
            else Toggle("Derinliği de kaydet","ARCore ile kamera pozu ve 3B noktalar eklenir. Derinlik desteği açılışta kontrol edilir.",depth) { depth=it }
            Text("En fazla 90 fotoğraf ve seçilen ölçümler sen silene kadar telefonda kalır. Yüz ve plaka içermeyen izinli bir alan seç. Kayıt sırasında engel uyarısı yoktur.",fontSize=14.sp)
        } },
        confirmButton={Button(onClick={start(depth && ar!=ArStatus.CAMERA)}){Text("Kaydı başlat")}},
        dismissButton={TextButton(onClick=cancel){Text("Vazgeç")}})
}

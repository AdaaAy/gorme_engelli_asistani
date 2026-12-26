package dev.adim.lab

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.Model

internal enum class Screen(val title:String) {
    HOME("Ana sayfa"), HISTORY("Sonuçlar"), SETTINGS("Ayarlar"),
    ROUTE("Hedefe git"), AUDIO("Yön sesi"), STUDY("Kişisel ses deneyi"),
    TOOLS("Geliştirici araçları"), EXPERIMENT("İşlem deneyleri"), WALK("Rota ve tarama denemesi"), RECEIPT("Sonuç"), OBJECTS("İnsan ve araç tanıma")
}

@Composable internal fun BottomTabs(page:Screen,select:(Screen)->Unit) {
    val c=MaterialTheme.colorScheme
    NavigationBar(containerColor=c.background,windowInsets=WindowInsets(0)) {
        listOf(Screen.HOME to Icons.Rounded.Home,Screen.HISTORY to Icons.Rounded.History,
            Screen.SETTINGS to Icons.Rounded.Settings).forEach { (target,icon) ->
            NavigationBarItem(selected=page==target,onClick={select(target)},icon={Icon(icon,null)},
                label={Text(target.title,fontSize=13.sp)},colors=NavigationBarItemDefaults.colors(
                    selectedIconColor=c.primary,selectedTextColor=c.primary,indicatorColor=Color(0xff153931),
                    unselectedIconColor=c.onSurfaceVariant,unselectedTextColor=c.onSurfaceVariant))
        }
    }
}

@Composable internal fun MenuLink(icon:ImageVector,label:String,note:String,
                                 accent:Color=MaterialTheme.colorScheme.primary,go:()->Unit) {
    val c=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.surface)
        .clickable(role=Role.Button,onClick=go).heightIn(min=76.dp).padding(horizontal=15.dp,vertical=13.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(42.dp).background(accent.copy(alpha=.12f),CircleShape),contentAlignment=Alignment.Center) {
            Icon(icon,null,tint=accent,modifier=Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Text(label,fontWeight=Bold,fontSize=17.sp,lineHeight=22.sp)
            Text(note,color=c.onSurfaceVariant,fontSize=14.sp,lineHeight=19.sp)
        }
        Icon(Icons.Rounded.ChevronRight,null,tint=c.onSurfaceVariant,modifier=Modifier.size(21.dp))
    }
}

/** Research tools only. Live screens always use Model.LIVE (ADR 0014). */
@Composable internal fun ModelPicker(model:Model,onPick:(Model)->Unit) {
    val c=MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .border(1.dp,Color(0xff34515a),RoundedCornerShape(16.dp))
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
        DropdownMenu(expanded=open,onDismissRequest={open=false},containerColor=c.surface,shape=RoundedCornerShape(18.dp)) {
            Model.entries.forEach { m ->
                DropdownMenuItem(text={Column {
                    Text(m.title,fontWeight=Bold)
                    Text("SANPO · ${m.epoch}. tur",fontSize=13.sp,color=c.onSurfaceVariant)
                }},onClick={open=false; onPick(m)},modifier=Modifier.heightIn(min=64.dp).semantics { selected=m==model },
                    trailingIcon={if(m==model) Icon(Icons.Rounded.Check,null,tint=c.primary)})
            }
        }
    }
}

@Composable internal fun Home(ar:ArStatus,
                             guide:()->Unit,camera:()->Unit,route:()->Unit,compare:()->Unit,sound:()->Unit,objects:(()->Unit)?=null) {
    val c=MaterialTheme.colorScheme
    val simple=ar==ArStatus.CAMERA
    val ink=Color(0xff062c2c)
    Text(stringResource(R.string.prototype_model),color=c.primary)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
        .background(Brush.linearGradient(listOf(Color(0xff84f2cf),Color(0xff46daca))))
        .clickable(role=Role.Button,onClick=if(simple) camera else guide)
        .padding(horizontal=18.dp,vertical=22.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text(if(simple) "Canlı kamerayı aç" else "Yönlendirmeyi başlat",
                color=ink,fontWeight=Bold,fontSize=22.sp,lineHeight=27.sp)
            Text(if(simple) "Yol ve kaldırım tahminini izle" else "Bip ve \"Dur\" uyarısı · Kaçınma yönü kapalı",
                color=ink,fontSize=15.sp,lineHeight=20.sp)
        }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(62.dp),contentAlignment=Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(ink.copy(alpha=.09f))
                drawCircle(ink,radius=size.minDimension*.38f)
            }
            Icon(if(simple) Icons.Rounded.Videocam else Icons.Rounded.NearMe,null,tint=Color(0xff88f4d6),modifier=Modifier.size(27.dp))
        }
    }
    if(!simple) MenuLink(Icons.Rounded.LocationOn,"Hedefe git","GPS ile adres veya rota seç",Color(0xffa7bcff),route)
    MenuLink(Icons.Rounded.Compare,"Modelleri karşılaştır","Tek kayıtta beş model · 30 sn",Color(0xff8ed9ff),compare)
    if(objects!=null) MenuLink(Icons.Rounded.CenterFocusWeak,"İnsan ve araç tanıma","Kamerada kutu içinde gösterir · Uyarı vermez",Color(0xffffc476),objects)
    if(simple) {
        MenuLink(Icons.Rounded.Explore,"Yönlendirme ve hedef","Bu cihazda ARCore desteği bulunamadı.",c.onSurfaceVariant,guide)
    } else {
        MenuLink(Icons.Rounded.GraphicEq,"Yön sesini ayarla",stringResource(R.string.prototype_direction_sound),c.primary,sound)
    }
    Row(Modifier.padding(horizontal=4.dp,vertical=4.dp).semantics(mergeDescendants=true){},
        horizontalArrangement=Arrangement.spacedBy(9.dp)) {
        Icon(Icons.Rounded.Info,null,tint=c.tertiary,modifier=Modifier.size(19.dp))
        Text(if(simple) "Mesafe ölçümü ve engel uyarısı yok. Yalnızca gözetimli test için."
             else "Yalnızca gözetimli test için. Sessizlik, yolun açık olduğu anlamına gelmez.",
             color=c.onSurfaceVariant,fontSize=14.sp,lineHeight=20.sp)
    }
}

@Composable internal fun CaptureDialog(ar:ArStatus,cancel:()->Unit,start:(Boolean)->Unit) {
    // Freeze the choice while consent is on screen, even if AR availability changes.
    var depth by remember { mutableStateOf(ar==ArStatus.READY) }
    AlertDialog(onDismissRequest=cancel,title={Text("Beş modeli karşılaştır")},
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("30 saniye kaydet. Beş model aynı görüntüleri sırayla işler. Sonuçlar çıkana kadar uygulamayı açık tut.")
            if(ar==ArStatus.CAMERA) Text("Yalnız kamera kullanılacak. Derinlik ölçülmez.",color=MaterialTheme.colorScheme.primary)
            else Toggle("Derinliği de kaydet","ARCore ile kamera pozu ve 3B noktalar eklenir. Derinlik desteği açılışta kontrol edilir.",depth) { depth=it }
            Text("En fazla 90 fotoğraf ve seçilen ölçümler sen silene kadar telefonda kalır. Yüz ve plaka içermeyen izinli bir alan seç. Kayıt sırasında engel uyarısı yoktur.",fontSize=14.sp)
        } },
        confirmButton={Button(onClick={start(depth && ar!=ArStatus.CAMERA)}){Text("Kaydı başlat")}},
        dismissButton={TextButton(onClick=cancel){Text("Vazgeç")}})
}

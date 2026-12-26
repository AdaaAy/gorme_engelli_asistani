package dev.adim.lab

import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.adim.core.Model
import dev.adim.core.Settings
import dev.adim.lab.feedback.Feedback
import dev.adim.lab.data.Clip
import dev.adim.lab.data.clips
import dev.adim.lab.data.erasePictures
import dev.adim.lab.model.now
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val bg = Color(0xff09161d)
private val panel = Color(0xff11262e)
private val line = Color(0xff254049)
private val green = Color(0xff57e4bd)
private val amber = Color(0xffffc476)
private val coral = Color(0xffff857e)
private val muted = Color(0xffadc3cb)
private val white = Color(0xfff0f7f9)
private val shape = RoundedCornerShape(20.dp)
private fun Double?.value(suffix: String="") = this?.let { String.format(Locale.US,"%.1f",it)+suffix } ?: "—"

@Composable
fun Dashboard(lab: Lab, live: (Model?,Boolean,Boolean,Boolean,FieldOptions)->Unit) {
    val ui by lab.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var prefs by remember { mutableStateOf(Preferences.load(context)) }
    fun update(value:Preferences) { prefs=value; value.save(context) }
    var simple by remember { mutableStateOf(true) }
    var openField by remember { mutableStateOf(false) }
    if (simple) {
        MaterialTheme(colorScheme=darkColorScheme(primary=green,onPrimary=bg,background=bg,surface=panel,
            onSurface=white,onSurfaceVariant=muted,error=coral,tertiary=amber)) {
            Surface(color=bg,contentColor=white) {
                QuickStart(lab,ui,live,prefs,::update) { openField=it; simple=false }
            }
        }
        return
    }
    var model by remember { mutableStateOf<Model?>(prefs.model) }
    var depth by remember { mutableStateOf(false) }
    var runtime by remember { mutableStateOf(dev.adim.lab.model.RuntimeMode.CPU) }
    var compareDepth by remember { mutableStateOf(false) }
    var save by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf(true) }
    var compare by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(openField) }
    var speech by remember { mutableStateOf(prefs.speech) }
    var sound by remember { mutableStateOf(true) }
    var vibration by remember { mutableStateOf(prefs.vibration) }
    var cues by remember { mutableStateOf(false) }
    var body by remember { mutableIntStateOf(widthsCm.indexOf(prefs.width)) }
    val widths=widthsCm.map { it/100f }
    var chosen by remember { mutableIntStateOf(0) }
    var deletion by remember { mutableStateOf<Clip?>(null) }
    var erasing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var clips by remember { mutableStateOf<List<Clip>>(emptyList()) }
    BackHandler { if(ui.running) lab.stop() else if(!ui.saving && !erasing) simple=true }
    LaunchedEffect(ui.running,compare,erasing,ui.saving) {
        if (!ui.running && !erasing && !ui.saving) clips = withContext(Dispatchers.IO) { clips(context) }
    }
    val current = clips.getOrNull(chosen)
    val scroll = rememberScrollState()
    LaunchedEffect(ui.running,compare,field) { scroll.scrollTo(0) }
    MaterialTheme(colorScheme=darkColorScheme(primary=green, onPrimary=bg,background=bg,surface=panel,onSurface=white)) {
        deletion?.let { target ->
            AlertDialog(onDismissRequest={deletion=null},
                title={Text("Görüntü ve derinlik kaydı silinsin mi?")},
                text={Text(target.label()+" kaydındaki fotoğraflar ve yerel 3B veriler telefondan silinir. Sayısal sonuçlar ve üretilmiş maskeler kalır.")},
                confirmButton={ TextButton(onClick={
                    deletion=null
                    erasing=true
                    scope.launch {
                        try {
                            withContext(Dispatchers.IO) { erasePictures(context,target) }
                            clips=clips.filterNot { it.dir==target.dir }
                            chosen=0
                        } catch (_: Exception) { lab.message("Bazı kareler silinemedi.") }
                        finally { erasing=false }
                    }
                }) { Text("Kareleri sil",color=coral) } },
                dismissButton={TextButton(onClick={deletion=null}){Text("Vazgeç")}})
        }
        Column(Modifier.fillMaxSize().background(bg).safeDrawingPadding().padding(horizontal=18.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                if (!ui.running) IconButton(onClick={simple=true},enabled=!ui.saving && !erasing) {
                    Icon(Icons.Rounded.Home,"Ana ekran",tint=green)
                } else Icon(Icons.Rounded.Route,null,Modifier.size(30.dp),green)
                Spacer(Modifier.width(9.dp))
                Text(if (field) "Saha" else "Test",fontSize=23.sp,fontWeight=Bold,color=white)
                Spacer(Modifier.weight(1f))
                if (ui.running) Chip(if (ui.replay) "TEKRAR" else if(field) "SAHA" else "CANLI",green)
                else OutlinedButton(onClick={field=!field; compare=false},enabled=!ui.saving && !erasing) {
                    Text(if (field) "Test ekranı" else "Saha modu",fontWeight=Bold)
                }
            }
            Column(Modifier.weight(1f).verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(13.dp)) {
                if (ui.saving) Text("Kaydediliyor…",color=amber)
                else ui.written?.let { Text("Sonuçlar kaydedildi · "+it.takeLast(6),color=green) }
                if (!ui.running && !field) Row(Modifier.fillMaxWidth().clip(shape).background(panel).padding(4.dp)) {
                    Tab("Canlı test",Icons.Rounded.Videocam,!compare) { compare=false }
                    Tab("Karşılaştır",Icons.Rounded.Compare,compare) { compare=true;chosen=0 }
                }
                if (field) FieldPanel(ui)
                if (!field && (!compare || ui.running || ui.replay && ui.results.isNotEmpty())) {
                    Preview(ui,overlay) { overlay=!overlay }
                }
                if (!field && ui.running && ui.scene!=null) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        if(ui.marker==null) {
                            OutlinedButton(onClick={lab.mark("target")},modifier=Modifier.weight(1f)) { Text("Engel var") }
                            OutlinedButton(onClick={lab.mark("control")},modifier=Modifier.weight(1f)) { Text("Boş kontrol") }
                        } else Button(onClick={lab.mark(null)},modifier=Modifier.weight(1f)) {
                            Text(if(ui.marker=="target") "Engel kaydını bitir" else "Boş kontrolü bitir")
                        }
                    }
                    Text("Gözlemci işareti · Ölçüm raporu için",fontSize=12.sp,color=muted)
                    MapPanel(ui)
                }
                if (ui.running) {
                    if(!field) DiagnosticsPanel(ui)
                    ui.quality?.issue?.let { Text(it,color=amber,fontSize=16.sp) }
                    ui.feedback?.let { Text(it,color=muted,fontSize=13.sp) }
                }
                ui.error?.let { Text(it,color=coral,fontSize=14.sp) }
                if(!ui.running) ui.review?.let { Block { Text(it,color=white) } }
                if (ui.results.isNotEmpty() && compare) {
                    Block {
                        Text("İşlem süresi · ms",fontWeight=Bold,color=white)
                        Text("Ön işleme + model + son işlem",color=muted,fontSize=12.sp)
                        Row { Cell("Model",1.6f); Cell("Kare"); Cell("P50"); Cell("P95") }
                        for (r in ui.results) Row {
                            Cell(r.model.title,1.6f); Cell(r.frames.toString())
                            Cell(r.p50.value()); Cell(r.p95.value())
                        }
                        for (r in ui.results.filter { it.geometry>0 })
                            Text("${r.model.title} · 3B eşleşme ${r.matched}/${r.geometry}",color=muted,fontSize=13.sp)
                    }
                }
                if (!field && (ui.running || ui.frames>0 && ui.replay==compare)) Metrics(ui)
                if (!ui.running && !compare) {
                    Block {
                        if(field) ModelPicker(prefs.model) { selected ->
                            model=selected
                            update(prefs.copy(model=selected))
                            runtime=dev.adim.lab.model.RuntimeMode.CPU
                        } else {
                            Text(stringResource(R.string.active_model),fontSize=16.sp,fontWeight=Bold,color=white)
                            Choice(model?.title ?: "Yalnız sensör", Model.entries.map { it.title } + "Yalnız sensör") {
                            model=Model.entries.getOrNull(it)
                            model?.let { picked -> update(prefs.copy(model=picked)) }
                            runtime=dev.adim.lab.model.RuntimeMode.CPU
                        }
                        }
                        if(!field) model?.let {
                            Text(if(prefs.compact) "Cityscapes · 19 sınıf · 256 × 256" else it.description,color=muted,fontSize=13.sp)
                            if(it==Model.EVIT) EvitOption(prefs.smallEvit) { small -> update(prefs.copy(smallEvit=small)) }
                        }
                        if (!field) Toggle("ARCore Raw Depth","Açıksa kamera görüntüsüne mesafe ölçümü ekler.",depth) { depth=it }
                        if(depth && !field) Toggle("İşlenmiş derinliği de ölç","Ham ve işlenmiş kapsama aynı oturumda ölçülür. İşlenmiş veri yön kararına girmez.",compareDepth) { compareDepth=it }
                        (if(field) prefs.model else model)?.let { RuntimePicker(runtime,it) { mode -> runtime=mode } }
                        if (!field) Toggle("Karşılaştırma kaydı","En çok 90 kare · cihazda saklanır",save) { save=it }
                        if (save && !field) Text("Yüz ve plaka içermeyen izinli sahneler seçin. AR açıksa kamera pozu ve 3B noktalar da kaydedilir. Kayıt siz silene kadar cihazda kalır.",fontSize=12.sp,color=amber)
                    }
                    if (field || depth) Block {
                        Text("Koridor ve uyarılar",fontSize=17.sp,color=white,fontWeight=Bold)
                        val opts=widthsCm.map { "Geçiş genişliği · ${it+28} cm" }
                        Choice(opts[body],opts) { body=it; update(prefs.copy(width=widthsCm[it])) }
                        if (!field) Toggle("Uyarı çıkışı","Ses ve titreşim seçenekleri",cues) { cues=it }
                        if (field || cues) {
                            Toggle("Türkçe ses","Cihazdaki çevrimdışı ses",speech) { speech=it }
                            Toggle("Yönlü uyarı sesi","Stereo ses, tehlikenin yönünü belirtir",sound) { sound=it }
                            Toggle("Titreşim","Yakın engelde üç darbe",vibration) { vibration=it }
                        }
                    }
                }
                if (!ui.running && compare) {
                    Block {
                        Text(stringResource(R.string.compare_header),fontSize=17.sp,fontWeight=Bold,color=white)
                        Text(stringResource(R.string.compare_order,Model.entries.joinToString { it.title }),color=muted,fontSize=14.sp)
                        if (clips.isEmpty()) Text("Canlı testte karşılaştırma kaydını açın. Birkaç saniye sonra testi durdurun.",color=amber)
                        else Choice(current?.label() ?: "Kayıt seçin",clips.map { it.label() }) { chosen=it }
                        Text("Süre sonuçları doğruluğu göstermez. Maskeler bilgisayarda aynı kare üzerinden incelenebilir.",color=muted,fontSize=13.sp)
                        if (current!=null) TextButton(onClick={deletion=current},enabled=!erasing) {
                            Text("Seçili kaydın görüntü ve derinliğini sil",color=coral)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
            val ready = (!compare || current!=null || ui.running) && !erasing && !ui.saving
            Button(onClick={
                if (ui.running) lab.stop()
                else if (compare && current!=null) lab.start(null,false,false,false,current)
                else live(if(field) prefs.model else model,field || depth,false,save && !field,
                    FieldOptions(if(field || (depth && cues)) Feedback(speech,sound,vibration) else Feedback(),
                        Settings(bodyWidth=widths[body]),field,
                        compareDepth=!field && depth && compareDepth,
                        compact=!field && model==Model.EVIT && prefs.compact,runtime=runtime,previewAR=depth && !field))
            },enabled=ready,modifier=Modifier.fillMaxWidth().padding(top=12.dp).height(54.dp),shape=RoundedCornerShape(16.dp),
                colors=ButtonDefaults.buttonColors(containerColor=if(ui.running) coral else green,contentColor=bg)) {
                Icon(if(ui.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,null)
                Text(if(ui.running) "Durdur" else if(compare) stringResource(R.string.compare_models) else if(field) "Saha deneyini başlat" else "Testi başlat",fontSize=16.sp,fontWeight=Bold)
            }
            Text("Deneysel prototip · Yürüyüş yönlendirmesi için kullanmayın",fontSize=11.sp,color=muted,
                modifier=Modifier.align(Alignment.CenterHorizontally).padding(vertical=9.dp))
        }
    }
}

private fun Clip.label(): String {
    val date = Date(dir.name.substringBefore('-').toLongOrNull() ?: dir.lastModified())
    return SimpleDateFormat("dd MMM  HH:mm:ss",Locale.forLanguageTag("tr")).format(date)+"  ·  "+frames.size+" kare"
}

@Composable internal fun Preview(ui: Ui,overlay: Boolean,toggle: ()->Unit) {
    var time by remember { mutableLongStateOf(now()) }
    LaunchedEffect(ui.running) { while (ui.running) { time=now();delay(150) } }
    val old = ui.running && !ui.replay && ui.measuredAt>0 && time-ui.measuredAt>300_000_000
    val d = ui.depth?.takeIf { time-ui.depthAt<450_000_000 }
    Box(Modifier.fillMaxWidth().height(if(ui.running) 338.dp else 216.dp).clip(shape)
        .background(Brush.verticalGradient(listOf(panel,Color(0xff0c2026)))).border(1.dp,line,shape)) {
        val image = ui.image
        if(ui.running && (ui.preview!=null || ui.liveFrame!=null)) {
            LiveImages(ui,overlay,old)
        } else if (image==null) {
            Canvas(Modifier.fillMaxSize()) {
                for (i in -6..6) drawLine(line,Offset(size.width*.5f+i*size.width*.035f,size.height*.44f),
                    Offset(size.width*.5f+i*size.width*.24f,size.height),1.3f)
                for (q in listOf(.44f,.49f,.56f,.66f,.81f,.99f))
                    drawLine(line,Offset(0f,size.height*q),Offset(size.width,size.height*q),1.4f)
            }
            Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.CenterFocusWeak,null,Modifier.size(50.dp),green)
                Text(if (ui.running) "Hazırlanıyor…" else "Kamera beklemede",fontWeight=Bold,color=white)
            }
        } else {
            Image(image.asImageBitmap(),"Kaynak kare",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
            if (overlay) ui.overlay?.let {
                Image(it.asImageBitmap(),"Yüzey tahminleri",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
            }
        }
        Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
            Chip(if(old) "TAHMİN GECİKTİ" else ui.title,if(old) amber else white)
            Spacer(Modifier.weight(1f))
            if (!ui.capture && !ui.checkDepth) IconButton(onClick=toggle,modifier=Modifier.background(bg.copy(.82f),CircleShape)) {
                Icon(if(overlay) Icons.Rounded.Layers else Icons.Rounded.LayersClear,
                    if(overlay) "Maskeyi gizle" else "Maskeyi göster",tint=if(overlay) green else muted)
            }
        }
        Row(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
            val info = when {
                d != null -> d.status+(d.distanceM?.let { "  ≈ "+it.toDouble().value(" m") } ?: "")
                ui.depth!=null -> "Derinlik güncel değil"
                else -> ui.status
            }
            Chip(info,if(d?.distanceM!=null) coral else white)
        }
    }
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        if (!ui.capture) { Dot("Kaldırım",green); Dot("Taşıt yolu",coral) }
        if (ui.saved>0) Text("${ui.saved} / 90 kayıt",color=amber,fontSize=12.sp)
    }
}

@Composable private fun Metrics(s: Ui) = Block {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Text("Ölçümler",fontSize=16.sp,fontWeight=Bold,color=white,modifier=Modifier.weight(1f))
        Text(s.engine,color=green,fontSize=13.sp)
    }
    if (s.replay && s.steps>0) LinearProgressIndicator(progress={s.step.toFloat()/s.steps},modifier=Modifier.fillMaxWidth())
    Row { Stat("Model",s.infer.value(" ms"));Stat("İşlem",s.total.value(" ms"));Stat("Maske",s.frames.toString()) }
    if (!s.replay) {
        Row { Stat("Maske/sn",s.fps.value());Stat("Kamera/sn",s.cameraHz.value());Stat("Atlanan",s.dropped.toString()) }
        Row { Stat("Yaş",s.age.value(" ms"));Stat("Yaş P95",s.p95.value(" ms"));Stat("Derinlik/sn",s.depthHz.value()) }
    }
    s.health?.let { h ->
        val thermal = listOf("Normal","Hafif","Orta","Yüksek","Kritik","Acil","Kapanma").getOrNull(h.thermal) ?: "—"
        Row { Stat("Bellek",h.pss.toString()+" MiB");Stat("Isı durumu",thermal);Stat("Pil",if(h.battery in 0..100) "%"+h.battery else "—") }
    }
    if (s.running && !s.replay && s.age==null && s.frames>0)
        Text("Sensör saati doğrulanamadı. Kare yaşı ölçülmedi.",fontSize=12.sp,color=amber)
}

@Composable private fun RowScope.Stat(label: String,value: String) {
    Column(Modifier.weight(1f)) {
        Text(label,color=muted,fontSize=12.sp)
        Text(value,color=white,fontWeight=Bold,fontSize=15.sp)
    }
}

@Composable private fun RowScope.Cell(text: String,w: Float=1f) {
    Text(text,modifier=Modifier.weight(w),fontSize=13.sp,color=white)
}

@Composable internal fun Block(body: @Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().clip(shape).background(panel).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(11.dp),content=body)
}

@Composable internal fun Toggle(title: String,hint: String,value: Boolean,change: (Boolean)->Unit) {
    Row(modifier=Modifier.toggleable(value,role=Role.Switch,onValueChange=change).heightIn(min=50.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title,fontSize=15.sp,color=white)
            Text(hint,fontSize=14.sp,color=muted)
        }
        Switch(checked=value,onCheckedChange=null)
    }
}

@Composable internal fun Choice(value: String,options: List<String>,onPick: (Int)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).clickable(role=Role.Button,onClickLabel="Seçenekleri göster") { open=true }.heightIn(min=52.dp).padding(13.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Text(value,color=green,fontSize=15.sp,modifier=Modifier.weight(1f))
            Icon(Icons.Rounded.ExpandMore,null,tint=muted)
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false}) {
            options.forEachIndexed { i, item -> DropdownMenuItem(text={Text(item)},onClick={onPick(i);open=false}) }
        }
    }
}

@Composable private fun Dot(text: String,color: Color) {
    Row(verticalAlignment=Alignment.CenterVertically) {
        Spacer(Modifier.size(9.dp).background(color,CircleShape))
        Text("  "+text,color=muted,fontSize=12.sp)
    }
}

@Composable private fun Chip(label: String,color: Color) {
    Text(label,modifier=Modifier.clip(CircleShape).background(bg.copy(.88f)).padding(horizontal=12.dp,vertical=7.dp),
        fontWeight=Bold,fontSize=12.sp,color=color)
}

@Composable private fun RowScope.Tab(text: String,icon: ImageVector,on: Boolean,click: ()->Unit) {
    Row(Modifier.weight(1f).clip(shape).background(if(on) line else Color.Transparent)
        .clickable(onClick=click).height(46.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
        val color = if(on) green else muted
        Icon(icon,null,Modifier.size(19.dp),color)
        Text(text,modifier=Modifier.padding(start=7.dp),fontWeight=Bold,color=color,fontSize=14.sp)
    }
}

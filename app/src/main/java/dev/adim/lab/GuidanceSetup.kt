package dev.adim.lab

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.*
import dev.adim.lab.feedback.*
import dev.adim.lab.route.RouteSetup
import kotlin.math.roundToInt

@Composable internal fun SettingsPage(p:Preferences,save:(Preferences)->Unit,objects:Boolean,stage:(()->Unit)?,go:(Screen)->Unit) {
    val vibrates=LocalContext.current.let { ctx -> remember { ctx.getSystemService(android.os.Vibrator::class.java)?.hasVibrator()==true } }
    Column {
        if(stage!=null) MenuLink(stringResource(R.string.stage),stringResource(R.string.stage_note),stage)
        Switcher(stringResource(R.string.set_speech),stringResource(R.string.set_speech_note),p.speech) { save(p.copy(speech=it)) }
        if(objects) Switcher(stringResource(R.string.set_names),stringResource(R.string.set_names_note),p.names) { save(p.copy(names=it)) }
        val ctx=LocalContext.current
        val reader=remember { mutableStateOf<Reader?>(null) }
        DisposableEffect(Unit) { onDispose { reader.value?.close() } }
        Column(Modifier.padding(horizontal=24.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.set_rate),fontWeight=Bold,fontSize=24.sp,lineHeight=30.sp,modifier=Modifier.semantics { heading() })
            val sample=stringResource(R.string.rate_sample)
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                for((r,name) in rates) {
                    val on=r==p.rate
                    Box(Modifier.weight(1f).heightIn(min=80.dp).background(if(on) tactile else ink).border(3.dp,tactile)
                        .selectable(on,role=Role.RadioButton) {
                            save(p.copy(rate=r))
                            // The new speed is heard at once.
                            reader.value?.close()
                            reader.value=Reader(ctx,r).also { it.say(sample) }
                        },contentAlignment=Alignment.Center) {
                        Text(stringResource(name),color=if(on) ink else tactile,fontWeight=Bold,fontSize=22.sp)
                    }
                }
            }
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        MenuLink(stringResource(R.string.voice_pick),stringResource(R.string.voice_pick_note)) { go(Screen.VOICE) }
        Switcher(stringResource(R.string.set_ask),stringResource(R.string.set_ask_note),p.ask) { save(p.copy(ask=it)) }
        Switcher(stringResource(R.string.set_vibration),stringResource(if(vibrates) R.string.set_vibration_note else R.string.set_vibration_none),p.vibration) { save(p.copy(vibration=it)) }
        Column(Modifier.padding(horizontal=24.dp,vertical=16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.set_width),fontWeight=Bold,fontSize=24.sp,lineHeight=30.sp,modifier=Modifier.semantics { heading() })
            Text(stringResource(R.string.set_width_note),fontSize=20.sp,lineHeight=26.sp)
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                for(w in widthsCm) {
                    val on=w==p.width
                    val label=stringResource(R.string.cm,w)
                    Box(Modifier.weight(1f).heightIn(min=80.dp).background(if(on) tactile else ink).border(3.dp,tactile)
                        .selectable(on,role=Role.RadioButton) { save(p.copy(width=w)) }.semantics { contentDescription=label },contentAlignment=Alignment.Center) {
                        Text("$w",Modifier.clearAndSetSemantics {},color=if(on) ink else tactile,fontWeight=Bold,fontSize=26.sp)
                    }
                }
            }
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
        MenuLink(stringResource(R.string.set_intro),stringResource(R.string.set_intro_note)) { go(Screen.WELCOME) }
        MenuLink("Geliştirici araçları",stringResource(R.string.set_tools_note)) { go(Screen.TOOLS) }
        Text("Adım ${BuildConfig.VERSION_NAME}",Modifier.padding(24.dp),fontSize=20.sp)
    }
}

@Composable internal fun ToolsPage(p:Preferences,observer:(Boolean)->Unit,go:(Screen)->Unit,compare:()->Unit,camera:()->Unit,objects:Boolean,calibrated:Boolean,pick:(Model)->Unit,small:(Boolean)->Unit,advanced:(Boolean)->Unit,experiment:()->Unit,speed:()->Unit,depthCheck:(()->Unit)?,near:(()->Unit)?,pair:(()->Unit)?,walk:(()->Unit)?,field:()->Unit) {
    MenuLink("Sonuçlar","Geçmiş ölçümler, analiz ve ZIP raporu") { go(Screen.HISTORY) }
    Switcher("Gözlemci ekranı","Yürürken işaret düğmelerini ve ölçümleri gösterir.",p.observer,observer)
    MenuLink("Canlı kamerayı aç","Yol ve kaldırım tahmini. Engel uyarısı yok.",camera)
    MenuLink("Modelleri karşılaştır","Tek kayıtta beş model, 30 saniye",compare)
    if(objects) MenuLink("İnsan ve araç tanıma","Kamerada kutu içinde gösterir. Uyarı vermez.") { go(Screen.OBJECTS) }
    if(near!=null) MenuLink("Rota deneyi","GPX dosyası veya adresle rota izle.") { go(Screen.PLAN) }
    MenuLink("Yön sesini ayarla",stringResource(R.string.prototype_direction_sound)) { go(Screen.AUDIO) }
    if(calibrated) MenuLink("Kişisel ses deneyi","Sana uygun sesleri karşılaştır.") { go(Screen.STUDY) }
    Column(Modifier.padding(horizontal=24.dp,vertical=14.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.prototype_model),color=MaterialTheme.colorScheme.primary)
        ModelPicker(p.model,pick)
        if(p.model==Model.SWIFT) Block { SwiftOption(p.smallSwift,small) }
    }
    MenuLink("Telefon hız testi","Araştırma modelini CPU, XNNPACK ve NNAPI ile ölç. Kamera açılmaz.",go=speed)
    if(depthCheck!=null) MenuLink("AR derinlik testi","Ham ve işlenmiş veriyi karşılaştır. Model, ses ve fotoğraf kaydı kapalı.",go=depthCheck)
    if(near!=null) {
        var ask by remember { mutableStateOf(false) }
        MenuLink("Engel uyarısı denemesi","Park sensörü gibi yaklaştıkça sıklaşan bip verir, 1 metrede \"Dur\" der. Deneyseldir.") { ask=true }
        if(ask) AlertDialog(onDismissRequest={ask=false},title={Text("Engel uyarısı denemesi")},
            text={Text("Gören bir gözlemciyle, boş ve trafiğe kapalı bir alanda dene. Uygulama engelleri kaçırabilir. Uyarı gelmemesi yolun boş olduğunu göstermez. Görüntü kaydedilmez, derinlik noktaları tablette kalır.")},
            confirmButton={Button(onClick={ask=false; near()}) { Text("Gözlemciyle başlat") }},
            dismissButton={TextButton(onClick={ask=false}) { Text("Vazgeç") }})
    }
    if(pair!=null) {
        var ask by remember { mutableStateOf(false) }
        MenuLink("Derinlik karşılaştırması","ARCore ve tek kamera derinliğini aynı anda ölçer. Uyarıyı yalnız ARCore verir.") { ask=true }
        if(ask) AlertDialog(onDismissRequest={ask=false},title={Text("Derinlik karşılaştırması")},
            text={Text("Masaya ve duvara 2 metre, 1,5 metre ve 1 metrede dur. Tableti yavaşça sağa sola kaydır ve ekrandaki düğmeyle mesafeyi işaretle. Görüntü kaydedilmez, derinlik noktaları tablette kalır. Gören bir gözlemciyle dene. Uyarı gelmemesi yolun boş olduğunu göstermez.",
                modifier=Modifier.verticalScroll(rememberScrollState()))},
            confirmButton={Button(onClick={ask=false; pair()}) { Text("Ölçümü başlat") }},
            dismissButton={TextButton(onClick={ask=false}) { Text("Vazgeç") }})
    }
    if(walk!=null) MenuLink("Rota ve tarama denemesi","Dönüşleri ve yakın engeli sesle bildirir. Açık tarafı yalnız ekranda gözlemciye gösterir.",go=walk)
    MenuLink("Saha testini başlat","Sadece engel uyarısı. Ses tehlikenin geldiği tarafı bildirir. ARCore gerekir.",go=field)
    MenuLink("Saha ayarları","Ses, titreşim ve hızlandırma seçenekleri.") { advanced(true) }
    MenuLink("Canlı test ve kayıtlar","Kamera, derinlik, gözlemci işaretleri, kayıtları oynatma ve silme.") { advanced(false) }
    MenuLink("İşlem deneyleri","Hızlandırmayı veya tek kameradan derinlik tahminini dene.",go=experiment)
}

@Composable internal fun StartConfirmation(ar:ArStatus,mono:Boolean=false,
                                         ready:Boolean=true,cancel:()->Unit,accept:()->Unit) {
    AlertDialog(onDismissRequest=cancel,title={Text(if(mono) "Derinlik ölçümü" else "Gözetimli yönlendirme")},
        text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.prototype_model),color=MaterialTheme.colorScheme.primary,fontWeight=Bold)
            Text(if(mono) "Bu deneyde ok, çift ton ve dönüş anonsu kapalı." else stringResource(R.string.prototype_safety))
            if(ar==ArStatus.INSTALL) Text("Google Play AR hizmeti kurulmalı veya güncellenmeli.")
            if(!mono) Text("Yaklaşık 1,5 metrede bip başlar, 1 metrede \"Dur\" denir. Görüntü kaydedilmez, derinlik noktaları tablette kalır.")
            if(!mono) {
                Text("Derinlik desteği başlangıçta kontrol edilir.")
                val ctx=LocalContext.current
                val low by produceState(dev.adim.lab.feedback.quiet(ctx)) {
                    while(true) { kotlinx.coroutines.delay(500); value=dev.adim.lab.feedback.quiet(ctx) }
                }
                if(low) Text(stringResource(R.string.low_volume_note),fontWeight=Bold,color=MaterialTheme.colorScheme.error)
            }
            Text("Gören bir gözlemciyle, trafiğe kapalı alanda sabit durarak dene. Uygulama engelleri kaçırabilir. Yola çıkma.",color=MaterialTheme.colorScheme.tertiary)
        }},
        confirmButton={Button(enabled=ready,onClick=accept) { Text(if(ready) "Gözlemciyle başlat" else "GPS bekleniyor") }},
        dismissButton={TextButton(onClick=cancel){Text("Vazgeç")}})
}

@Composable internal fun RoutePage(p:Preferences,experiment:Boolean,ar:ArStatus,live:StartLive) {
    val ctx=LocalContext.current
    val hasOutdoor=remember { ctx.assets.list("models")?.contains("outdoor-238.onnx")==true }
    var runtime by remember { mutableStateOf(if(experiment) dev.adim.lab.model.RuntimeMode.CPU else dev.adim.lab.model.RuntimeMode.XNN) }
    var mono by remember { mutableStateOf(false) }
    var outdoor by remember { mutableStateOf(hasOutdoor) }
    var gps by remember { mutableStateOf(!experiment) }
    var reroute by remember { mutableStateOf(false) }
    var route by remember { mutableStateOf<FootRoute?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val ready=!gps || route!=null
    if(confirm) StartConfirmation(ar,mono,ready,{confirm=false}) {
        confirm=false
        if(ready) live(Model.LIVE,true,false,false,p.guidance(ctx,route.takeIf { gps },reroute,mono,outdoor).copy(runtime=runtime))
    }
    Text(stringResource(R.string.prototype_model),color=MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.prototype_safety),color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(experiment) Block {
        Text("Yalnızca bu oturum için",fontWeight=Bold)
        RuntimePicker(runtime,Model.LIVE) { runtime=it }
        Toggle("Tek kameradan derinlik","AR noktalarını kullanır. Ok, yön sesi ve dönüş anonsu kapalıdır.",mono) { mono=it }
        if(mono && hasOutdoor) {
            val variants=listOf("Dış mekân · 238 × 238","Göreli derinlik · 8 bit")
            Choice(variants[if(outdoor) 0 else 1],variants) { outdoor=it==0 }
            Text(if(outdoor) "Kameranın orta alanını ölçer." else "Tam görüntüden tahmin eder.",fontSize=14.sp)
        }
        Toggle("GPS ile rota izle","Deneye hedef ve konum ekler.",gps) {
            route=null; reroute=false; gps=it
        }
    }
    if(gps) Block {
        Text("Yürüyüş rotası",fontWeight=Bold,fontSize=18.sp)
        Text("Hedefini söyle, yaz veya GPX rota dosyası seç. Başlamak için konumun ve rota başlangıcı eşleşmeli.")
        RouteSetup { if(it==null) reroute=false; route=it }
        if(route?.onlineTarget!=null) Toggle("Otomatik rota yenile",
            "Rotadan uzaklaşırsan konum ve hedef FOSSGIS sunucusuna tekrar gönderilir.",reroute) { reroute=it }
    }
    Button(onClick={confirm=true},enabled=ready,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {
        Text(if(gps) "Rotayı başlat" else "Deneyi başlat",fontWeight=Bold,fontSize=17.sp)
    }
}

@Composable internal fun WalkPage(p:Preferences,live:StartLive) {
    var gps by remember { mutableStateOf(true) }
    var route by remember { mutableStateOf<FootRoute?>(null) }
    var ask by remember { mutableStateOf(false) }
    val ready=!gps || route!=null
    if(ask) AlertDialog(onDismissRequest={ask=false},title={Text("Rota ve tarama denemesi")},
        text={Text("Gören bir gözlemciyle, trafiğe kapalı ve boş bir alanda dene. Uygulama engelleri kaçırabilir. Uyarı gelmemesi yolun boş olduğunu göstermez. Dönüş anonsu yolun geçilebilir olduğu anlamına gelmez.",
            modifier=Modifier.verticalScroll(rememberScrollState()))},
        confirmButton={Button(enabled=ready,onClick={
            ask=false
            live(Model.LIVE,true,false,false,FieldOptions(settings=p.corridor,route=route.takeIf { gps },
                compareDepth=true,previewAR=true,nearTest=true,scanTest=true))
        }) { Text("Gözlemciyle başlat") }},
        dismissButton={TextButton(onClick={ask=false}) { Text("Vazgeç") }})
    Text("Engel uyarısı her zaman önce gelir ve rota konuşmasını keser. Açık taraf sesle söylenmez.")
    Block {
        Toggle("GPS rotası","Kapalıysa yalnız engel uyarısı ve tarama çalışır.",gps) { gps=it; route=null }
        if(gps) RouteSetup { route=it }
    }
    Button(onClick={ask=true},enabled=ready,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {
        Text(if(gps) "Rotayı başlat" else "Taramayı başlat",fontWeight=Bold,fontSize=17.sp)
    }
}

/** The measuring tape is the reference, so the observer marks the real distance. */
@Composable internal fun PlacePanel(status:String?,mark:(String)->Unit) = Block {
    Text("Metreyle ölç, durunca işaretle",fontWeight=Bold,fontSize=18.sp)
    for((code,name) in listOf("TABLE" to "Masa","WALL" to "Duvar"))
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            for((cm,label) in listOf(200 to "2 m",150 to "1,5 m",100 to "1 m"))
                OutlinedButton(onClick={ mark("at:${code}_$cm") },modifier=Modifier.weight(1f).heightIn(min=56.dp)
                    .semantics { contentDescription="$name $label" },contentPadding=PaddingValues(4.dp)) { Text("$name $label") }
        }
    Text(status ?: "İkinci ölçüm hazırlanıyor…",color=MaterialTheme.colorScheme.onSurfaceVariant)
}

/** For the sighted observer. TalkBack must not turn the silent result into spoken guidance. */
@Composable internal fun ScanPanel(scan:ScanResult?,mark:(String)->Unit) {
    val c=MaterialTheme.colorScheme
    var open by remember { mutableStateOf(emptySet<Side>()) }
    fun at(angle:Int?)=angle?.let { " (${kotlin.math.abs(it)}°)" } ?: ""
    Block {
        Text("Tarama · Yalnız gözlemci için",fontWeight=Bold,fontSize=18.sp)
        Column(Modifier.clearAndSetSemantics { contentDescription="Tarama sonucu sesli bildirilmez" }) {
            Text(scan?.message ?: "Dur uyarısı gelince tarama başlar. Olduğun yerde önce sola, sonra sağa 90 derece dön.",fontSize=20.sp,fontWeight=Bold,
                color=if(scan?.open.isNullOrEmpty()) c.onSurface else c.primary)
            if(scan!=null) Text("Sol: ${scan.left.label}${at(scan.leftAngle)} · Orta: ${scan.centre.label} · Sağ: ${scan.right.label}${at(scan.rightAngle)}",color=c.onSurfaceVariant)
        }
        Text("Başlangıçtaki yöne göre gerçekte açık olan tarafları seç, sonra kaydet.",color=c.onSurfaceVariant,fontSize=14.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            for((side,name) in listOf(Side.LEFT to "Sol",Side.CENTRE to "Orta",Side.RIGHT to "Sağ"))
                FilterChip(selected=side in open,onClick={ open=if(side in open) open-side else open+side },label={Text(name)})
        }
        OutlinedButton(onClick={
            mark("truth:"+Side.entries.filter { it in open }.joinToString("+") { it.name }.ifEmpty { "NONE" })
            open=emptySet()
        },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(if(open.isEmpty()) "Hepsi kapalı · Kaydet ve yeniden tara" else "Kaydet ve yeniden tara") }
    }
}

@Composable private fun ToneControl(title:String,display:String,value:Float,range:ClosedFloatingPointRange<Float>,
                                   steps:Int=0,adjust:(Float)->Unit) {
    Text("$title · $display")
    Slider(value,adjust,modifier=Modifier.semantics { contentDescription=title; stateDescription=display },
        valueRange=range,steps=steps)
}

@Composable internal fun Calibration(initial:SoundProfile,save:(SoundProfile)->Unit) {
    val colors=MaterialTheme.colorScheme
    var p by remember { mutableStateOf(initial) }
    val tones=remember(p) { Tones(p) }
    DisposableEffect(tones) { onDispose { tones.close() } }
    val options=listOf("Sol","Orta","Sağ")
    val angles=listOf(-30,0,30)
    var order by remember { mutableStateOf<List<Int>>(emptyList()) }
    var step by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var heard by remember { mutableStateOf(false) }
    val active=step<order.size
    var details by remember { mutableStateOf(false) }
    fun play(i:Int) {
        failed=runCatching { tones.play(0,angles[i]) }.isFailure
        heard=!failed
    }
    fun adjust(updated:SoundProfile) {
        p=updated.copy(calibrated=false)
        order=emptyList()
        score=0
        step=0
        heard=false
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Oturarak ve düşük sesle başla. Altı sesin hangi yönden geldiğini seç. Altısını da doğru bilirsen çift tonu açabilirsin. Kulaklık veya hoparlör değişirse testi tekrarla.")
        if(!active) Block {
            Toggle("İnce ayarlar","Sesleri ayırt etmekte zorlanırsan değiştir.",details) { details=it }
            if(details) {
                ToneControl("Sesin inceliği", "${p.frequency} Hz",p.frequency.toFloat(),400f..1100f,6) { adjust(p.copy(frequency=it.roundToInt())) }
                ToneControl("Sağ ve sol ayrımı","%${(p.spread*100).roundToInt()}",p.spread,.4f..1f) { adjust(p.copy(spread=it)) }
                ToneControl("İki sinyal arası süre","${p.intervalMs} ms",p.intervalMs.toFloat(),300f..1600f) { adjust(p.copy(intervalMs=it.roundToInt())) }
                ToneControl("Döndükçe sesin incelmesi","%${(p.pitchRange*100).roundToInt()}",p.pitchRange,.1f.. .7f) { adjust(p.copy(pitchRange=it)) }
                ToneControl("Ses düzeyi","%${(p.volume*100).roundToInt()}",p.volume,.1f.. .9f) { adjust(p.copy(volume=it)) }
            }
            Text("Ön dinleme",color=colors.primary)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                options.forEachIndexed { i,s -> OutlinedButton(onClick={play(i)}) { Text(s) } }
            }
        }
        if(failed) Text("Ses çalınamadı. Ses çıkışını kontrol edin.",color=colors.error)
        if(active) Block {
            Text("Ses ${step+1} / 6 · Nereden geldi?",fontSize=20.sp,fontWeight=Bold)
            Button(onClick={play(order[step])},modifier=Modifier.fillMaxWidth()) { Text(if(heard) "Tekrar dinle" else "Sesi dinle") }
            options.forEachIndexed { i,s ->
                OutlinedButton(onClick={
                    if(!heard || step>=order.size) return@OutlinedButton
                    if(i==order[step]) score++
                    heard=false
                    step++
                    if(step==order.size) p=p.copy(calibrated=score==order.size)
                },enabled=heard,modifier=Modifier.fillMaxWidth()) { Text(s) }
            }
            TextButton(onClick={adjust(p)}) { Text("Testi iptal et") }
        } else {
            if(step==6) Text("Sonuç $score / 6 · "+if(p.calibrated) "Çift ton etkinleştirilebilir." else "Ayarı değiştirip tekrar deneyin.",
                color=if(p.calibrated) colors.primary else colors.tertiary)
            Button(onClick={
                step=0; score=0; heard=false
                order=listOf(0,0,1,1,2,2).shuffled()
            },modifier=Modifier.fillMaxWidth()) { Text("6 sesle yön testi") }
            OutlinedButton(onClick={save(p)},modifier=Modifier.fillMaxWidth()) {
                Text(if(p.calibrated) "Kaydet ve çift tonu aç" else "Kaydet · Çift ton kapalı")
            }
            if(p.calibrated) TextButton(onClick={save(p.copy(calibrated=false))}) { Text("Çift tonu kapat") }
        }
        Spacer(Modifier.height(12.dp))
    }
}

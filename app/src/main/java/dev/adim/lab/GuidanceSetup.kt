package dev.adim.lab

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.*
import dev.adim.lab.feedback.*
import dev.adim.lab.route.RouteSetup
import kotlin.math.roundToInt

@Composable
internal fun GuidanceSetup(error:String?,live:(Model?,Boolean,Boolean,Boolean,FieldOptions)->Unit,exit:()->Unit) {
    val ctx=LocalContext.current
    val palette=MaterialTheme.colorScheme
    var model by remember { mutableStateOf(Model.PP) }
    var gps by remember { mutableStateOf(false) }
    var reroute by remember { mutableStateOf(false) }
    var accelerated by remember { mutableStateOf(false) }
    var mono by remember { mutableStateOf(false) }
    val hasOutdoor=remember { ctx.assets.list("models")?.contains("outdoor-238.onnx")==true }
    var outdoor by remember { mutableStateOf(hasOutdoor) }
    val eightAvailable=remember { ctx.assets.list("models")?.contains("walk8.onnx")==true }
    var eight by remember { mutableStateOf(false) }
    var compact by remember { mutableStateOf(false) }
    var route by remember { mutableStateOf<FootRoute?>(null) }
    var speech by remember { mutableStateOf(true) }
    var width by remember { mutableIntStateOf(1) }
    var profile by remember { mutableStateOf(loadProfile(ctx)) }
    var tune by remember { mutableStateOf(false) }
    var study by remember { mutableStateOf(false) }
    var proposed by remember { mutableStateOf<SoundProfile?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val widths=listOf(46,56,66,76)
    fun back() {
        if(tune || study) { tune=false; study=false; proposed=null } else exit()
    }
    BackHandler { back() }
    if(confirm) AlertDialog(onDismissRequest={confirm=false},
        title={Text("Gözetimli yön deneyi")},
        text={Text(if(mono) "Deneysel derinlik ölçümü. Ok, yön sesi ve dönüş anonsu kapalı. Gören bir gözlemciyle trafiğe kapalı alanda sabit durarak ölçün. Bu sürüm tehlikeleri kaçırabilir."
            else "Gören bir gözlemciyle trafiğe kapalı alanda, önce sabit durarak deneyin. Ok ve çift ton yön önerisidir. Yola çıkmayın. Bu sürüm tehlikeleri kaçırabilir.\n\nTek ton ve titreşim uyarı verir. Yön belirsizleşirse ok ve çift ton kesilir.")},
        dismissButton={TextButton(onClick={confirm=false}){Text("Vazgeç")}},
        confirmButton={TextButton(enabled=!gps || route!=null,onClick={
            confirm=false
            val activeRoute=if(gps) route ?: return@TextButton else null
            live(model,true,accelerated,false,FieldOptions(feedback=Feedback(speech,true,true),
                settings=Settings(widths[width]/100f),guiding=true,route=activeRoute,profile=profile,
                reroute=reroute && activeRoute?.onlineTarget!=null,monocular=mono,walk8=eight,
                outdoor=mono && outdoor,compact=eight && compact))
        }) { Text(if(gps && route==null) "GPS bekleniyor" else "Gözlemciyle başlat") }})
    Column(Modifier.fillMaxSize().background(palette.background).safeDrawingPadding().padding(horizontal=18.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(if(tune || study) "Ses ayarı" else "Yön deneyi",fontWeight=Bold,fontSize=23.sp,
                modifier=Modifier.weight(1f).semantics { heading() })
            TextButton(onClick={back()}) { Text(if(tune || study) "Geri" else "Ana ekran") }
        }
        if(study) {
            ListeningPanel(profile,{ proposed=it; study=false; tune=true },{
                profile=profile.copy(calibrated=false)
                storeProfile(ctx,profile)
                study=false
            })
            return@Column
        }
        if(tune) {
            Calibration(proposed ?: profile) { profile=it; storeProfile(ctx,it); proposed=null; tune=false }
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(13.dp)) {
            Text("Ok ve çift ton önerilen yönü gösterir. Tek ton merkezden gelir ve tehlikeyi bildirir.",
                color=palette.onSurfaceVariant)
            Block {
                Text("Model ve geçiş genişliği",fontWeight=Bold)
                if(eightAvailable) Toggle("SwiftNet R18","Mapillary · Sekiz yüzey",eight) {
                    eight=it; model=Model.PP; accelerated=false
                }
                if(!eight) {
                    Choice(model.title,Model.entries.map { it.title }) { model=Model.entries[it] }
                    Text(model.description,fontSize=14.sp)
                } else {
                    val sizes=listOf("512 × 512 · Ayrıntı","384 × 384 · Düşük yük")
                    Choice(sizes[if(compact) 1 else 0],sizes) { compact=it==1 }
                    Text("Ek sınıflar geçiş izni vermez. 300 ms'den eski maskeler elenir.",fontSize=14.sp)
                }
                val labels=widths.map { "Gövde $it cm + 28 cm pay" }
                Choice(labels[width],labels) { width=it }
            }
            Block {
                Text("Yön sesi",fontWeight=Bold)
                Text(if(profile.calibrated) "Etkin · ${profile.frequency} Hz · ${profile.intervalMs} ms aralık"
                     else "Çift ton kapalı. Yönleri ayırt edebildiğinizi ses testinde doğrulayın. Ok ve engel uyarıları açık.",
                    color=if(profile.calibrated) palette.primary else palette.tertiary,fontSize=14.sp)
                OutlinedButton(onClick={route=null; reroute=false; tune=true},modifier=Modifier.fillMaxWidth()) {
                    Text("Sesi ayarla ve dene",color=palette.primary)
                }
                if(profile.calibrated) OutlinedButton(onClick={route=null; reroute=false; study=true},modifier=Modifier.fillMaxWidth()) {
                    Text("Kişisel ses deneyi")
                }
                Toggle("Türkçe konuşma","Engel ve rota durumu",speech) { speech=it }
            }
            Block {
                Toggle("GPS ile rota izle","Kapalıyken yalnızca kamera ve derinlik kullanılır",gps) {
                    reroute=false
                    route=null
                    gps=it
                }
                if(gps) RouteSetup { if(it==null) reroute=false; route=it }
                if(gps && route?.onlineTarget!=null) Toggle("Otomatik rota yenile",
                    "Kalıcı sapmada konum ve hedef FOSSGIS sunucusuna yeniden gönderilir.",reroute) { reroute=it }
            }
            Block {
                Text("İşlem deneyleri",fontWeight=Bold)
                if(!eight) Toggle("Donanım hızlandırma","NNAPI deneyi · PP ve YOLO iki aşamalı. Destek cihaza bağlı.",accelerated) { accelerated=it }
                Toggle("Tek kameradan derinlik","Depth Anything V2 ve AR noktaları. Yalnız ölçüm, ok ve çift ton kapalı.",mono) { mono=it }
                if(mono && hasOutdoor) {
                    val variants=listOf("Outdoor · 238 × 238","Göreli · 8 bit")
                    Choice(variants[if(outdoor) 0 else 1],variants) { outdoor=it==0 }
                    Text(if(outdoor) "Merkez kare kırpılır. Dış mekân modeli AR noktalarına göre düzeltilir."
                        else "Tam görüntünün göreli derinliği AR noktalarıyla ölçeklenir.",fontSize=14.sp)
                }
            }
            Text("Deneysel · Geçiş güvenliğini garanti etmez. Yalnızca gözlemciyle kullanın.",color=palette.tertiary)
            Spacer(Modifier.height(8.dp))
        }
        error?.let { Text(it,color=palette.error) }
        Button(onClick={confirm=true},enabled=!gps || route!=null,
            modifier=Modifier.fillMaxWidth().padding(vertical=12.dp).heightIn(min=54.dp),shape=RoundedCornerShape(14.dp)) {
            Text(if(gps) "Rotalı deneyi başlat" else "Yerel deneyi başlat",fontWeight=Bold,fontSize=16.sp)
        }
    }
}

@Composable private fun Calibration(initial:SoundProfile,save:(SoundProfile)->Unit) {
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
        Text("Sabit durun. Kullanacağınız stereo çıkışla düşük ses düzeyinden başlayın. Ses çıkışı değişirse testi tekrarlayın.")
        if(!active) Block {
            Text("Perde · ${p.frequency} Hz")
            Slider(p.frequency.toFloat(),{ adjust(p.copy(frequency=it.roundToInt())) },valueRange=400f..1100f,steps=6)
            Text("Sağ ve sol ayrımı · %${(p.spread*100).roundToInt()}")
            Slider(p.spread,{ adjust(p.copy(spread=it)) },valueRange=.4f..1f)
            Text("Tekrar aralığı · ${p.intervalMs} ms")
            Slider(p.intervalMs.toFloat(),{ adjust(p.copy(intervalMs=it.roundToInt())) },valueRange=300f..1600f)
            Text("Açıya göre perde değişimi · %${(p.pitchRange*100).roundToInt()}")
            Slider(p.pitchRange,{ adjust(p.copy(pitchRange=it)) },valueRange=.1f.. .7f)
            Text("Uygulama ses düzeyi · %${(p.volume*100).roundToInt()}")
            Slider(p.volume,{ adjust(p.copy(volume=it)) },valueRange=.1f.. .9f)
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

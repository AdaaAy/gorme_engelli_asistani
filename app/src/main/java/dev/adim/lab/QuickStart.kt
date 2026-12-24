package dev.adim.lab

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.Model
import dev.adim.lab.data.*
import dev.adim.lab.feedback.Feedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun QuickStart(lab:Lab, ui:Ui, live:(Model?,Boolean,Boolean,Boolean,FieldOptions)->Unit, advanced:()->Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ask by rememberSaveable { mutableStateOf(false) }
    var setup by remember { mutableStateOf(false) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = exportId
        exportId = null
        if (uri!=null && id!=null) {
            exporting = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { writeReport(context,id,it) }
                    }
                    Toast.makeText(context,"ZIP kaydedildi",Toast.LENGTH_LONG).show()
                } catch (_:Exception) {
                    lab.message("ZIP yazılamadı. Test verileri telefonda duruyor. Başka bir klasör seçin.")
                } finally { exporting=false }
            }
        }
    }
    fun export(id:String) {
        exportId=id
        try { saveZip.launch("Adim-$id.zip") }
        catch (_:android.content.ActivityNotFoundException) {
            exportId=null
            lab.message("Dosya seçici açılamadı. Sonuçları USB ile alabilirsiniz.")
        }
    }
    val scroll = rememberScrollState()
    var history by remember { mutableStateOf<List<SavedRun>>(emptyList()) }
    val completed by completedRuns.collectAsState()
    LaunchedEffect(ui.written,ui.running,ui.saving,completed,setup) {
        scroll.scrollTo(0)
        if (ui.running) setup=false
        if (!setup && !ui.running && !ui.saving) history=withContext(Dispatchers.IO) { sessionHistory(context) }
    }
    if(setup && !ui.running && !ui.saving) {
        GuidanceSetup(ui.error,live) { setup=false }
        return
    }
    BackHandler(enabled=ui.running || ui.saving || exporting) { if(ui.running) lab.stop() }
    if (ask) AlertDialog(
        onDismissRequest={ask=false}, title={Text("30 saniyelik kamera kaydı")},
        text={ Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("En fazla 90 fotoğraf telefonda kalır. ARCore seçerseniz kamera pozu ve 3B noktalar da kaydedilir. Yüz ve plaka içermeyen izinli bir alan seçin. Kayıtları siz silebilirsiniz.")
            Spacer(Modifier.height(8.dp))
            Text("Kayıt bitince dört model sırayla çalışır. Uygulamayı açık tutun. Otomatik yükleme yok.")
            Spacer(Modifier.height(12.dp))
            Button(onClick={
                ask=false
                live(null,false,false,true,FieldOptions(quickCapture=true))
            },modifier=Modifier.fillMaxWidth()) { Text("Yalnız kamera ile kaydet") }
            Text("ARCore gerekmez. Derinlik ölçülmez.",fontSize=13.sp)
            OutlinedButton(onClick={
                ask=false
                live(null,true,false,true,FieldOptions(quickCapture=true))
            },modifier=Modifier.fillMaxWidth()) { Text("ARCore ile kaydet") }
        } },
        confirmButton={},
        dismissButton={TextButton(onClick={ask=false}) { Text("Vazgeç") }}
    )
    Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(horizontal=18.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.Route,null,Modifier.size(29.dp),colors.primary)
            Text(" Adım",fontSize=25.sp,fontWeight=Bold)
            Text("  LAB",fontSize=13.sp,letterSpacing=2.sp,fontWeight=Bold,color=colors.primary)
            Spacer(Modifier.weight(1f))
            if (!ui.running && !ui.saving) TextButton(onClick=advanced,enabled=!exporting) {
                Icon(Icons.Rounded.Tune,null,Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Gelişmiş")
            } else Text(if (ui.replay) "KARŞILAŞTIRMA" else if (ui.capture) "KAYIT" else if(ui.guiding) "YÖN DENEYİ" else "SAHA",
                color=colors.primary,fontWeight=Bold,fontSize=13.sp)
        }
        Column(Modifier.weight(1f).verticalScroll(scroll),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            ui.error?.let { Text(it,color=colors.error) }
            when {
                ui.saving || exporting -> Block {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if(exporting) "ZIP hazırlanıyor…" else "Kaydediliyor… Uygulamayı açık tutun.")
                }
                ui.running && ui.guiding -> GuidancePanel(ui,lab::mark)
                ui.running -> Running(ui)
                else -> {
                    ui.written?.let { id -> Receipt(ui) { export(id) } }
                    Action(Icons.Rounded.Radar,"Canlı engel uyarıları",
                        stringResource(R.string.prototype_live_description),
                        "Saha testini başlat",true) {
                        live(Model.LIVE,true,false,false,FieldOptions(feedback=Feedback(true,true,true),accessible=true))
                    }
                    Action(Icons.Rounded.Compare,"Aynı sahne, dört model",
                        "30 saniye kaydedin. PIDNet, PP, YOLO ve SwiftNet aynı kareleri işlesin. ARCore isteğe bağlı.",
                        "Dört modeli karşılaştır",false) { ask=true }
                    OutlinedButton(onClick={setup=true},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),
                        shape=RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Explore,null,tint=colors.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Yön deneyi · GPS ve ses",color=colors.primary,fontWeight=Bold,fontSize=16.sp)
                    }
                    Text("Yalnızca gözetimli test yapın. Sessizlik, yolun açık olduğu anlamına gelmez.",
                        color=colors.tertiary,fontSize=14.sp,lineHeight=20.sp)
                    HorizontalDivider(color=colors.outlineVariant)
                    Text("Test geçmişi",fontSize=19.sp,fontWeight=Bold,modifier=Modifier.semantics { heading() })
                    Text(if(history.isEmpty()) "Kaydedilen sonuçlar burada görünür. Test için USB bağlantısı gerekmez."
                         else "Sonuçları sonradan USB ile alabilir veya görüntü içermeyen ZIP dosyasını kaydedebilirsiniz.",
                        fontSize=14.sp,lineHeight=20.sp,color=colors.onSurfaceVariant)
                    history.forEach { run ->
                        HistoryRow(run,{ lab.start(null,false,false,false,run.clip) }) { export(run.id) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (ui.running) Button(onClick={lab.stop()},modifier=Modifier.fillMaxWidth().padding(vertical=12.dp).heightIn(min=56.dp),
            shape=RoundedCornerShape(16.dp), colors=ButtonDefaults.buttonColors(containerColor=colors.error,contentColor=colors.background)) {
            Icon(Icons.Rounded.Stop,null)
            Text(if (ui.replay) "Karşılaştırmayı durdur" else "Durdur ve kaydet",fontSize=17.sp,fontWeight=Bold)
        }
    }
}

@Composable private fun Action(icon:ImageVector,title:String,detail:String,label:String,primary:Boolean,click:()->Unit) {
    val colors=MaterialTheme.colorScheme
    Block {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            Icon(icon,null,Modifier.size(25.dp),colors.primary)
            Text(title,fontWeight=Bold,fontSize=19.sp,modifier=Modifier.semantics { heading() })
        }
        Text(detail,fontSize=15.sp,lineHeight=21.sp,color=colors.onSurfaceVariant)
        val modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)
        val shape=RoundedCornerShape(14.dp)
        if(primary) Button(onClick=click,modifier=modifier,shape=shape) {
            Icon(Icons.Rounded.PlayArrow,null)
            Text(label,fontWeight=Bold,fontSize=16.sp)
        } else OutlinedButton(onClick=click,modifier=modifier,shape=shape,border=BorderStroke(1.dp,colors.primary)) {
            Text(label,fontWeight=Bold,fontSize=16.sp,color=colors.primary)
        }
    }
}

@Composable private fun Running(ui:Ui) {
    val colors=MaterialTheme.colorScheme
    when {
        ui.capture -> {
            Text(if(ui.image==null) "Kamera bekleniyor…" else "Kalan süre · ${(30-ui.elapsed).coerceAtLeast(0)} sn",
                fontSize=24.sp,fontWeight=Bold)
            LinearProgressIndicator(progress={ (ui.elapsed/30f).coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth())
            if (ui.rgbOnly) Text("Yalnız kamera · Derinlik ve engel uyarısı kapalı")
            Preview(ui,false) {}
            Text("Kayıt bitince karşılaştırma kendiliğinden başlar. Erken durdurursanız kaydı geçmişten seçebilirsiniz.")
        }
        ui.replay -> {
            Text(ui.title,fontSize=24.sp,fontWeight=Bold)
            LinearProgressIndicator(progress={ ui.step.toFloat()/ui.steps.coerceAtLeast(1) },modifier=Modifier.fillMaxWidth())
            Text("${ui.step} / ${ui.steps} kare · ${ui.results.size} / ${Model.entries.size} model tamamlandı")
            Text(ui.status,color=colors.primary)
            Text("Kamera kapalı. Sonuçlar kaydedilene kadar uygulamayı açık tutun.")
            Times(ui)
        }
        else -> {
            FieldPanel(ui)
            Text("${ui.elapsed} sn · ${ui.frames} kare işlendi. Bitirmek için aşağıdaki düğmeye dokunun.")
            ui.feedback?.let { Text(it,color=colors.onSurfaceVariant) }
        }
    }
    if (!ui.replay && !ui.rgbOnly && !ui.hasDepth) Text("Derinlik bekleniyor. Telefonu yavaşça yana hareket ettirin.",color=colors.tertiary)
    ui.quality?.issue?.let { Text(it,color=colors.tertiary) }
}

@Composable private fun Receipt(ui:Ui,export:()->Unit) {
    val colors=MaterialTheme.colorScheme
    Block {
        Text("Sonuçlar kaydedildi",color=colors.primary,fontWeight=Bold,fontSize=20.sp,
            modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
        Text("${ui.title} · ${ui.written?.takeLast(6)}",color=colors.onSurfaceVariant)
        when {
            ui.replay && ui.results.size<Model.entries.size -> Text("Karşılaştırma eksik. Kaydı geçmişten tekrar çalıştırın.",color=colors.tertiary)
            ui.replay && ui.rgbOnly -> Text("Dört model karşılaştırıldı. Yalnız kamera kaydı kullanıldı.")
            ui.replay && ui.results.all { it.geometry==0 } -> Text("Derinlik kaydı yok. Yalnızca görüntü işlendi.",color=colors.tertiary)
            ui.replay && ui.results.any { it.matched==0 } -> Text("En az bir model derinlikle eşleşmedi.",color=colors.tertiary)
            ui.capture -> Text("Otomatik karşılaştırma başlamadı. Kayıt varsa geçmişten seçin.")
            (ui.accessible || ui.guiding) && !ui.hasDepth -> Text("Derinlik alınamadı. Engel testi doğrulanamadı.",color=colors.tertiary)
            ui.monoStatus!=null -> Text("${ui.elapsed} sn · Tek kamera ölçümü kaydedildi. Yön önerisi kapalıydı.")
            ui.guiding && ui.frames==0 -> Text("Yüzey modeli sonuç üretmedi. Yön başarımı değerlendirilemez.",color=colors.tertiary)
            ui.guiding -> Text("${ui.elapsed} sn · ${ui.frames} kare işlendi. Yön kararları ve duraklamalar rapora eklendi.")
            ui.accessible && ui.frames==0 -> Text("Model sonucu yok. Testi tekrarlayın.",color=colors.tertiary)
            ui.accessible -> Text("${ui.elapsed} sn · ${ui.frames} kare işlendi.")
        }
        Times(ui)
        Text("Kayıt telefonda duruyor. Sonradan USB ile alabilir veya görüntüsüz raporu kaydedebilirsiniz.",
            fontSize=14.sp,lineHeight=20.sp,color=colors.onSurfaceVariant)
        OutlinedButton(onClick=export,modifier=Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Download,null,Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Son raporu ZIP olarak kaydet")
        }
    }
}

@Composable private fun Times(ui:Ui) {
    if (ui.results.isEmpty()) return
    Text("Kare başına işlem süresi",fontWeight=Bold)
    for (row in ui.results) Text("${row.model.title} · ${row.model.epoch}. tur · ${row.frames} kare\nOrtanca %.1f ms   ·   P95 %.1f ms".format(row.p50,row.p95))
    Text("Süreler modelin doğruluğunu göstermez.",fontSize=14.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun HistoryRow(run:SavedRun,replay:()->Unit,export:()->Unit) {
    val date=remember(run.id) {
        SimpleDateFormat("dd MMM HH:mm:ss",Locale.forLanguageTag("tr")).format(Date(run.id.substringBefore('-').toLong()))
    }
    Block {
        Text(run.title,fontWeight=Bold)
        run.outcome?.hint?.let { Text(it,color=MaterialTheme.colorScheme.tertiary) }
        Text("$date · ${run.id.takeLast(6)}",color=MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick=export) {
                Icon(Icons.Rounded.Download,null,Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("ZIP kaydet")
            }
            run.clip?.let { TextButton(onClick=replay) { Text("Karşılaştır (${it.frames.size} kare)") } }
        }
    }
}

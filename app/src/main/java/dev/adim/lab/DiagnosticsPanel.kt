package dev.adim.lab

import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.adim.core.*
import dev.adim.lab.model.RuntimeMode

@Composable internal fun RuntimePicker(mode:RuntimeMode,model:Model,pick:(RuntimeMode)->Unit) {
    Text("İşlem motoru",fontWeight=FontWeight.Bold)
    Choice(mode.title,RuntimeMode.entries.map { it.title }) { pick(RuntimeMode.entries[it]) }
    val note=when {
        mode.nn && model.split -> "İki aşamalı ONNX. İşlemler NNAPI ile CPU arasında paylaşılabilir."
        mode.nn -> "Hız telefona bağlı. NNAPI bazı işlemleri CPU üzerinde yapabilir."
        mode==RuntimeMode.XNN -> "Mobil işlemciye özel XNNPACK. Bazı işlemler standart CPU üzerinde kalabilir."
        else -> "Karşılaştırma için standart işlemci ayarı."
    }
    Text(note+if(mode==RuntimeMode.HALF) " Düşük hassasiyet tahmini değiştirebilir." else "",fontSize=14.sp)
}

@Composable internal fun SwiftOption(enabled:Boolean,update:(Boolean)->Unit) {
    Toggle("SwiftNet · 256 × 256","Aynı ağırlıklarla daha az işlem. Tahmin değişebilir. Dört model karşılaştırması tam boyutta kalır.",enabled,update)
}

@Composable internal fun DiagnosticsPanel(ui:Ui) {
    val d=ui.diagnostics ?: return
    val colors=MaterialTheme.colorScheme
    var details by remember { mutableStateOf(false) }
    Block {
        Text("Derinlik kontrolü",fontWeight=FontWeight.Bold,fontSize=17.sp)
        Text(d.message,color=if(d.recent && d.lastPoints>0) colors.onSurface else colors.tertiary)
        val raw=if(d.recent) d.center?.let(::coverageText) else null
        val rate=ui.depthHz?.let { "%.1f".format(it) } ?: "—"
        Text("Ham · $rate kare/sn   ·   Filtre sonrası merkez ${raw ?: "—"}",fontSize=15.sp)
        if(d.compared) {
            val full=d.fullCenter?.takeIf { (d.fullAgeMs ?: Long.MAX_VALUE)<=450 }?.let(::coverageText)
            if(d.pairs>0) Text("Eşzamanlı ${d.pairs} çift · Aynı mesafe aralığında ortalama kapsama " +
                "ham ${coverageText(requireNotNull(d.pairedRaw).toFloat())}, işlenmiş ${coverageText(requireNotNull(d.pairedFull).toFloat())}",fontSize=14.sp)
            Text("İşlenmiş · Merkez ${full ?: "—"} · Yalnız ölçüm",fontSize=15.sp)
        }
        TextButton(onClick={details=!details}) { Text(if(details) "Ayrıntıları gizle" else "Ölçüm ayrıntıları") }
        if(details) {
            val p=d.pixels
            Text("Kamera takibi · ${d.tracking}",fontSize=14.sp)
            Text("Oturumda ham ${d.count(DepthEvent.RAW)} · Veri beklenen ${d.count(DepthEvent.WAITING)} · Tekrar ${d.count(DepthEvent.DUPLICATE)} · Takip yok ${d.count(DepthEvent.NO_TRACK)}",fontSize=14.sp)
            Text("Zaman hatası ${d.count(DepthEvent.OLD)+d.count(DepthEvent.FUTURE)+d.count(DepthEvent.LATE)} · Güven karesi uyuşmadı ${d.count(DepthEvent.PAIR)}",fontSize=14.sp)
            Text("Örnek ${p.samples} · Boş ${p.missing} · Düşük güven ${p.confidence} · Mesafe dışı ${p.range} · Komşusuz ${p.isolated} · Kabul ${p.kept}",fontSize=14.sp)
            Text("Kapsama, engel algılama başarısını göstermez.",fontSize=14.sp)
        }
    }
}

/** A delayed mask is shown only on its own capture, never painted onto a newer camera frame. */
@Composable internal fun BoxScope.LiveImages(ui:Ui,overlay:Boolean,old:Boolean) {
    val stream=ui.preview
    var enlarged by remember(stream,ui.running) { mutableStateOf(false) }
    if(stream!=null) key(stream) {
        AndroidView(factory={ ctx ->
            PreviewView(ctx).apply {
                implementationMode=PreviewView.ImplementationMode.COMPATIBLE
                scaleType=PreviewView.ScaleType.FIT_CENTER
                stream.setSurfaceProvider(surfaceProvider)
            }
        },modifier=Modifier.fillMaxSize())
    } else ui.liveFrame?.let {
        Image(it.asImageBitmap(),"Canlı kamera",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
    }
    val image=ui.image ?: return
    val mask=ui.overlay ?: return
    if(overlay && !ui.capture) {
        val modifier=if(enlarged) Modifier.fillMaxSize() else
            Modifier.align(Alignment.CenterEnd).padding(end=8.dp).width(108.dp).height(172.dp)
        Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xff051114)).clickable(
            role=Role.Button,onClickLabel=if(enlarged) "Canlı görüntüye dön" else "Tahmini büyüt"
        ){ enlarged=!enlarged }) {
            Image(image.asImageBitmap(),"Tahminin kaynak karesi",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
            Image(mask.asImageBitmap(),"Yüzey tahmini",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
            Text(if(old) "Gecikmiş" else if(enlarged) "Küçült" else "Tahmin ↗",
                Modifier.align(Alignment.BottomCenter).padding(bottom=if(enlarged) 46.dp else 2.dp)
                    .background(Color(0xdd071819)).padding(4.dp),color=Color.White,fontSize=12.sp)
        }
    } else LaunchedEffect(Unit) { enlarged=false }
}

@Composable internal fun LiveMetrics(ui:Ui) {
    if(ui.replay || ui.capture) return
    val camera=ui.cameraHz?.let { "%.1f".format(it) } ?: "—"
    val fps=ui.fps?.let { "%.1f".format(it) } ?: "—"
    val p95=ui.p95?.toInt()?.let { "$it ms" } ?: "—"
    Text("Kamera $camera/sn  ·  Tahmin $fps/sn  ·  P95 $p95",fontSize=14.sp)
}

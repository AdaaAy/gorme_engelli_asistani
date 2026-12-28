package dev.adim.lab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.*
import dev.adim.lab.route.Attribution
import dev.adim.lab.model.now
import kotlinx.coroutines.delay

internal val incidentLabels=mapOf("contact" to "Temas","intervention" to "Müdahale",
    "wrong_turn" to "Yanlış dönüş","help" to "Yardım isteği")

@Composable internal fun GuidancePanel(ui:Ui,mark:(String?)->Unit) {
    val palette=MaterialTheme.colorScheme
    var tick by remember { mutableLongStateOf(now()) }
    LaunchedEffect(Unit) { while(true) { tick=now(); delay(100) } }
    val scene=ui.scene?.takeIf { tick-ui.depthAt<450_000_000L }
    val alert=scene?.alert
    val angle=scene?.guide?.angle
    val danger=(alert?.risk?.priority ?: 0)>=3
    Block {
        if(ui.nearTest) {
            NearHeadline(ui)
            // Surface warnings stay on screen. The depth pairing states of the old path do not, they would contradict the beeps.
            ui.ground?.takeIf { ui.near!=NearState.BLIND }?.let { Text(it.text,fontSize=19.sp,fontWeight=Bold) }
            if(ui.quiet) Text(stringResource(R.string.low_volume_note),fontWeight=Bold,fontSize=20.sp,color=palette.tertiary)
            if(ui.tooLow) Text(TiltGuide.MESSAGE,fontWeight=Bold,fontSize=20.sp,color=palette.tertiary)
            Text("Telefonu göğüs hizasında tut. Başlangıçta 20–30 cm yana kaydır, yalnız döndürme.")
        } else {
            Text(alert?.message ?: "Ölçüm bekleniyor",fontSize=21.sp,fontWeight=Bold,
                color=if(danger) palette.error else palette.onSurface)
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                Canvas(Modifier.size(92.dp)) {
                    drawCircle(palette.background)
                    if(angle!=null) rotate(angle.toFloat()) {
                        val top=Offset(center.x,size.height*.17f)
                        val stroke=6.dp.toPx()
                        drawLine(palette.primary,Offset(center.x,size.height*.81f),top,stroke,StrokeCap.Round)
                        for(s in listOf(-1,1)) drawLine(palette.primary,top,top+Offset(size.width*.2f*s,size.height*.22f),stroke,StrokeCap.Round)
                    } else drawLine(palette.tertiary,center-Offset(size.width*.22f,0f),center+Offset(size.width*.22f,0f),6.dp.toPx(),StrokeCap.Round)
                }
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(if(angle==null) "Yön yok" else "Deneysel yön",color=palette.onSurfaceVariant)
                    Text(scene?.guide?.label ?: "Veri bekleniyor",fontSize=19.sp,fontWeight=Bold,
                        color=if(angle!=null) palette.primary else palette.tertiary,
                        modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
                }
            }
        }
        if(ui.routed) {
            val r=(ui.route.takeUnless { it.state==RouteState.LOCAL } ?: scene?.route)
                ?.takeUnless { it.state==RouteState.LOCAL }
            Text(r?.state?.label ?: stringResource(R.string.prototype_gps_waiting),fontWeight=Bold)
            if(r?.remaining!=null) Text("Kalan ${r.remaining} m · Sapma ${r.deviation ?: "—"} m · GPS ±${r.accuracy} m")
            if(r?.state==RouteState.ALIGN) {
                val diff=r.aim ?: 0
                Text("Rota kameranın ${if(diff<0) "solunda" else "sağında"} · ${kotlin.math.abs(diff)}°. Gözlemci ile kontrol edin.")
            }
            r?.turn?.let { Text(it.prompt,fontWeight=Bold) }
            if(r!=null) Text(if(r.alignment!=null) "GPS ve kamera hizalı · Uyum hatası %.1f m".format(r.alignment?.rms)
                else "Hizalama için ${r.alignedSamples} konum örneği",fontSize=14.sp)
            if(r!=null && r.correction!=0.0) Text("Görsel rota düzeltmesi %.1f m".format(r.correction))
            when(r?.refresh) {
                Refresh.REQUEST -> Text("Yeni yaya rotası aranıyor…")
                Refresh.UPDATED -> Text("Rota yenilendi")
                Refresh.FAILED -> Text("Rota yenilenemedi. Gözlemciyle konumu kontrol edin.")
                else -> if(r?.state==RouteState.OFF) Text("Yön sesi kapalı. Rotayı gözlemciyle kontrol edin.")
            }
        }
        scene?.outlook?.let { path ->
            Text("Kaldırım tahmini · %.1f m · Geçiş doğrulanmadı".format(path.extent),fontSize=14.sp)
            path.branch?.let { b -> Text("Olası ${if(b.delta<0) "sol" else "sağ"} ayrım · %.1f m".format(b.distance)) }
        }
        ui.monoStatus?.let { Text("Tek kamera · $it",fontWeight=Bold) }
        Text(stringResource(R.string.prototype_safety),
            fontSize=14.sp,color=palette.onSurfaceVariant)
        Text(if(ui.nearTest) "Yalnız gözetimli deney · Bip olmaması yolun boş olduğunu göstermez." else "Yalnız gözetimli deney · Ok geçiş izni vermez.",fontSize=14.sp,color=palette.tertiary)
    }
    ui.feedback?.let { Text(it,fontSize=14.sp,color=palette.onSurfaceVariant) }
    Text("${ui.engine} · ${ui.frames} kare · ${ui.total?.toInt() ?: "—"} ms",color=palette.onSurfaceVariant,fontSize=13.sp)
    if((ui.age ?: ui.total ?: 0.0)>300.0)
        Text("Yüzey tahmini gecikti. Ana sayfada daha hızlı bir model dene.",color=palette.tertiary)
    ui.quality?.issue?.let { Text(it,color=palette.tertiary) }
    Block {
        Text("Gözlemci kaydı",fontWeight=Bold,modifier=Modifier.semantics { heading() })
        if(ui.marker==null) {
            Text("Düzenekte beklenen yönü işaretleyin. Sahne değişmeden aralığı bitirin.",fontSize=14.sp)
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                for((key,label) in listOf("left" to "Sol","centre" to "Düz","right" to "Sağ")) {
                    OutlinedButton(onClick={mark(key)},modifier=Modifier.weight(1f),contentPadding=PaddingValues(6.dp)) { Text(label) }
                }
            }
            OutlinedButton(onClick={mark("blocked")},modifier=Modifier.fillMaxWidth()) { Text("Geçiş yok") }
        } else Button(onClick={mark(null)},modifier=Modifier.fillMaxWidth()) { Text("Aralığı bitir") }
        HorizontalDivider()
        Text("Parkur olayları · ${ui.incidents.size}",fontWeight=Bold)
        Text("Önce deneyi güvenli biçimde durdurun. Yalnızca gerçekleşen olayları kaydedin.",fontSize=14.sp)
        for(pair in incidentLabels.keys.chunked(2)) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            for(k in pair) OutlinedButton(onClick={mark(k)},modifier=Modifier.weight(1f),contentPadding=PaddingValues(6.dp)) {
                Text(incidentLabels.getValue(k))
            }
        }
        ui.incidents.lastOrNull()?.let { last ->
            TextButton(onClick={mark("undo")}) { Text("Geri al · ${incidentLabels[last]}") }
        }
    }
    if(ui.routed) Attribution(ui.google)
    LiveMetrics(ui)
    DiagnosticsPanel(ui)
    if(scene!=null) MapPanel(ui)
}

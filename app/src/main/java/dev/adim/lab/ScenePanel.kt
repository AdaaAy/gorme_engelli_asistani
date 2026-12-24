package dev.adim.lab

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.*
import java.util.Locale

private val mint = Color(0xff57e4bd)
private val yellow = Color(0xffffca78)
private val muted = Color(0xffb5cad3)
private val red = Color(0xffff8e80)
private val surface=Color(0xff11262e)
private val white=Color(0xfff0f7f9)
private fun Float?.display(suffix:String="") =
    this?.let { String.format(Locale.forLanguageTag("tr"),"%.2f%s",it,suffix) } ?: "—"

@Composable
fun FieldPanel(ui:Ui) {
    val scene=ui.scene
    val a=scene?.alert
    val accent=when { !ui.running -> mint; (a?.risk?.priority ?: 0)>=3 -> red; else -> yellow }
    Column(Modifier.fillMaxWidth().background(surface,RoundedCornerShape(22.dp)).padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Rounded.Radar,null,tint=accent,modifier=Modifier.size(32.dp))
            Text("  SAHA DENEYİ",fontWeight=FontWeight.Bold,color=accent,letterSpacing=2.sp)
        }
        val title=if (!ui.running) "Engel gözlemi" else a?.message ?: ui.status
        Text(title,color=white,fontWeight=FontWeight.Bold,fontSize=28.sp,lineHeight=34.sp,
            modifier=Modifier.semantics { heading() })
        if (a?.distance!=null) Text("Yaklaşık "+a.distance.display(" m"),color=accent,fontSize=26.sp,fontWeight=FontWeight.Bold)
        if (!ui.running) Text("Telefonu dik ve göğüs hizasında tutun. ARCore açık, fotoğraf kaydı kapalı. Uyarılar olası tehlikeyi tarif eder.",color=muted,fontSize=16.sp)
        else Text(ui.title+"  ·  "+ui.engine,color=muted)
        Text("Yalnız gözetimli test. Sessizlik, geçişin açık olduğunu göstermez.",color=yellow,fontSize=15.sp)
    }
    if (ui.running) {
        LiveMetrics(ui)
        DiagnosticsPanel(ui)
        if(scene!=null) MapPanel(ui)
    }
}

@Composable
fun MapPanel(ui:Ui) {
    val scene=ui.scene ?: return
    val a=scene.alert
    val coverage=if(scene.stamp<=0 || scene.alert.risk==Risk.STALE) "—" else coverageText(scene.coverage)
    Column(Modifier.fillMaxWidth().background(surface,RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Çevre haritası",color=white,modifier=Modifier.weight(1f),fontSize=17.sp,fontWeight=FontWeight.Bold)
            Text("Kapsama $coverage",color=muted,fontSize=12.sp)
        }
        if (scene.radar.isNotEmpty()) {
            Canvas(Modifier.fillMaxWidth().height(178.dp).background(Color(0xff09161d),RoundedCornerShape(12.dp))
                .semantics { contentDescription="Ön dört metre, ${scene.obstacleCount} engel kümesi, ${scene.moving} olası hareketli küme" }) {
                val unit=minOf(size.width/5.8f,(size.height-20f)/4f)
                val base=Offset(size.width/2,size.height-10f)
                for (j in 1..4) {
                    val row=base.y-unit*j
                    drawLine(Color(0xff29424b),Offset(0f,row),Offset(size.width,row),1.dp.toPx())
                }
                for(i in listOf(-1,1)) {
                    val x=base.x+ui.width*.5f*unit*i
                    drawLine(muted.copy(.45f),Offset(x,base.y),Offset(x,base.y-3f*unit),1.dp.toPx())
                }
                for (layer in 0..1) for (p in scene.radar) {
                    if ((p.band==Band.FLOOR)!=(layer==0)) continue
                    val color=when(p.band) {
                        Band.FLOOR -> when(p.surface) {
                            2 -> mint
                            1 -> Color(0xffb081fa)
                            in 3 until dev.adim.core.Surface.COUNT -> Color(0xffffae61)
                            else -> Color(0xff5a7988)
                        }
                        Band.DROP -> Color(0xfffa89dd)
                        Band.HEAD -> yellow
                        else -> red
                    }
                    drawCircle(color.copy(if (p.fresh) .9f else .33f),unit*.057f,
                        Offset(base.x+p.side*unit,base.y-p.forward*unit))
                }
                drawCircle(white,5.dp.toPx(),base)
            }
            Text("1 m aralık  ·  Üst taraf ileri  ·  Soluk noktalar önceki ölçüm",fontSize=12.sp,color=muted)
            Text("Turkuaz kaldırım, mor yol, kırmızı engel, sarı baş hizası, pembe seviye düşüşü",color=muted,fontSize=12.sp)
            val extra=scene.radar.filter { it.fresh && it.surface in 3 until dev.adim.core.Surface.COUNT }.map { it.surface }.distinct()
            if(extra.isNotEmpty()) {
                val labels=listOf("işaretsiz geçit","çizgili geçit","bordür","kaldırım inişi","arazi","ızgara veya kapak",
                    "merdiven","kaplamalı patika","yaya geçidi")
                Text("Turuncu · "+extra.joinToString { labels[it-3] },color=yellow,fontSize=13.sp)
            }
        }
        if (a.ttc!=null) Text("Tahmini çarpışma süresi "+a.ttc.display(" sn"),color=red,fontWeight=FontWeight.Bold)
        if (scene.conflict) Text("Kaldırım üzerinde fiziksel engel kanıtı",color=yellow)
        if (scene.stepPattern) Text("Birden çok yükselti · Basamak olasılığı",color=yellow)
        Text("Kamera ${scene.cameraHeight.display(" m")}   ·   Eğim ${scene.slope.display("°")}   ·   ${scene.speed.display(" m/sn")}",color=white,fontSize=13.sp)
        Text("Kümeler ${scene.obstacleCount}   ·   Hareketli ${scene.moving}   ·   Aralık ${scene.gap.display(" m")}",color=white,fontSize=13.sp)
        Text(if (scene.fused) "Yüzey eşleşti  ·  Yol ${scene.roadShare?.times(100).display("%")}  ·  Kaldırım ${scene.sidewalkShare?.times(100).display("%")}"
             else "Yüzey eşleşmesi yok",color=if(scene.fused) mint else yellow,fontSize=13.sp)
        if (scene.floorHeld) Text("Önceki zemin tahmini kullanılıyor",color=yellow,fontSize=13.sp)
        if (!ui.accessible) {
            if(!ui.guiding) Text("Test koridoru ${ui.width.display(" m")}   ·   Aday açı ${scene.passage?.let { "${it.angle}°" } ?: "—"}",color=muted,fontSize=13.sp)
            Text("Model aralığı ≥ ${ui.interval} ms",color=muted,fontSize=13.sp)
        }
    }
}

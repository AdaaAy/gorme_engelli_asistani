package dev.adim.lab.model

import android.content.Context
import android.graphics.Bitmap
import dev.adim.core.Model
import dev.adim.core.percentile
import dev.adim.lab.data.health
import java.util.Locale

/** One runtime at a time. Compare labels against the same graph and input on CPU4. */
internal object Benchmark {
    private fun input(seed:Int):Bitmap {
        val width=384
        val height=512
        val pixels=IntArray(width*height) { i ->
            val u=i%width
            val v=i/width
            val r=(u+seed*75)%256
            val g=(v/2+seed*31)%256
            val b=if(u in (190-v/3)..(190+v/3)) (v*3/8) else ((u/36+v/36)%2)*110+60
            (255 shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
    }

    fun run(ctx:Context,model:Model,alive:()->Boolean,progress:(String)->Unit,row:(String)->Unit):String {
        val frames=listOf(input(0),input(1))
        val lines=mutableListOf(model.title+" · Yapay görüntü · Kamera kapalı")
        try {
            for(small in if(model==Model.SWIFT) listOf(false,true) else listOf(false)) {
                val label=if(small) "256 × 256" else "512 × 288"
                lines.add(label)
                var best=Double.POSITIVE_INFINITY
                var choice:String?=null
                val reference=arrayOfNulls<ByteArray>(frames.size)
                for(mode in RuntimeMode.entries) {
                    if(!alive()) return "Test durduruldu."
                    val thermal=health(ctx).thermal
                    if(thermal>=3) return (lines+"Isı nedeniyle durdu. Telefon soğuyunca tekrar dene.").joinToString("\n")
                    progress("$label · ${mode.title}")
                    try {
                        Engine(ctx,model,false,mode,small).use { engine ->
                            var agreement=1.0
                            val elapsed=ArrayList<Double>()
                            repeat(15) { i ->
                                if(!alive()) return "Test durduruldu."
                                val idx=i%2
                                val p=engine.run(frames[idx])
                                if(i>=3) {
                                    elapsed.add(p.total)
                                    val a=p.mask.data
                                    if(mode==RuntimeMode.CPU && reference[idx]==null) reference[idx]=a.copyOf()
                                    val b=requireNotNull(reference[idx])
                                    check(a.size==b.size)
                                    agreement=minOf(agreement,a.indices.count { a[it]==b[it] }.toDouble()/a.size)
                                }
                            }
                            val p50=percentile(elapsed,.5)!!
                            val p95=percentile(elapsed,.95)!!
                            val state=when {
                                engine.backend.contains("fallback") -> "CPU_FALLBACK"
                                agreement<.99 -> "MISMATCH"
                                health(ctx).thermal>=3 -> "HOT"
                                else -> "OK"
                            }
                            if(state=="OK" && p95<best) { best=p95; choice=mode.title }
                            val note=when(state) {
                                "CPU_FALLBACK" -> " · CPU’ya döndü"
                                "MISMATCH" -> " · Çıktı uyuşmadı"
                                "HOT" -> " · Isı yüksek"
                                else -> ""
                            }
                            lines+=String.format(Locale.ROOT,"%s %.0f / %.0f ms%s",mode.name,p50,p95,note)
                            row(listOf(model.name,if(small) 256 else 512,mode,engine.backend,12,p50,p95,agreement,thermal,state).joinToString(","))
                        }
                    } catch(e:Exception) {
                        if(mode==RuntimeMode.CPU) throw e
                        row("${model.name},${if(small) 256 else 512},$mode,,0,,,,$thermal,ERROR")
                        lines+="${mode.name} · Çalıştırılamadı"
                    }
                }
                choice?.let { lines+="En kısa P95 · $it" }
            }
            lines+="Ortanca / P95. Önce 3 ısınma, ardından 12 ölçüm. Canlı hız ve doğruluk ayrıca sınanmalı."
            return lines.joinToString("\n")
        } finally {
            frames.forEach { it.recycle() }
        }
    }
}

package dev.adim.lab

import android.graphics.BitmapFactory
import android.os.PowerManager
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.adim.core.Model
import dev.adim.core.percentile
import dev.adim.lab.model.Engine
import dev.adim.lab.model.RuntimeMode
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** No camera, permissions or user files. Fixed landscape + portrait fixtures. */
@RunWith(AndroidJUnit4::class)
class SpeedTest {
    @Test fun deviceProfiles() {
        val args=InstrumentationRegistry.getArguments()
        val inst=InstrumentationRegistry.getInstrumentation()
        val context=inst.targetContext
        val frames=listOf("rgb_sanpo_portrait.png","rgb_sanpo.png").map { name ->
            inst.context.assets.open("reference/$name").use { requireNotNull(BitmapFactory.decodeStream(it)) }
        }
        val power=context.getSystemService(PowerManager::class.java)
        fun thermal()=if(android.os.Build.VERSION.SDK_INT>=29) power.currentThermalStatus else -1
        val cases=Model.entries.map { it to false } + (Model.SWIFT to true)
        val modes=args.getString("profile")?.let { listOf(RuntimeMode.valueOf(it)) } ?: RuntimeMode.entries
        for((m,compact) in cases) {
            if(args.getString("model")?.let { it!=m.name }==true) continue
            val reference=Engine(context,m,false,RuntimeMode.CPU,compact).use { runner ->
                frames.map { runner.run(it).mask.data.copyOf() }
            }
            for(mode in modes) {
                val name=m.name+if(compact) "256" else ""
                if(thermal()>=3) error("Thermal limit")
                Engine(context,m,false,mode,compact).use { runner ->
                    repeat(3) { runner.run(frames[it%2]) }
                    var agreement=1.0
                    val times=List(20) { i ->
                        val p=runner.run(frames[i%2])
                        val expected=reference[i%2]
                        val actual=p.mask.data
                        check(expected.size==actual.size)
                        val ratio=actual.indices.count { actual[it]==expected[it] }.toDouble()/actual.size
                        agreement=minOf(agreement,ratio)
                        p.total
                    }
                    Log.i("AdimBench",String.format(Locale.US,
                        "%s %s p50=%.2f p95=%.2f minAgreement=%.5f thermal=%d engine=%s",name,mode.name,
                        percentile(times,.5),percentile(times,.95),agreement,thermal(),runner.backend))
                    check(agreement>=.99) { "$name $mode mismatch $agreement" }
                }
            }
        }
    }
}

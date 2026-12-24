package dev.adim.lab

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.adim.core.Model
import dev.adim.lab.model.Engine
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PackagedModelsTest {
    @Test fun comparePackagedCpuEnginesToDesktopReference() {
        val inst = InstrumentationRegistry.getInstrumentation()
        if(inst.targetContext.assets.list("models")?.contains("walk8.onnx")==true) {
            Engine(inst.targetContext,Model.PP,false,true,true).use { engine ->
                val src=inst.context.assets.open("reference/rgb_512.png").use { requireNotNull(BitmapFactory.decodeStream(it)) }
                val p=engine.run(src)
                assertTrue(p.mask.data.all { it.toInt() in 0..8 })
                Log.i("AdimLab","SwiftNet 384 totalMs=${p.total}")
            }
            Engine(inst.targetContext,Model.PP,false,true).use { engine ->
                val src=inst.context.assets.open("reference/rgb_512.png").use { requireNotNull(BitmapFactory.decodeStream(it)) }
                val reference=inst.context.assets.open("reference/WALK8.bin").use { it.readBytes() }
                val p=engine.run(src)
                val data=p.mask.data
                assertEquals(reference.size,data.size)
                val match=data.indices.count { data[it]==reference[it] }.toDouble()/data.size
                Log.i("AdimLab","SwiftNet R18 MVD PC/Android agreement=$match, totalMs=${p.total}")
                assertTrue("SwiftNet output mismatch",match>=.99)
            }
        }
        for (m in Model.entries) Engine(inst.targetContext,m,false).use { engine ->
            for (suffix in if (m.sanpo) listOf("", "_portrait") else listOf("")) {
                val fixture=if(m.sanpo) "sanpo$suffix" else m.input.toString()
                val src=inst.context.assets.open("reference/rgb_$fixture.png").use {
                    requireNotNull(BitmapFactory.decodeStream(it))
                }
                val reference=inst.context.assets.open("reference/${m.name}$suffix.bin").use { it.readBytes() }
                val p=engine.run(src)
                val actual=p.mask.data
                assertEquals(reference.size,actual.size)
                val fraction=actual.indices.count { actual[it]==reference[it] }.toDouble()/actual.size
                Log.i("AdimLab","$m $fixture PC/Android agreement=$fraction, totalMs=${p.total}")
                assertTrue("$m $fixture differs from reference ($fraction)",fraction>=.99)
            }
        }
    }

    @Test fun allThreeGraphsAndNativeLibraries() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Bitmap.createBitmap(384,512,Bitmap.Config.ARGB_8888)
        source.eraseColor(0xff787878.toInt())
        if(ctx.assets.list("models")?.contains("outdoor-238.onnx")==true)
            dev.adim.lab.model.MonoDepth(ctx,true).use { mono ->
                val (values,w,h)=mono.predict(source)
                assertEquals(238,w)
                assertEquals(238,h)
                assertTrue(values.all { it.isFinite() && it>=0 })
            }
        dev.adim.lab.model.MonoDepth(ctx).use { mono ->
            val (values,w,h)=mono.predict(source)
            assertEquals(210,w)
            assertEquals(280,h)
            assertTrue(values.all { it.isFinite() })
        }
        for (m in Model.entries) Engine(ctx,m,false).use { engine ->
            val p = engine.run(source)
            assertEquals(192,p.mask.width)
            assertEquals(256,p.mask.height)
            assertTrue(p.total>0)
            assertTrue(p.mask.data.all { if (m.sanpo) it.toInt() in setOf(0,1,2,5,7,9,10,11) else it.toInt() in 0..2 })
        }
        for(m in Model.entries) Engine(ctx,m,true).use { runner ->
            val p=runner.run(source)
            Log.i("AdimLab","$m experimental backend=${runner.backend} totalMs=${p.total}")
            assertEquals(192,p.mask.width)
            assertTrue(p.mask.data.all { if (m.sanpo) it.toInt() in setOf(0,1,2,5,7,9,10,11) else it.toInt() in 0..2 })
        }
    }
}

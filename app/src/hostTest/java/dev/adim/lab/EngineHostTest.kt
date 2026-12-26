package dev.adim.lab

import android.graphics.BitmapFactory
import dev.adim.core.Model
import dev.adim.lab.model.Engine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Uses desktop CPU kernels and Robolectric graphics. Does not exercise ARCore or NNAPI. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EngineHostTest {
    @Test fun benchmarkKeepsFallbackSeparateAndUsesNoCamera() = benchmark(Model.YOLO)
    @Test fun trialModelRunsInTheRealEngine() = benchmark(Model.PPV)
    private fun benchmark(model:Model) {
        val ctx=RuntimeEnvironment.getApplication()
        val results=mutableListOf<List<String>>()
        val summary=dev.adim.lab.model.Benchmark.run(ctx,model,{true},{}) { results+=it.split(",") }
        assertEquals(4,results.size)
        assertEquals("CPU",results.first()[2])
        assertEquals("OK",results.first().last())
        assertTrue(results.filter { it[3].contains("fallback") }.all { it.last()=="CPU_FALLBACK" })
        assertTrue(summary.contains("Kamera kapalı"))
        assertTrue(summary.contains("En kısa P95"))
    }
    @Test fun swiftSquareSupportsPortraitAndLandscape() {
        val ctx=RuntimeEnvironment.getApplication()
        Engine(ctx,Model.SWIFT,false,compact=true).use { engine ->
            for(suffix in listOf("", "_portrait")) {
                val image=BitmapFactory.decodeFile("src/androidTest/assets/reference/rgb_sanpo$suffix.png")
                val mask=engine.run(requireNotNull(image)).mask
                assertEquals(256,maxOf(mask.width,mask.height))
                assertTrue(mask.data.all { it.toInt() in setOf(0,1,2,5,7,9,10,11) })
                assertTrue(engine.backend.endsWith("256"))
            }
        }
    }
    @Test fun cpuModelsMatchReferenceMasks() {
        val ctx=RuntimeEnvironment.getApplication()
        val fixtures=File("src/androidTest/assets/reference")
        fun verify(engine:Engine, source:String, reference:String) {
            val bitmap=requireNotNull(BitmapFactory.decodeFile(File(fixtures,"rgb_$source.png").absolutePath))
            val expected=File(fixtures,"$reference.bin").readBytes()
            val result=engine.run(bitmap).mask
            assertEquals(expected.size,result.data.size)
            val agreement=expected.indices.count { expected[it]==result.data[it] }.toDouble()/expected.size
            println("$reference · ${result.width} x ${result.height} · agreement=$agreement")
            assertTrue("$reference agreement=$agreement",agreement>=.99)
        }
        for (model in Model.entries) Engine(ctx,model,false).use { engine ->
            verify(engine,"sanpo",model.name)
            verify(engine,"sanpo_portrait",model.name+"_portrait")
        }
    }
}

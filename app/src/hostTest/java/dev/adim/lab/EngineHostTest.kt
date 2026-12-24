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
            if (model.sanpo) {
                verify(engine,"sanpo",model.name)
                verify(engine,"sanpo_portrait",model.name+"_portrait")
            } else verify(engine,"1024",model.name)
        }
        if(ctx.assets.list("models")?.contains("walk8.onnx")==true) {
            Engine(ctx,Model.PP,false,true).use { verify(it,"512","WALK8") }
        }
    }
}

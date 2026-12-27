package dev.adim.lab

import android.graphics.Bitmap
import android.os.SystemClock
import android.content.Context
import dev.adim.core.*
import dev.adim.lab.capture.Sample
import dev.adim.lab.data.*
import dev.adim.lab.model.now
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.DataInputStream
import java.io.File
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SessionTest {
    private val ctx:Context get()=RuntimeEnvironment.getApplication()
    private val v=View(floatArrayOf(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,1.35f,0f,1f),1)
    private val lens=Lens(v,Calibration(4f,4f,4f,4f),8,8,90)
    private fun finish(log:SessionLog) {
        log.close()
        var tries=100
        while (tries-->0 && !File(log.dir,"done").isFile) Thread.sleep(10)
        assertTrue(File(log.dir,"done").isFile)
    }

    @Test fun archiveContainsOnlyFinishedMetricsAndParent() {
        val source=SessionLog(ctx,"ARCORE",null,true,{ throw it })
        File(source.dir,"rgb").mkdirs()
        val jpg=File(source.dir,"rgb/0001.jpg").apply { writeText("raw") }
        source.row("diagnostics",dev.adim.core.DepthMeter.header)
        source.row("rejected",dev.adim.core.RejectedDepth.HEADER)
        source.row("distance",dev.adim.core.CentreDepth.HEADER)
        source.row("near",dev.adim.core.NearGuard.HEADER)
        source.row("walk",dev.adim.core.RouteVoice.HEADER)
        source.row("scan",dev.adim.core.SideScan.HEADER)
        source.summary("Ölçüm özeti")
        File(source.dir,"private.csv").writeText("omit")
        assertTrue(sessionHistory(ctx).isEmpty())
        finish(source)
        val clip=Clip(source.dir,listOf(jpg))
        val replay=SessionLog(ctx,"REPLAY",clip,false,{ throw it })
        File(replay.dir,"PID").mkdirs()
        File(replay.dir,"PID/0001.pgm").writeText("mask")
        val closed=CountDownLatch(1)
        replay.finish { if (it && File(replay.dir,"done").isFile) closed.countDown() }
        assertTrue(closed.await(3,TimeUnit.SECONDS))
        assertEquals(2,sessionHistory(ctx).size)
        val bytes=ByteArrayOutputStream()
        writeReport(ctx,replay.dir.name,bytes)
        val names=ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry?.name }.toList()
        }
        for (dir in listOf(replay.dir,source.dir)) {
            assertTrue(dir.name+"/done" in names)
            assertTrue(dir.name+"/meta.json" in names)
        }
        assertTrue(source.dir.name+"/diagnostics.csv" in names)
        assertTrue(source.dir.name+"/rejected.csv" in names)
        assertTrue(source.dir.name+"/distance.csv" in names)
        for(n in listOf("near","walk","scan")) assertTrue(source.dir.name+"/$n.csv" in names)
        assertTrue(sessionHistory(ctx).any { it.summary=="Ölçüm özeti" })
        assertTrue(names.none { it.endsWith(".pgm") || it.endsWith(".jpg") || it.endsWith("private.csv") })
    }

    @Test fun failedFinalWriteIsNotExported() {
        val error=CountDownLatch(1)
        val closed=CountDownLatch(1)
        val log=SessionLog(ctx,"ARCORE",null,false,{ error.countDown() })
        assertTrue(File(log.dir,"pending").mkdirs())
        log.finish { if(!it) closed.countDown() }
        assertTrue(error.await(3,TimeUnit.SECONDS))
        assertTrue(closed.await(3,TimeUnit.SECONDS))
        assertFalse(File(log.dir,"done").exists())
        assertTrue(sessionHistory(ctx).isEmpty())
        assertTrue(runCatching { writeReport(ctx,log.dir.name,ByteArrayOutputStream()) }.isFailure)
    }

    @Test fun trialSentenceIsNotReplacedByTheGenericWarning() {
        assertEquals("Dur. Önümü göremiyorum",dev.adim.lab.feedback.spoken(dev.adim.core.Alert(dev.adim.core.Risk.STALE,note="Dur. Önümü göremiyorum"),"genel"))
        assertEquals("genel",dev.adim.lab.feedback.spoken(dev.adim.core.Alert(dev.adim.core.Risk.STALE),"genel"))
    }

    @Test fun aNameGivesWayToEverySentenceAndAWarningToNone() {
        fun cuts(a:String,b:String?)=dev.adim.lab.feedback.cuts(a,b)
        for(n in listOf("ground","sight","route","tilt","volume")) assertTrue(cuts(n,"object"))
        assertTrue(cuts("ground","answer") && !cuts("route","answer") && !cuts("object","answer") && !cuts("object","object"))
        for(old in listOf("ground","route",null)) assertFalse(cuts("ground",old))
    }

    @Test fun missingModelFingerprintIsNotExported() {
        val error=CountDownLatch(1)
        val closed=CountDownLatch(1)
        val log=SessionLog(ctx,"REPLAY",null,false,{ error.countDown() })
        log.fingerprint(Model.entries.toList()) { throw java.io.FileNotFoundException("models/$it") }
        assertTrue(error.await(3,TimeUnit.SECONDS))
        log.finish { if(!it) closed.countDown() }
        assertTrue(closed.await(3,TimeUnit.SECONDS))
        assertFalse(File(log.dir,"done").exists())
        assertTrue(sessionHistory(ctx).isEmpty())
        assertTrue(runCatching { writeReport(ctx,log.dir.name,ByteArrayOutputStream()) }.isFailure)
    }

    @Test fun recordingIsOptInAndGeometryCanBeReadAndErased() {
        val b=Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888)
        val ts=2_000_000_000L
        val s=Sample(b,ts,ts,ts,lens,ts)
        val cloud=Cloud(ts,v,listOf(Point(0f,1f,-1f)),.5f)
        for (save in listOf(false,true)) {
            val log=SessionLog(ctx,"ARCORE",null,save,{ throw it })
            log.recordCloud(cloud)
            log.record(s){}
            finish(log)
            val clip=clips(ctx).firstOrNull { it.dir==log.dir }
            if (!save) {
                assertNull(clip)
                assertFalse(File(log.dir,"geometry").exists())
                continue
            }
            assertEquals(1,clip!!.frames.size)
            val g=File(log.dir,"geometry")
            val ref=DataInputStream(File(g,"0001.lens").inputStream()).use(Recording::readLens)
            val frame=DataInputStream(File(g,"$ts.cloud").inputStream()).use(Recording::readFrame)
            assertEquals(ts,ref.second)
            assertEquals(1,frame.points.size)
            erasePictures(ctx,clip)
            assertTrue(g.listFiles().orEmpty().isEmpty())
            assertFalse(clip.frames.first().exists())
            assertTrue(File(log.dir,"meta.json").isFile)
        }
    }

    @Test fun sensorLossDropsOldAlertAndNoOutputWhenDisabled() {
        val log=SessionLog(ctx,"ARCORE",null,false,{throw it})
        val scenes=mutableListOf<Scene>()
        val obs=Observation(ctx,FieldOptions(),log,{s,_->scenes.add(s)},{})
        obs.tracking(true)
        val points=buildList { for (x in -2..2) repeat(5) { add(Point(x*.1f+.03f,1.1f,-.52f)) } }
        val ts=now()
        obs.evaluate(Cloud(ts,v,points,.5f),ts,ts)
        assertEquals(Risk.URGENT,scenes.last().alert.risk)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(480))
        obs.watchdog()
        assertEquals(Risk.STALE,scenes.last().alert.risk)
        assertTrue(scenes.last().radar.isEmpty())
        obs.tracking(false)
        assertEquals(Risk.TRACKING,scenes.last().alert.risk)
        obs.close()
        finish(log)
        assertEquals(1,File(log.dir,"signals.csv").readLines().size)
        assertEquals(2,File(log.dir,"scene.csv").readLines().size)
    }

    @Test fun guidanceExportTracksLocalHeadingWithoutCoordinates() {
        val log=SessionLog(ctx,"ARCORE",null,false,{throw it},true)
        val options=FieldOptions(guiding=true)
        val obs=Observation(ctx,options,log,{_,_->},{})
        obs.tracking(true)
        val ts=now()
        obs.evaluate(Cloud(ts,v,listOf(Point(0f,1f,-1f)),.5f),ts,ts)
        obs.close()
        finish(log)
        val data=File(log.dir,"guidance.csv").readLines()
        assertTrue(data.size>=3)
        assertTrue(data.first().contains("local_yaw_deg"))
        assertFalse(data.first().contains("latitude"))
        assertEquals("Yön deneyi",sessionHistory(ctx).single().title)
        val artifact=File("build/reports/test-data/direction.zip")
        artifact.parentFile?.mkdirs()
        writeReport(ctx,log.dir.name,artifact.outputStream())
    }
}

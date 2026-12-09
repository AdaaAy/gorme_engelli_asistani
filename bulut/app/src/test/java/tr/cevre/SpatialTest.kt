package tr.cevre

import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class SpatialTest {
    private fun finding(n:String,p:Priority,z:String,d:String,count:Int=1,link:String="other")=
        Finding(n,Relation.other,false,null,spatial=SpatialRole(p,z,d,count,link))
    private val seats=finding("koltuk",Priority.P2,"iki yan","İki koltuk geçiş alanını sınırlıyor",2,"bounds")
    private val cushion=finding("minder",Priority.P1,"orta","Aralarında bir minder var",1,"between")
    private val slippers=finding("terlik",Priority.P1,"orta","Biraz ileride iki terlik görünüyor",2,"occupies")
    private val rug=finding("halı",Priority.P4,"zemin","Halı yeşil")
    private fun scene(vararg f:Finding)=Scene(true,"",f.toList())
    @Test fun seatsFrameSpaceAndCosmeticsStaySilent() {
        val m=SceneMemory()
        val view=scene(cushion,rug,seats,slippers)
        val first=m.update(view,0).message!!
        assertEquals("İki koltuk geçiş alanını sınırlıyor. Aralarında bir minder var. Biraz ileride iki terlik görünüyor.",first)
        assertNull(m.update(view,3000).message)
        assertNull(m.update(scene(cushion,seats),6000).message)
        assertNull(m.update(view,9000).message)
        m.update(scene(cushion,seats),12000)
        val lost=m.update(scene(cushion,seats),15000)
        assertTrue(lost.changes.any {it.kind=="iki karede görülmedi" && it.f==slippers})
        assertEquals("Biraz ileride iki terlik görünüyor.",m.update(view,18000).message)
    }
    @Test fun rolesDependOnContextAndPromoteLater() {
        val m=SceneMemory()
        val far=seats.copy(spatial=seats.spatial!!.copy(priority=Priority.P3))
        assertNull(m.update(scene(far),0).message)
        assertNotNull(m.update(scene(seats),3000).message)
        val middle=seats.copy(spatial=seats.spatial!!.copy(priority=Priority.P1,zone="orta",link="occupies"))
        assertTrue(m.update(scene(middle),6000).changes.any {it.kind=="ilişki değişti"})
        assertNull(m.update(scene(middle),9000).message)
        assertNotNull(m.update(scene(middle),39_000).message)
    }
    @Test fun fourthImportantItemIsDeferred() {
        val m=SceneMemory()
        val view=scene(seats,cushion,slippers,finding("dal",Priority.P1,"üst","Sarkan dal görünüyor",link="hangs"))
        m.update(view,0)
        assertEquals("Sarkan dal görünüyor.",m.update(view,3000).message)
        assertNull(m.update(view,6000).message)
    }
    @Test fun schemasAndFastRequests() {
        val g=Gemini("fixture",Model.ROBOTICS,"LOW")
        for(geo in listOf(false,true)) {
            g.options=SpatialOptions(geo,true,true,1024)
            val req=g.request(byteArrayOf(0),Mode.AUTO,"koltuk")
            val buf=Buffer();req.body!!.writeTo(buf)
            val payload=Json.parseToJsonElement(buf.readUtf8()).jsonObject
            val config=payload.getValue("generationConfig").jsonObject
            assertEquals(SpatialPrompt.schema(geo),config["responseJsonSchema"])
            assertEquals(geo,config["responseJsonSchema"].toString().contains("\"box\""))
            assertEquals(1024,config.getValue("maxOutputTokens").jsonPrimitive.int)
            assertTrue(payload.getValue("contents").toString().contains("koltuk"))
            val live=LiveWire.setup(g.options)
            assertTrue(live.toString().contains("report_scene"))
            assertFalse(live.toString().contains("responseJsonSchema"))
        }
        val s="""{"version":"3","visibility":"good","objects":[{"name":"koltuk","p":"P2","zone":"iki yan","detail":"İki koltuk geçiş alanını sınırlıyor","count":2,"link":"bounds","uncertain":false}]}"""
        assertEquals(seats,SceneParser.parse(s).items.single())
        assertTrue(runCatching { SceneParser.parse(s.replace("İki koltuk geçiş alanını sınırlıyor","Sağa geç")) }.isFailure)
        assertTrue(runCatching{SceneParser.parse(s.replace("P2","P5"))}.isFailure)
    }
    @Test fun eventAlignmentRequiresGroundedSpeechAndReview() {
        val events=parseEvents("4000|10000|minder\n11000|23000|terlik",24000)
        assertTrue(runCatching {parseEvents("5|4|kutu",24000)}.isFailure)
        val r=ReplayRun("test",Model.LITE,24000,events,SpatialOptions(),Quality(),3000,"LOW")
        r.origin=20000
        val f=ReplayFrame(5000,25110,123)
        f.text="Bir minder görünüyor.";f.speech=27210;f.confirmed=setOf(0);r.frames.add(f)
        assertNull(r.export()["reviewed_missed_events"])
        r.reviewed=true
        r.status="tamamlandı"
        val out=r.export()
        assertEquals(1,out.getValue("reviewed_missed_events").jsonPrimitive.int)
        assertEquals(3100,out.getValue("events").jsonArray.first().jsonObject.getValue("confirmed_event_to_speech_ms").jsonPrimitive.int)
    }
}

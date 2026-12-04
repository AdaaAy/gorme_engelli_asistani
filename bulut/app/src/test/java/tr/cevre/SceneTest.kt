package tr.cevre

import org.junit.Assert.*
import org.junit.Test

class SceneTest {
    @Test fun roboticsUsesStandardImageEndpoint() {
        val model = Model.ROBOTICS
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-robotics-er-2-preview:generateContent",model.endpoint)
        assertEquals("LOW",model.level)
        assertTrue(Prompt.system.contains("point [y,x]"))
        assertNotEquals(Prompt.revision(Mode.SPATIAL), Prompt.revision(Mode.AUTO))
    }
    private val data = """{"version":"2","visibility":"good","summary":"Kaldırımda kutu var.","objects":[
        {"name":"kapı","relation":"other","placement":"surface","point":[],"uncertain":false,"box":[0,0,500,220]},
        {"name":"kutu","relation":"path","placement":"surface","point":[],"uncertain":false,"box":[240,350,810,650]}]}"""

    @Test fun geometry() {
        val items = SceneParser.parse(data).items
        assertEquals("solda",items[0].box!!.zone)
        assertEquals("ortada",items[1].box!!.zone)
        assertNull(items[1].distanceMeters)
        for (box in listOf("null","[]","[5,4,0,0]","[0,0,2,1001]"))
            assertNull(SceneParser.parse(data.replace("[0,0,500,220]",box)).items[0].box)
    }

    @Test fun rejectInvalid() {
        for (s in listOf("{}","{",data.replace("false","null"),
            data.replace("Kaldırımda kutu var.","Güvenli, devam edin.")))
            assertTrue(runCatching { SceneParser.parse(s) }.isFailure)
    }

    @Test fun priorityAndReappearance() {
        val policy = NotificationPolicy()
        val scene = SceneParser.parse(data)
        assertTrue(policy.choose(scene,Mode.AUTO)!!.contains("kutu"))
        assertNull(policy.choose(scene,Mode.AUTO))
        assertNull(policy.choose(scene,Mode.AUTO))
        policy.choose(scene.copy(items=emptyList()),Mode.AUTO)
        assertNotNull(policy.choose(scene,Mode.AUTO))
    }

    @Test fun poorImageOverridesDescription() {
        val scene = SceneParser.parse(data).copy(clear=false,items=emptyList())
        assertTrue(NotificationPolicy().choose(scene,Mode.DESCRIBE)!!.contains("net değil"))
        assertTrue(Prompt.schema.toString().contains("visibility"))
    }

    @Test fun pointIsIndependentAndContradictionsAreDiscarded() {
        val raw = data.replaceFirst("\"point\":[]","\"point\":[230,150]")
        assertEquals(Point(230,150),SceneParser.parse(raw).items.first().point)
        for (bad in listOf("[230,900]","[0]","[-1,5]","[\"1\",6]"))
            assertNull(SceneParser.parse(raw.replace("[230,150]",bad)).items.first().point)
        assertEquals("solda",SceneParser.parse(raw.replace("[0,0,500,220]","[]")).items.first().anchor!!.zone)
    }
    @Test fun changeAndJitter() {
        val policy = NotificationPolicy()
        fun see(x:Int,relation:Relation = Relation.path) = policy.choose(Scene(true,"Kutu",
            listOf(Finding("kutu",relation,false,null,Point(300,x)))),Mode.AUTO)
        assertNotNull(see(328))
        assertNull(see(341))
        assertNotNull(see(410))
        assertNotNull(see(610))
        assertNotNull(see(610,Relation.ground))
    }
    @Test fun multipleSimilarObjects() {
        val policy = NotificationPolicy()
        val first = Finding("kutu",Relation.path,false,null,Point(450,430))
        val scene = Scene(true,"İki kutu",listOf(first,first.copy(point=Point(450,560))))
        assertNotNull(policy.choose(scene,Mode.AUTO))
        assertNotNull(policy.choose(scene,Mode.AUTO))
        assertNull(policy.choose(scene,Mode.AUTO))
    }
    @Test fun budgetsAndExpiry() {
        val l = Limits(rpm=2)
        assertEquals(0L,l.delayMs(listOf(1000L),2000))
        assertEquals(59500L,l.delayMs(listOf(1000L,1500L),2000))
        assertEquals(0L,l.delayMs(listOf(1000L,1500L),61500))
        assertTrue(runCatching { Limits(rpm=0) }.isFailure)
        assertTrue(Notice("",1000,1,Mode.AUTO.ttl).expired(9000))
        assertFalse(Notice("",1000,1,Mode.DESCRIBE.ttl).expired(9000))
        assertTrue(cadences.keys.containsAll(listOf(-1,0,500,1000,2000,3000,5000,10000,15000)))
    }
}

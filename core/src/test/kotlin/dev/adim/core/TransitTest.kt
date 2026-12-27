package dev.adim.core

import kotlin.test.*
import java.io.File
import java.time.*

class TransitTest {
    private val points=List(5) { BusStop(it,Geo(38.4+it*.003,27.15),"Stop $it") }
    private val midnight=LocalDate.of(2026,12,28).atStartOfDay(izmirZone).toEpochSecond()
    private fun pattern(id:String,stops:List<BusStop>,at:Int)=BusPattern(id,0,20260101,20261231,127,stops,
        listOf(IntArray(2*stops.size){at+it/2*120}))
    @Test fun limits() {
        assertFalse(offerTransit(500.0))
        assertTrue(offerTransit(500.1))
    }
    @Test fun transferDirectionAndMissedDeparture() {
        val a=pattern("10",points.take(3),120)
        fun options(departure:Int)=Timetable(points.associateBy { it.code },listOf(a,pattern("20",points.drop(2),departure)))
        fun plans(t:Timetable)=t.plans(points.first().point,points.last().point,midnight)
        val change=plans(options(700)).first { it.rides.size==2 }
        assertEquals(listOf("10","20"),change.rides.map { it.line })
        assertTrue(plans(options(480)).none { it.rides.size==2 })
        assertTrue(options(700).plans(points.last().point,points.first().point,midnight).isEmpty())
        assertTrue(options(700).plans(points.first().point,points.last().point,midnight+50000).isEmpty())
    }
    @Test fun tracking() {
        val t=StopProgress(points.take(3))
        fun at(i:Int,s:Long,precision:Float=4f)=t.update(Fix(points[i].point,precision,s*1000000000),s*1000000000)
        assertEquals(0,at(0,1).index)
        assertEquals(RideStatus.TRACKING,at(0,4).status)
        assertEquals(RideStatus.UNCERTAIN,at(2,5).status)
        assertEquals(0,at(1,35).index)
        assertEquals(0,at(1,35).index)
        assertEquals(RideStatus.PREPARE,at(1,38).status)
        assertEquals(RideStatus.UNCERTAIN,at(2,52,35f).status)
        assertEquals(1,at(2,59).index)
        assertEquals(RideStatus.NEAR_TARGET,at(2,62).status)
        assertEquals(RideStatus.UNCERTAIN,t.update(null,80_000_000_000).status)
    }
    @Test fun staleOutOfOrderAndDoubleStopsCannotAdvance() {
        val repeated=StopProgress(listOf(points[0],points[1],points[1],points[3]))
        for(i in 0..4) {
            val t=(i+1)*1_000_000_000L
            assertEquals(RideStatus.UNCERTAIN,repeated.update(Fix(points[1].point,6f,t),t).status)
        }
        val tracker=StopProgress(points)
        assertEquals(RideStatus.UNCERTAIN,tracker.update(Fix(points[1].point,5f,1L),10_000_000_000L).status)
        assertEquals(0,tracker.update(Fix(points[3].point,4f,14_000_000_000L),14_000_000_000L).index)
        assertEquals(0,tracker.update(Fix(points[3].point,4f,13_000_000_000L),15_000_000_000L).index)
    }
    @Test fun partialRouteStopsAtMapBoundary() {
        val a=Geo(38.0,27.0)
        val b=Geo(38.0002,27.0)
        val route=FootRoute(listOf(a,b),partial=true)
        val sample=Fix(b,3f,1000)
        assertEquals(RouteState.PATH_END,RouteTracker(route).hint(1000,sample,null).state)
    }
    @Test fun izmirSnapshot() {
        val source=File("../app/src/main/assets/eshot.gtfs")
        if(!source.exists()) return
        val table=Timetable.read(source.inputStream())
        val a=table.stops.getValue(40025)
        val b=Geo(38.4189,27.1287)
        for(hour in listOf(8,12,17)) {
            val options=table.plans(a.point,b,midnight+hour*3600)
            println("Buca Heykel $hour "+options.map { plan -> plan.rides.joinToString { "${it.line} ${it.start.name} ${it.start.code} → ${it.end.name} ${it.end.code} (${it.direction}) ${it.time(it.departure)}" } })
            assertTrue(options.isNotEmpty())
            assertTrue(options.any { it.rides.size==1 })
            val ride=options.first { it.rides.size==1 }.rides.single()
            val tracker=StopProgress(ride.stops)
            var progress=RideProgress()
            for((i,stop) in ride.stops.withIndex()) {
                val stamp=(1+120*i)*1_000_000_000L
                for(elapsed in 0L..3L) {
                    val t=stamp+elapsed*1_000_000_000L
                    progress=tracker.update(Fix(stop.point,4f,t),t)
                }
                if(i==ride.stops.lastIndex-1) assertEquals(RideStatus.PREPARE,progress.status)
            }
            assertEquals(RideStatus.NEAR_TARGET,progress.status)
        }
        assertTrue(table.plans(a.point,b,midnight+86400L*80).isEmpty())
    }
}

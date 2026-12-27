package dev.adim.core

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream
import kotlin.math.*

val izmirZone:ZoneId=ZoneId.of("Europe/Istanbul")
fun offerTransit(walkingMetres:Double)=walkingMetres>500.0
data class BusStop(val code:Int,val point:Geo,val name:String)

class BusPattern(val line:String,val direction:Int,val from:Int,val until:Int,val days:Int,
                 val stops:List<BusStop>,val trips:List<IntArray>) {
    fun runs(day:LocalDate):Boolean {
        val key=day.year*10000+day.monthValue*100+day.dayOfMonth
        return key in from..until && (days and (1 shl (day.dayOfWeek.value-1)))!=0
    }
}

data class Ride(val pattern:BusPattern,val board:Int,val exit:Int,val departure:Long,val arrival:Long) {
    val stops get()=pattern.stops.subList(board,exit+1)
    val start get()=pattern.stops[board]
    val end get()=pattern.stops[exit]
    val line get()=pattern.line
    val direction get()=pattern.stops.last().name
    fun time(at:Long):String=Instant.ofEpochSecond(at).atZone(izmirZone).format(DateTimeFormatter.ofPattern("HH:mm"))
}

data class BusPlan(val rides:List<Ride>,val before:Int,val after:Int) {
    val walk get()=before+after
    val finish get()=rides.last().arrival+walkTime(after)
    // Prefer fewer changes and shorter pedestrian legs over a marginally faster trip.
    val cost get()=finish+walk+(rides.size-1)*600
}
private fun walkTime(metres:Int)=ceil(1.35*metres).toLong()

class Timetable(val stops:Map<Int,BusStop>,val patterns:List<BusPattern>) {
    companion object {
        fun read(source:InputStream):Timetable {
            DataInputStream(BufferedInputStream(GZIPInputStream(source,65536),65536)).use { f ->
                fun count(limit:Int=20000)=f.readInt().also { require(it in 1..limit) }
                fun text()=ByteArray(count(2048)).also { f.readFully(it) }.toString(Charsets.UTF_8)
                check(f.readInt()==0x45534831)
                val stops=HashMap<Int,BusStop>()
                repeat(count(100000)) {
                    val id=f.readInt()
                    stops[id]=BusStop(id,Geo(f.readInt()/1e6,f.readInt()/1e6),text())
                }
                val patterns=List(count()) {
                    val line=text()
                    val direction=f.readInt()
                    val from=f.readInt()
                    val until=f.readInt()
                    val days=f.readInt()
                    val path=List(count(1500)) { stops.getValue(f.readInt()) }
                    val trips=List(count(5000)) { IntArray(2*path.size) { f.readInt() } }
                    BusPattern(line,direction,from,until,days,path,trips)
                }
                check(f.read()==-1)
                return Timetable(stops,patterns)
            }
        }
    }

    private data class Reach(val at:Long,val walk:Int,val ride:Ride?)
    private data class Run(val pattern:BusPattern,val midnight:Long)
    fun covers(day:LocalDate)=patterns.any { it.runs(day) }

    /** Two rounds. A transfer is possible only at the identical physical stop code.
     * Walking estimates are used for ranking only. Actual walking routes come from FootService. */
    fun plans(start:Geo,end:Geo,now:Long):List<BusPlan> {
        val today=Instant.ofEpochSecond(now).atZone(izmirZone).toLocalDate()
        if(!covers(today)) return emptyList()
        val origins=mutableMapOf<Int,Reach>()
        val targets=mutableMapOf<Int,Int>()
        val maxWalk=min(950.0,start.distance(end)*.6)
        for(s in stops.values) {
            val a=start.distance(s.point).roundToInt()
            val b=end.distance(s.point).roundToInt()
            if(a<=maxWalk) origins[s.code]=Reach(now+walkTime(a)+90,a,null)
            if(b<=maxWalk) targets[s.code]=b
        }
        if(origins.isEmpty() || targets.isEmpty()) return emptyList()
        val active=(-1L..1L).flatMap { offset ->
            val day=today.plusDays(offset)
            val epoch=day.atStartOfDay(izmirZone).toEpochSecond()
            patterns.filter { it.runs(day) && epoch+it.trips.last().last()>=now &&
                epoch+it.trips.first().first()<=now+14400 }.map { Run(it,epoch) }
        }
        val results=mutableMapOf<String,BusPlan>()
        val changes=mutableMapOf<Int,Reach>()
        fun scan(first:Boolean) {
            val from=if(first) origins else changes
            for((p,base) in active) {
                if(!first && p.stops.none { it.code in targets }) continue
                for(i in 0 until p.stops.lastIndex) {
                    val entry=from[p.stops[i].code] ?: continue
                    if(entry.ride?.line==p.line) continue
                    val times=p.trips.asSequence().filter { base+it[i*2+1] in entry.at..entry.at+7200 }
                        .minByOrNull { it[i*2+1] } ?: continue
                    val depart=base+times[i*2+1]
                    for(j in i+1..p.stops.lastIndex) {
                        val id=p.stops[j].code
                        val arrive=base+times[j*2]
                        if(arrive<=depart || arrive>now+14400) continue
                        val ride=Ride(p,i,j,depart,arrive)
                        if(first) {
                            val prior=changes[id]
                            if(prior==null || arrive+240+entry.walk<prior.at+prior.walk)
                                changes[id]=Reach(arrive+240,entry.walk,ride)
                        }
                        val after=targets[id] ?: continue
                        if(entry.walk+after>=start.distance(end) || p.stops[i].code==id) continue
                        val plan=BusPlan(listOfNotNull(entry.ride,ride),entry.walk,after)
                        val key=plan.rides.joinToString("/") { it.line }
                        if(plan.cost<(results[key]?.cost ?: Long.MAX_VALUE)) results[key]=plan
                    }
                }
            }
        }
        scan(true)
        scan(false)
        return results.values.sortedBy { it.cost }.take(4)
    }
}

enum class RideStatus { WAITING, TRACKING, UNCERTAIN, PREPARE, NEAR_TARGET }
data class RideProgress(val index:Int=0,val status:RideStatus=RideStatus.WAITING)

/** Only a confirmed boarding starts this tracker. No GPS observation authorises alighting. */
class StopProgress(private val stops:List<BusStop>) {
    init { require(stops.size>=2) }
    private var index=0
    private var lastConfirmed=0L
    private var candidate=-1
    private var since=0L
    private var last:Fix?=null
    private var status=RideStatus.WAITING
    fun update(f:Fix?,now:Long):RideProgress {
        fun uncertain():RideProgress {
            candidate=-1
            status=RideStatus.UNCERTAIN
            return RideProgress(index,status)
        }
        if(f==null || f.accuracy !in .1f..25f || now-f.time !in 0..8_000_000_000L) return uncertain()
        val prior=last
        if(prior!=null) {
            if(f.time<=prior.time) return RideProgress(index,status)
            val elapsed=(f.time-prior.time)/1e9
            if(prior.point.distance(f.point)>elapsed*42+prior.accuracy+f.accuracy+5) return uncertain()
            if(elapsed>8) candidate=-1
        }
        last=f
        val nearby=(index..stops.lastIndex).filter { f.point.distance(stops[it].point)+f.accuracy<=55 }
        if(nearby.size>1) return uncertain()
        val next=nearby.singleOrNull()
        if(next==null) {
            candidate=-1
            if(index==stops.lastIndex || (lastConfirmed!=0L && now-lastConfirmed>180_000_000_000L) ||
                (index>0 && f.point.distance(stops[index-1].point)+f.accuracy<=55) ||
                (index..min(index+2,stops.lastIndex)).all { f.point.distance(stops[it].point)>900 })
                return uncertain()
            return RideProgress(index,status)
        }
        // Reacquire after a missed stop only with a second, independent observation.
        if(next>index+2) return uncertain()
        if(next!=candidate) {
            candidate=next
            since=f.time
        } else if(f.time-since>=2_000_000_000L) {
            index=next
            lastConfirmed=f.time
            status=when(stops.lastIndex-index) {
                0 -> RideStatus.NEAR_TARGET
                1 -> RideStatus.PREPARE
                else -> RideStatus.TRACKING
            }
        }
        return RideProgress(index,status)
    }
}

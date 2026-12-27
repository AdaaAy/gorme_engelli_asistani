package dev.adim.core

enum class Routing {
    LOCAL, AUTO, GOOGLE, WALK_ONLY;
    val network get()=this==GOOGLE || this==AUTO
    val transit get()=this!=WALK_ONLY
}

/** Each vehicle has its own approach, including a possible transfer on foot.
 * No invented stop IDs or estimated intermediate stations. Times are Unix seconds. */
data class Station(val name:String,val point:Geo)
data class VehicleLeg(
    val line:String,val vehicle:String,val direction:String,val board:Station,val exit:Station,
    val departure:Long,val arrival:Long,val count:Int?,val approach:FootRoute?,
    val agencies:List<String>
)
data class TransitRoute(val vehicles:List<VehicleLeg>,val lastWalk:FootRoute?,val warnings:List<String>) {
    init {
        require(vehicles.isNotEmpty())
        require(vehicles.all { it.arrival>it.departure && it.line.isNotBlank() })
        require(vehicles.zipWithNext().all { (a,b)->a.arrival<=b.departure })
    }

    /** Only the boundary between a vehicle and the next WALK is uncertain.
     * A fresh replacement path starts at the user's own position. */
    fun exitGap(index:Int):Boolean {
        if(index==0) return false
        val start=vehicles[index].approach?.line?.first() ?: return false
        return vehicles[index-1].exit.point.distance(start)>25
    }
}

/** Endpoint-only watch. GPS proximity is never a stop count or an instruction to alight. */
class ExitWatch(private val target:Geo) {
    private var last:Fix?=null
    private var first:Fix?=null
    private var candidate=RideStatus.WAITING
    private var current=RideStatus.WAITING

    fun update(f:Fix?,now:Long):RideProgress {
        val prev=last
        if(f==null || f.accuracy !in .1f..25f || now-f.time !in 0..8_000_000_000L ||
            prev!=null && (f.time<prev.time || f.time>prev.time &&
            f.point.distance(prev.point)>(f.time-prev.time)/1e9*45+f.accuracy+prev.accuracy+5)) {
            first=null
            current=RideStatus.UNCERTAIN
            return RideProgress(status=current)
        }
        if(prev?.time==f.time) return RideProgress(status=current)
        if(prev!=null && f.time-prev.time>8_000_000_000L) {
            first=null
            current=RideStatus.UNCERTAIN
        }
        last=f
        val radius=target.distance(f.point)+f.accuracy
        val status=when {
            radius<=60 -> RideStatus.NEAR_TARGET
            radius<=280 -> RideStatus.PREPARE
            else -> RideStatus.TRACKING
        }
        val start=first
        if(start==null || candidate!=status) {
            first=f
            candidate=status
            if(current==RideStatus.NEAR_TARGET && status!=current) current=RideStatus.UNCERTAIN
        } else if(f.time-start.time>=2_000_000_000L) current=status
        return RideProgress(status=current)
    }
}

package dev.adim.core

import kotlin.math.*

/**
 * Places where a walking route may cross a vehicle road, as metres along the route. From map data:
 * where the route line cuts a road line, and marked crossings beside the route. The map is incomplete,
 * so no entry says nothing about the road ahead, and no entry ever means that crossing is safe.
 */
fun crossings(line:List<Geo>,roads:List<List<Geo>>,marked:List<Geo>):List<Double> {
    val origin=line.firstOrNull() ?: return emptyList()
    fun x(p:Geo)=origin.east(p)
    fun y(p:Geo)=origin.north(p)
    val found=ArrayList<Double>()
    var offset=0.0
    for(i in 1..line.lastIndex) {
        val a=line[i-1]; val b=line[i]
        val ax=x(a); val ay=y(a); val dx=x(b)-ax; val dy=y(b)-ay
        val length=hypot(dx,dy)
        for(road in roads) for(j in 1..road.lastIndex) {
            val cx=x(road[j-1]); val cy=y(road[j-1]); val ex=x(road[j])-cx; val ey=y(road[j])-cy
            val cross=dx*ey-dy*ex
            // A route that runs along a road is not crossing it.
            if(abs(cross)<.34*length*hypot(ex,ey)) continue
            val t=((cx-ax)*ey-(cy-ay)*ex)/cross
            val u=((cx-ax)*dy-(cy-ay)*dx)/cross
            if(t in 0.0..1.0 && u in .001..(.999)) found.add(offset+t*length)
        }
        for(node in marked) {
            val t=(((x(node)-ax)*dx+(y(node)-ay)*dy)/(length*length).coerceAtLeast(.0001)).coerceIn(0.0,1.0)
            if(hypot(x(node)-ax-t*dx,y(node)-ay-t*dy)<=8) found.add(offset+t*length)
        }
        offset+=length
    }
    // Two carriageways or a marking beside the cut are one crossing.
    val merged=ArrayList<Double>()
    var last=-100.0
    for(d in found.sorted()) { if(d-last>15) merged.add(d); last=d }
    return merged
}

package dev.adim.lab.route

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.*
import android.location.*
import android.os.Build
import android.os.Bundle
import android.os.Looper
import dev.adim.core.*
import java.io.Closeable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.*

fun hasGpsPermission(ctx:Context) =
    ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED

/** Only foreground subscriptions. Coordinates and bearings are never sent to SessionLog. */
class Gps(ctx:Context,route:FootRoute?=null,reroute:Boolean=false,private val report:(Fix?)->Unit={}):
    Closeable,LocationListener,SensorEventListener {
    private val lm=ctx.getSystemService(LocationManager::class.java)
    private val sm=ctx.getSystemService(SensorManager::class.java)
    @Volatile private var tracker=route?.let(::RouteTracker)
    private val destination=route?.onlineTarget?.takeIf { reroute }
    private val google=route?.google==true
    private val worker=destination?.let { Executors.newSingleThreadExecutor() }
    private var request:Future<FootRoute>?=null
    private val gate=DetourGate()
    private var refresh=Refresh.IDLE
    private var refreshedAt=0L
    private val fusion=HeadingFusion()
    private val lookup=route?.takeIf { it.crossingsAt==null }?.let { wanted ->
        Executors.newSingleThreadExecutor().also { pool ->
            pool.execute {
                runCatching { CrossingService.fetch(wanted.line) }
                    .onSuccess { wanted.crossingsAt=it; wanted.crossingsFailed=false }
                    .onFailure { wanted.crossingsFailed=true }
            }
            pool.shutdown()
        }
    }
    fun pose(p:Odom) { fusion.pose(p) }
    fun trackingLost() {
        fusion.clear()
        tracker?.resetVision()
    }
    fun observe(branch:Branch?,now:Long) { tracker?.observe(branch,now) }
    @Volatile private var fix:Fix?=null
    @Volatile private var heading:Heading?=null
    @Volatile private var moving:Location?=null
    @Volatile private var denied=true
    private var closed=false
    private var declination=0f
    private val rotation=FloatArray(9)
    @SuppressLint("MissingPermission")
    fun start(ctx:Context):Boolean {
        if (!hasGpsPermission(ctx)) return false
        return try {
            if(!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) return false
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER,800L,0f,this,Looper.getMainLooper())
            denied=false
            if (tracker!=null) sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
                sm.registerListener(this,it,SensorManager.SENSOR_DELAY_UI)
            }
            true
        } catch (_:Exception) { close(); false }
    }
    override fun onLocationChanged(location:Location) {
        if(closed || !location.hasAccuracy() || location.latitude !in -85.0..85.0 ||
            location.longitude !in -180.0..180.0 || !location.accuracy.isFinite()) return
        val t=location.elapsedRealtimeNanos
        if(t<=(fix?.time ?: 0L)) return
        declination=GeomagneticField(location.latitude.toFloat(),location.longitude.toFloat(),
            location.altitude.toFloat(),System.currentTimeMillis()).declination
        val sample=Fix(Geo(location.latitude,location.longitude),location.accuracy,t)
        fix=sample
        moving=location.takeIf { it.hasBearing() && it.hasSpeed() }
        report(sample)
    }
    override fun onProviderDisabled(provider:String) { denied=true; fix=null; heading=null; moving=null; report(null) }
    override fun onProviderEnabled(provider:String) { denied=false }
    @Deprecated("Android compatibility") override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?) {}
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) {
        if(accuracy<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) heading=null
    }
    override fun onSensorChanged(e:SensorEvent) {
        if(closed || fix==null || e.accuracy<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM ||
            (e.values.size>=5 && e.values[4]>.35f)) { heading=null; return } // -1: the device gives no error estimate
        SensorManager.getRotationMatrixFromVector(rotation,e.values)
        // The rear camera faces -Z in device coordinates. Android world axes are east/north/up.
        val east=-rotation[2].toDouble()
        val north=-rotation[5].toDouble()
        heading=if(hypot(east,north)<.6) null else
            Heading(Math.toDegrees(atan2(east,north))+declination,e.timestamp)
    }
    fun hint(t:Long):RouteHint {
        if(denied) return RouteHint(RouteState.DENIED)
        val f=fix
        if(f!=null && f.usable(t)) fusion.match(f)
        val fitted=fusion.heading(t)
        // A tablet held flat or a disturbed magnet sensor gives no compass heading; walking still gives one.
        val course=moving?.let { courseHeading(it.bearing,it.speed,
            if(Build.VERSION.SDK_INT>=26 && it.hasBearingAccuracy()) it.bearingAccuracyDegrees else null,
            it.elapsedRealtimeNanos,t) }
        val direction=fitted ?: heading ?: course
        var hint=tracker?.hint(t,f,direction,fusion.travel(t,f)) ?: RouteHint(RouteState.FIX)
        val pending=request
        if(pending!=null && pending.isDone) {
            request=null
            val replacement=runCatching { pending.get() }.getOrNull()
            if(replacement!=null && f!=null && f.usable(t) && hint.state==RouteState.OFF &&
                f.point.distance(replacement.line.first())<20) {
                tracker=RouteTracker(replacement)
                hint=tracker!!.hint(t,f,direction)
                refresh=Refresh.UPDATED
            } else refresh=if(hint.state==RouteState.OFF) Refresh.FAILED else Refresh.IDLE
            refreshedAt=t
        } else if(pending==null && t-refreshedAt>8_000_000_000L) refresh=Refresh.IDLE
        if(destination!=null && worker!=null && request==null && gate.shouldRefresh(hint.state,f,t) && f!=null) {
            refresh=Refresh.REQUEST
            request=worker.submit<FootRoute> {
                if(google) RouteAccess.walk(f.point,destination,finalWalk=false) else FootService.fetch(f.point,destination)
            }
        }
        return hint.copy(alignment=if(fitted!=null) fusion.alignment else null,
            refresh=refresh,alignedSamples=fusion.count)
    }
    override fun close() {
        closed=true
        request?.cancel(true)
        worker?.shutdownNow()
        lookup?.shutdownNow()
        runCatching { lm.removeUpdates(this) }
        sm.unregisterListener(this)
        fix=null
        heading=null
    }
}

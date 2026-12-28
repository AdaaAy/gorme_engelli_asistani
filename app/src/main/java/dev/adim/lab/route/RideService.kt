package dev.adim.lab.route

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import dev.adim.core.*
import dev.adim.lab.MainActivity
import dev.adim.lab.Preferences
import dev.adim.lab.R
import dev.adim.lab.Reader
import dev.adim.lab.model.now
import kotlinx.coroutines.flow.MutableStateFlow

/** The route lives in memory. Never resume a stale ride after process death. */
internal class RideService:Service() {
    companion object {
        private const val CHANNEL="bus.stops"
        private const val ID=412
        private const val CANCEL="dev.adim.lab.transit.STOP"
        var active:Trip?=null
            private set
        val progress=MutableStateFlow<RideProgress?>(null)
        fun begin(ctx:Context,trip:Trip):Boolean {
            if(trip.demo || trip.leg!=Leg.RIDE || !hasGpsPermission(ctx)) return false
            active=trip
            progress.value=RideProgress()
            return runCatching {
                checkNotNull(ctx.startForegroundService(Intent(ctx,RideService::class.java)))
                true
            }.getOrElse { end(ctx); false }
        }
        fun end(ctx:Context) {
            active=null
            progress.value=null
            ctx.stopService(Intent(ctx,RideService::class.java))
        }
    }
    private var gps:Gps?=null
    private var last:Fix?=null
    private var speech:Reader?=null
    private val handler=Handler(Looper.getMainLooper())
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private var owner:Trip?=null

    private fun notification(text:String):Notification {
        val open=PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE)
        val stop=PendingIntent.getService(this,2,Intent(this,RideService::class.java).setAction(CANCEL),PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.ride_notification)).setContentText(text)
            .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null,getString(R.string.ride_stop),stop).build()).build()
    }
    override fun onBind(intent:Intent?)=null
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val trip=active
        if(intent?.action==CANCEL || trip==null) {
            active=null; progress.value=null; stopSelf()
            return START_NOT_STICKY
        }
        owner=trip
        val ride=trip.ride
        val vehicle=trip.vehicle
        fun message(p:RideProgress)=if(vehicle!=null) vehicleMessage(this,vehicle,p)
            else rideMessage(this,requireNotNull(ride),p)
        handler.removeCallbacksAndMessages(null)
        gps?.close(); speech?.close(); last=null
        try {
            manager.createNotificationChannel(NotificationChannel(CHANNEL,getString(R.string.ride_notification),NotificationManager.IMPORTANCE_LOW))
            val note=notification(message(RideProgress()))
            if(Build.VERSION.SDK_INT>=29) startForeground(ID,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(ID,note)
            val prefs=Preferences.load(this)
            speech=if(prefs.speech) Reader(this,prefs.rate) else null
            val tracker=ride?.let { StopProgress(it.stops) }
            val endpoint=vehicle?.let { ExitWatch(it.exit.point) }
            gps=Gps(this) { last=it }
            check(gps!!.start(this))
            val started=now()
            speech?.say(message(RideProgress()))
            handler.post(object:Runnable {
                private var previous:RideProgress?=null
                override fun run() {
                    if(active!==trip) return
                    val t=now()
                    val current=if(last==null && t-started<8_000_000_000L) RideProgress()
                        else endpoint?.update(last,t) ?: requireNotNull(tracker).update(last,t)
                    if(previous!=current) {
                        val text=message(current)
                        progress.value=current
                        if(current.status!=RideStatus.WAITING && (current.status!=RideStatus.TRACKING ||
                            previous?.status!=RideStatus.TRACKING || ride!=null && ride.stops.lastIndex-current.index==3))
                            speech?.say(text)
                        runCatching { manager.notify(ID,notification(text)) }
                        previous=current
                    }
                    handler.postDelayed(this,800)
                }
            })
        } catch (_:Exception) { active=null; progress.value=null; stopSelf() }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        speech?.close(); gps?.close()
        if(owner===active) { active=null; progress.value=null }
        super.onDestroy()
    }
}

internal fun rideMessage(ctx:Context,ride:Ride,p:RideProgress)=when(p.status) {
    RideStatus.WAITING -> ctx.getString(R.string.ride_start,ride.line,ride.end.name)
    RideStatus.UNCERTAIN -> ctx.getString(R.string.ride_unsure)
    RideStatus.TRACKING -> ctx.getString(R.string.ride_count,ride.stops[p.index].name,ride.stops.lastIndex-p.index)
    RideStatus.PREPARE -> ctx.getString(R.string.ride_prepare,ride.end.name)
    RideStatus.NEAR_TARGET -> ctx.getString(R.string.ride_target,ride.end.name)
}

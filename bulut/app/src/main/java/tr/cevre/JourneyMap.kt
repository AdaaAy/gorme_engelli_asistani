package tr.cevre

import android.content.Context
import android.graphics.Color
import android.widget.FrameLayout
import android.widget.TextView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import androidx.core.view.doOnLayout
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions

/** The existing green interface owns all controls; the map only displays geographic information. */
internal class JourneyMap(context: Context, owner: LifecycleOwner, private val follow: Boolean = false) : FrameLayout(context), DefaultLifecycleObserver {
    private var view: MapView? = null
    private var map: GoogleMap? = null
    private var shown = RouteView()
    private var drawn: JourneyRoute? = null
    private var marker: Marker? = null
    private var centered: com.google.android.gms.maps.model.LatLng? = null

    init {
        if (BuildConfig.MAPS_AVAILABLE) {
            view = MapView(context).also { addView(it, LayoutParams(-1, -1)) }
            owner.lifecycle.addObserver(this)
        } else {
            addView(TextView(context).apply {
                setText(R.string.route_keys_missing)
                gravity = android.view.Gravity.CENTER
            }, LayoutParams(-1, -1))
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        view?.onCreate(null)
        view?.getMapAsync {
            map = it
            it.setMapStyle(MapStyleOptions.loadRawResourceStyle(context, R.raw.journey_map_style))
            it.uiSettings.isMapToolbarEnabled = false
            it.uiSettings.isIndoorLevelPickerEnabled = false
            it.uiSettings.isCompassEnabled = true
            it.uiSettings.isScrollGesturesEnabled = false
            it.uiSettings.isZoomGesturesEnabled = false
            it.uiSettings.isTiltGesturesEnabled = false
            it.uiSettings.isRotateGesturesEnabled = false
            draw()
        }
    }
    override fun onStart(owner: LifecycleOwner) { view?.onStart() }
    override fun onResume(owner: LifecycleOwner) { view?.onResume() }
    override fun onPause(owner: LifecycleOwner) { view?.onPause() }
    override fun onStop(owner: LifecycleOwner) { view?.onStop() }
    override fun onDestroy(owner: LifecycleOwner) { view?.onDestroy(); map = null; view = null }

    fun show(value: RouteView) {
        if (shown == value) return
        shown = value
        draw()
    }

    private fun draw() {
        val google = map ?: return
        val route = shown.route
        if (drawn !== route) {
            google.clear()
            marker = null
            centered = null
            drawn = route
            if (route != null) {
                google.addPolyline(PolylineOptions().addAll(route.points).color(Color.rgb(20, 104, 64)).width(12f))
                google.addMarker(MarkerOptions().position(route.points.last()).title(context.getString(R.string.route_destination)))
                val bounds = LatLngBounds.builder().apply { route.points.forEach { include(it) } }.build()
                if (!follow) doOnLayout {
                    if (drawn === route && width > 0 && height > 0) {
                        val padding = minOf((40 * resources.displayMetrics.density).toInt(), width / 3, height / 3)
                        google.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, width, height, padding))
                    }
                }
            }
        }
        val position = shown.position
        if (position == null) { marker?.remove(); marker = null }
        else if (marker == null) {
            marker = google.addMarker(MarkerOptions().position(position).title(context.getString(R.string.current_location))
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)))
        } else marker?.position = position
        if (follow && position != null && (centered?.let { distance(it, position) > 5 } != false)) {
            centered = position
            google.animateCamera(CameraUpdateFactory.newLatLngZoom(position, 17f))
        }
    }
}

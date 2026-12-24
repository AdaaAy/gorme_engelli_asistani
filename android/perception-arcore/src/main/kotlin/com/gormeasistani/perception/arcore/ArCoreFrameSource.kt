package com.gormeasistani.perception.arcore

import android.graphics.Bitmap
import com.gormeasistani.core.metrics.LatencyRecorder
import com.gormeasistani.core.metrics.NoOpLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.perception.depth.Availability
import com.gormeasistani.perception.depth.DepthKind
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.depth.DepthProvider
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.FrameSource
import com.gormeasistani.perception.frame.NormRect
import com.gormeasistani.perception.frame.PixelFormat
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Aynı ARCore karesinin görüntüsünü ve kutuya göre mesafesini birlikte taşır. */
class ArCoreFrameSource(private val clock: MonotonicClock) : FrameSource, DepthProvider {
    private val output = MutableSharedFlow<Frame>(
        extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val frames = output.asSharedFlow()
    internal val hasSubscribers get() = output.subscriptionCount.value > 0
    private val snapshots = LinkedHashMap<Long, ArCoreObjectFrame>()
    private val latency = AtomicReference<LatencyRecorder>(NoOpLatencyRecorder)
    private var lastTracking: String? = null
    override val id = "arcore-frame-depth"
    override val kind = DepthKind.METRIC
    override suspend fun availability() = Availability.Supported

    fun startLatencyRecording(recorder: LatencyRecorder) {
        lastTracking = null
        latency.set(recorder)
    }

    fun stopLatencyRecording(recorder: LatencyRecorder) {
        latency.compareAndSet(recorder, NoOpLatencyRecorder)
    }

    internal fun publish(snapshot: ArCoreObjectFrame) {
        val bitmap = Bitmap.createBitmap(snapshot.colors, snapshot.width, snapshot.height, Bitmap.Config.ARGB_8888)
        val pixels = ByteBuffer.allocateDirect(snapshot.width * snapshot.height * 4)
        try {
            bitmap.copyPixelsToBuffer(pixels)
        } finally {
            bitmap.recycle()
        }
        pixels.flip()
        val readyAt = clock.nowNanos()
        val frame = Frame(snapshot.capturedAtNs, snapshot.width, snapshot.height, 0,
            PixelFormat.RGBA_8888, pixels, readyAt)
        synchronized(snapshots) {
            snapshots[frame.timestampNs] = snapshot
            if (snapshots.size > 8) snapshots.remove(snapshots.keys.first())
        }
        latency.get().record(frame.timestampNs, PipelineStage.CAMERA_FRAME_AVAILABLE, readyAt)
        latency.get().recordEvent(frame.timestampNs, PipelineStage.SENSOR_STATUS, readyAt,
            mapOf("depth_status" to snapshot.depthStatus,
                "valid_depth_samples" to snapshot.validDepthSamples.toString(), "depth_grid_samples" to "1024"))
        output.tryEmit(frame)
    }

    internal fun reportTracking(state: String, failure: String) {
        val status = "$state:$failure"
        if (lastTracking == status) return
        lastTracking = status
        latency.get().recordEvent(null, PipelineStage.SENSOR_STATUS, clock.nowNanos(),
            mapOf("arcore_tracking" to state, "arcore_tracking_failure" to failure))
    }

    override suspend fun estimate(frame: Frame): DepthMap? {
        val snapshot = synchronized(snapshots) { snapshots[frame.timestampNs] } ?: return null
        return object : DepthMap {
            override val frameTimestampNs = frame.timestampNs
            override fun distanceIn(box: NormRect): Meters? =
                snapshot.distanceMeters(box)?.let(::Meters)
        }
    }

    override fun close() {
        synchronized(snapshots) { snapshots.clear() }
    }
}

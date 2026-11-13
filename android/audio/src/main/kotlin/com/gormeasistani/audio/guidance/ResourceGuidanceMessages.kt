package com.gormeasistani.audio.guidance

import android.content.Context
import com.gormeasistani.audio.R
import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Risk
import kotlin.math.floor

/** Metinleri `strings.xml`'den okur (Türkçe, bkz. `res/values/strings.xml`). */
class ResourceGuidanceMessages(context: Context) : GuidanceMessages {
    private val resources = context.applicationContext.resources

    override fun describe(guidance: Guidance): String? = when (guidance) {
        is Guidance.Warn -> describeWarn(guidance)
        is Guidance.StopAndScan -> resources.getString(stopAndScanRes(guidance.reason))
        is Guidance.Clear -> null
    }

    private fun describeWarn(warn: Guidance.Warn): String {
        val where = resources.getString(directionRes(warn.direction))
        val message = warn.distance
            ?.let { resources.getString(R.string.audio_warn_with_distance, where, distancePhrase(it)) }
            ?: resources.getString(R.string.audio_warn_no_distance, where)
        return if (warn.level == Risk.CRITICAL) {
            resources.getString(R.string.audio_critical_wrapper, message)
        } else {
            message
        }
    }

    /** Aşağı yuvarlanır: mesafeyi olduğundan uzak söylemek güvenli değildir. */
    private fun distancePhrase(distance: Meters): String {
        val wholeMeters = floor(distance.value).toInt()
        return if (wholeMeters < 1) {
            resources.getString(R.string.audio_distance_under_one)
        } else {
            resources.getString(R.string.audio_distance_meters, wholeMeters)
        }
    }

    private fun directionRes(direction: Direction): Int = when (direction) {
        Direction.LEFT -> R.string.audio_direction_left
        Direction.SLIGHT_LEFT -> R.string.audio_direction_slight_left
        Direction.AHEAD -> R.string.audio_direction_ahead
        Direction.SLIGHT_RIGHT -> R.string.audio_direction_slight_right
        Direction.RIGHT -> R.string.audio_direction_right
    }

    private fun stopAndScanRes(reason: Guidance.StopAndScan.Reason): Int = when (reason) {
        Guidance.StopAndScan.Reason.LOW_CONFIDENCE -> R.string.audio_stop_low_confidence
        Guidance.StopAndScan.Reason.CAMERA_UNAVAILABLE -> R.string.audio_stop_camera_unavailable
        Guidance.StopAndScan.Reason.PIPELINE_STALLED -> R.string.audio_stop_pipeline_stalled
        Guidance.StopAndScan.Reason.POOR_VISIBILITY -> R.string.audio_stop_poor_visibility
        Guidance.StopAndScan.Reason.DEPTH_UNAVAILABLE -> R.string.audio_stop_depth_unavailable
    }
}

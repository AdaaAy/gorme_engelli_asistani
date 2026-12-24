package com.gormeasistani

import android.content.Context
import android.os.Build
import com.gormeasistani.perception.frame.FrameSource
import com.gormeasistani.perception.arcore.ArCoreFrameSource
import org.json.JSONObject
import java.io.File

/** Debug deneyi bağlamı; eksikler tahmin edilmez ve özette görünür. */
internal fun benchmarkSession(context: Context, source: FrameSource, extended: Boolean,
                              depthEnabled: Boolean): Map<String, String> = buildMap {
    put("device_model", "${Build.MANUFACTURER} ${Build.MODEL}")
    put("android_version", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    put("commit", BuildConfig.SOURCE_COMMIT)
    put("source_dirty", BuildConfig.SOURCE_DIRTY.toString())
    put("apk_version", "${BuildConfig.APPLICATION_ID}:${BuildConfig.VERSION_NAME}:${BuildConfig.VERSION_CODE}:${BuildConfig.BUILD_TYPE}")
    put("camera_source", if (source is ArCoreFrameSource) "ARCORE" else "CAMERAX")
    put("semantic_candidate", BuildConfig.SEMANTIC_CANDIDATE)
    put("depth_validated_for_guidance", "false")
    put("engine", "ONNX_RUNTIME_CPU:${BuildConfig.INFERENCE_ENGINE_VERSION};intra_threads=2;inter_threads=1")
    val manifest = runCatching {
        JSONObject(context.assets.open("models.json").bufferedReader().use { it.readText() })
            .getJSONObject("models")
    }.getOrNull()
    fun model(prefix: String, key: String) {
        val description = manifest?.optJSONObject(key)
        put("${prefix}_model", description?.optString("file") ?: "UNKNOWN")
        put("${prefix}_sha256", description?.optString("sha256") ?: "UNKNOWN")
        put("${prefix}_input_shape", description?.optJSONArray("input_shape")?.toString() ?: "UNKNOWN")
    }
    model("detector", if (extended) "yoloe" else "yolo")
    if (source is ArCoreFrameSource) put("depth_model", "ARCORE")
    else if (depthEnabled) model("depth", "depth")
    else put("depth_model", "DISABLED")
    val scene = runCatching {
        JSONObject(File(context.filesDir, "benchmark-session.json").readText())
    }.getOrNull()
    for (key in listOf("scene_id", "lighting", "camera_height_cm", "image_orientation",
                       "distance_m", "thermal_state")) {
        put(key, scene?.takeUnless { it.isNull(key) }?.optString(key)?.takeIf { it.isNotBlank() } ?: "UNKNOWN")
    }
}

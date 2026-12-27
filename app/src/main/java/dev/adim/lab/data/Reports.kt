package dev.adim.lab.data

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val sessionId = Regex("[0-9]{13}-[0-9a-f]{6}")
private val metrics = listOf("meta.json", "models.json", "events.csv", "frames.csv", "health.csv",
    "depth.csv", "depth_diagnostics.csv", "clip.csv", "scene.csv", "signals.csv", "quality.csv", "replayed.csv", "guidance.csv", "mono.csv", "tuning.csv", "surfaces.csv", "diagnostics.csv", "rejected.csv", "distance.csv", "near.csv", "ground.csv", "objects.csv", "pair.csv", "walk.csv", "scan.csv", "bench.csv", "done")

data class SavedRun(val id:String, val title:String, val parent:String?, val clip:Clip?, val outcome:Outcome?,val summary:String?=null)

private fun readRun(ctx:Context, id:String):SavedRun {
    require(sessionId.matches(id))
    val dir = File(root(ctx), id)
    require(dir.canonicalFile.parentFile == root(ctx).canonicalFile && File(dir,"done").isFile)
    val meta = JSONObject(File(dir,"meta.json").readText())
    require(meta.getString("id") == id)
    val title = when {
        meta.getString("source") == "BENCH" -> "İşlem hızı testi"
        meta.getString("source") == "AUDIO" -> "Kişisel ses deneyi"
        meta.getString("source") == "AR_DAV2" -> "Tek kamera deneyi"
        meta.optBoolean("guiding") && meta.optBoolean("nearTest") -> "Yönlendirme"
        meta.optBoolean("scanTest") -> "Rota ve tarama denemesi"
        meta.optBoolean("pairDepth") -> "Derinlik karşılaştırması"
        meta.optBoolean("nearTest") -> "Engel uyarısı denemesi"
        meta.optBoolean("depthCheck") -> "AR derinlik testi"
        meta.optBoolean("guiding") -> "Yön deneyi"
        meta.getString("source") == "REPLAY" -> "Model karşılaştırması"
        meta.optBoolean("saveRgb") -> "Kamera kaydı"
        meta.getString("source") == "ARCORE" -> "Saha testi"
        else -> "Kamera testi"
    }
    val photos = if (meta.optBoolean("saveRgb")) File(dir,"rgb").listFiles().orEmpty()
        .filter { it.isFile && it.name.matches(Regex("[0-9]{4}[.]jpg")) }.sortedBy { it.name } else emptyList()
    val code=File(dir,"done").readLines().getOrNull(1)
    return SavedRun(id, title, meta.optString("clip").takeIf { sessionId.matches(it) },
        if (photos.isEmpty()) null else Clip(dir,photos,rgbOnly=meta.getString("source")=="RGB"),Outcome.entries.firstOrNull { it.name==code },
        File(dir,"summary.txt").takeIf { it.isFile && it.length()<=4096 }?.readText())
}

fun sessionHistory(ctx:Context):List<SavedRun> = root(ctx).list().orEmpty()
    .sortedDescending().mapNotNull { runCatching { readRun(ctx,it) }.getOrNull() }

/** Export an explicit list of tables only. A replay also needs the capture's timing and depth metrics. */
fun writeReport(ctx:Context, id:String, output:OutputStream) {
    ZipOutputStream(output.buffered()).use { zip ->
        val run = readRun(ctx,id)
        val sessions = listOfNotNull(run.parent?.let { readRun(ctx,it) },run)
        for (item in sessions) {
            val dir = File(root(ctx),item.id)
            for (name in metrics) {
                val file = File(dir,name)
                if (!file.isFile) continue
                require(file.canonicalFile == File(dir.canonicalFile,name))
                zip.putNextEntry(ZipEntry("${item.id}/$name"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}

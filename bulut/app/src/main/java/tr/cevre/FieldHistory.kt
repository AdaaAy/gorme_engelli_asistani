package tr.cevre

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputFilter
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val hiddenEvents = setOf("video_frame", "live", "health")
private val contextEvents = setOf("reply", "speech_started", "speech_finished", "dropped", "error")

internal fun historyModelLabel(header: JsonObject): String {
    val provider = when (val id = header.fieldProvider) {
        "AI_STUDIO" -> "AI Studio"
        else -> id.replace('_', ' ')
    }
    return "$provider · ${header.str("model")}"
}

internal fun comparisonLabel(header: JsonObject): String {
    val version = header.str("appVersion").ifBlank { "bilinmiyor" }
    val interval = header.number("intervalMs")?.let { if (it == 0L) "En hızlı" else "$it ms" }
    return listOfNotNull(historyModelLabel(header), "Sürüm $version", interval).joinToString(" · ")
}

internal fun description(code: String): String = when (code) {
    "EXPIRED" -> "Güncellik süresi doldu"
    "INTERRUPTED" -> "Kamera akışı değişti veya kesildi"
    "HEADING_CHANGED" -> "Kamera açısı veya yön tahmini değişti"
    "LENS_CHANGED" -> "Kamera açısı değişti"
    "AXIS_CHANGED" -> "Tahmini yürüyüş doğrultusu değişti"
    "SCENE_CHANGED" -> "Görüntü değişti"
    "CAMERA_STALE" -> "Yeni kamera karesi gelmedi"
    "NO_PRIORITY" -> "Öncelikli bulgu yok"
    "POOR_VIEW" -> "Görüntü yeterince net değil"
    "REPEAT" -> "Tekrar eden bulgu"
    "QUEUED" -> "Seslendirme sırasına alındı"
    "DROPPED" -> "Yorum elendi"
    "FOCUS_DENIED" -> "Ses odağı alınamadı"
    "AUDIO_FOCUS_LOST" -> "Ses odağı başka uygulamaya geçti"
    "MEDIA_BUSY" -> "Başka ses çalıyor"
    "NAVIGATION_BUSY" -> "Navigasyon konuşuyor"
    "CALL_ACTIVE" -> "Çağrı veya görüşme sürüyor"
    "SPEECH_PLAYING" -> "Başka bir konuşma çalıyor"
    "SPEECH_BUSY" -> "Önceki konuşma sürüyor"
    "TTS_NOT_READY" -> "Ses motoru hazır değil"
    "REPLACED", "SUPERSEDED" -> "Yeni yorum öncekinin yerini aldı"
    "PRIORITY" -> "Öncelikli uyarıya yer verildi"
    "NO_START" -> "Ses başlangıcı kaydedilmedi"
    "CANCELLED" -> "İstek iptal edildi"
    "STOP", "STOPPED" -> "Durduruldu"
    "ERROR" -> "Ses üretilemedi"
    "COMPLETED", "DONE" -> "Tamamlandı"
    "PAUSED" -> "Duraklatıldı"
    "BACKGROUND" -> "Video arka plana geçti"
    "NO_FRAME" -> "Görüntü alınamadı"
    "HEADING_UNKNOWN" -> "Hareket yönü belirsiz"
    "HEADING_KNOWN" -> "Hareket yönü algılandı"
    "VIDEO_ERROR" -> "Video oynatılamadı"
    "VIDEO_ENDED" -> "Video sona erdi"
    "TERMINAL" -> "Analiz durdu"
    "START_ERROR" -> "Deneme başlatılamadı"
    "CLOUD_ERROR" -> "Bulut analizi durdu"
    "LIVE_VIDEO" -> "Live video girişi"
    "LIVE_TURN" -> "Live kare çifti"
    "REST" -> "Kare çifti"
    else -> Fault.entries.firstOrNull { it.name == code }?.label ?: code
}

internal class FieldHistory(private val host: ComponentActivity) {
    private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.forLanguageTag("tr"))
        .withZone(ZoneId.systemDefault())
    private val stateKey = "fieldHistoryExport"
    private var exportId = host.savedStateRegistry.consumeRestoredStateForKey(stateKey)?.getString("id")
    private val export = host.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val id = exportId
        exportId = null
        if (uri != null && id != null) {
            load("Rapor kaydedilemedi.", {
                val header = sessions().first { it.str("id") == id }
                val payload = read(header).export().toString()
                withContext(Dispatchers.IO) {
                    requireNotNull(host.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                        it.write(payload)
                    }
                }
            }) { toast("Deneme ve değerlendirmeler JSON olarak kaydedildi.") }
        }
    }

    private val bundle = host.registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = exportId
        exportId = null
        if (uri != null && id != null) {
            load("Görüntülü rapor kaydedilemedi.", {
                val report = read(sessions().first { it.str("id") == id })
                requireNotNull(host.contentResolver.openOutputStream(uri, "wt")).use { out ->
                    exportWithPictures(report, out)
                }
            }) { toast("Görüntüler ve deneme raporu ZIP olarak kaydedildi.") }
        }
    }

    init {
        host.savedStateRegistry.registerSavedStateProvider(stateKey) {
            Bundle().apply { putString("id", exportId) }
        }
    }

    private fun toast(message: String) = Toast.makeText(host, message, Toast.LENGTH_LONG).show()
    private fun dp(value: Int) = (host.resources.displayMetrics.density * value).toInt()

    private fun <T> load(
        error: String = "Deneme kayıtları okunamadı.",
        action: suspend FieldArchive.() -> T,
        show: (T) -> Unit
    ) {
        host.lifecycleScope.launch {
            val result = try {
                withContext(fieldIo) { action(FieldArchive(host.filesDir)) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toast(error)
                return@launch
            }
            if (!host.isFinishing && !host.isDestroyed) show(result)
        }
    }

    private fun source(header: JsonObject) = when (header.str("source")) {
        "video" -> "Galeri videosu"
        "sample" -> "Örnek video"
        else -> if (header.str("mode") == "transit") "Toplu taşıma" else "Yürüyüş"
    }

    private fun title(header: JsonObject): String {
        val stamp = date.format(Instant.ofEpochMilli(header.number("startedEpochMs") ?: 0))
        return "$stamp · ${source(header)}\n${historyModelLabel(header)}"
    }

    fun show() = load(action = { sessions() }) { sessions ->
        val builder = AlertDialog.Builder(host).setTitle("Deneme geçmişi").setNegativeButton("Kapat", null)
        val dialog = builder.create()
        if (sessions.isEmpty()) {
            dialog.setMessage("İlk denemenin ardından yorumlar, zamanlar ve seslendirme sonuçları burada görünür.")
        } else {
            dialog.setView(list(sessions, ::title) { header ->
                dialog.dismiss()
                details(header)
            })
            dialog.setButton(AlertDialog.BUTTON_POSITIVE, "Modelleri karşılaştır") { _, _ -> compare() }
        }
        dialog.show()
    }

    private fun <T> list(entries: List<T>, label: (T) -> String, select: (T) -> Unit): ListView {
        return ListView(host).apply {
            adapter = object : BaseAdapter() {
                override fun getCount() = entries.size
                override fun getItem(position: Int) = entries[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
                    val row = recycled as? TextView ?: TextView(host).apply {
                        textSize = 17f
                        minHeight = dp(56)
                        setPadding(dp(20), dp(12), dp(20), dp(12))
                    }
                    row.text = label(entries[position])
                    return row
                }
            }
            setOnItemClickListener { _, _, position, _ -> select(entries[position]) }
        }
    }

    private fun metrics(stats: FieldMetrics, walking: Boolean): String {
        val data = stats.json()
        fun timing(key: String): String {
            val values = data.getValue(key).jsonObject
            val n = values.number("samples") ?: 0
            if (n == 0L) return "Örnek yok"
            return "$n örnek · ortanca ${values.number("p50")} ms · p95 ${values.number("p95")} ms"
        }
        return buildString {
            appendLine("${stats.requests} istek · ${stats.replies} yanıt · ${stats.fresh} güncel")
            val stale = stats.replies - stats.fresh
            if (stale > 0) appendLine("$stale yanıt güncellik kontrolünden geçmedi")
            if (stats.dropped + stats.errors > 0) appendLine("${stats.dropped} iptal veya atlama · ${stats.errors} hata")
            if (walking && stats.sampledHeadings > 0)
                appendLine("Yürüyüş yönü tahmini bulunan istekler · ${stats.knownHeadings}/${stats.sampledHeadings}")
            if (stats.transports.isNotEmpty()) appendLine(stats.transports.entries.joinToString(" · ") { "${description(it.key)} ${it.value}" })
            appendLine("Çevre sesi · ${stats.starts} başladı · ${stats.completed} tamamlandı")
            if (stats.requestGaps.isNotEmpty()) appendLine("İstekler arası süre\n${timing("requestGapMs")}")
            appendLine("Kareden yanıta\n${timing("frameToReplyMs")}")
            append("Kareden ses başlangıcına\n${timing("frameToSpeechStartMs")}")
        }
    }

    private fun compare() {
        load(action = {
            sessions().groupBy { source(it) to comparisonLabel(it) }.mapNotNull { (group, headers) ->
                val stats = FieldMetrics()
                var partial = 0
                var runs = 0
                for (header in headers) {
                    val report = read(header, details = false)
                    if (report.metrics.requests == 0) continue
                    stats.merge(report.metrics)
                    runs++
                    if (report.incomplete || !report.ended) partial++
                }
                if (runs == 0) return@mapNotNull null
                val warning = if (partial > 0) " · $partial eksik" else ""
                "${group.first} · ${group.second}\n$runs deneme$warning\n${metrics(stats, headers.first().str("source") == "walk")}"
            }.joinToString("\n\n").ifEmpty { "Henüz istek gönderilen bir deneme yok." }
        }) { text ->
            AlertDialog.Builder(host).setTitle("Modelleri karşılaştır")
                .setMessage("Son 20 denemede kaydedilen süreler. P95, örneklerin en az yüzde 95’inin altında veya eşit kaldığı süredir. Aynı sahne ve koşulları kullanarak karşılaştırın.\n\n$text")
                .setPositiveButton("Kapat", null).show()
        }
    }

    private fun details(header: JsonObject) {
        load(action = { read(header) }) { report ->
            val summary = buildString {
                appendLine(title(header))
                appendLine("${time(report.durationMs)} · ${report.metrics.marks} işaret · ${report.reviews.size} not")
                if (!report.ended || report.incomplete) appendLine("Kayıt eksik olabilir. Sonuçlar kayıtlı bölüm içindir.")
                appendLine()
                appendLine(metrics(report.metrics, header.str("source") == "walk"))
                report.sampleSummary?.takeIf { it.isNotEmpty() }?.let { refs ->
                    appendLine("\nÖrnek videodaki sözcük eşleşmeleri")
                    for (ref in refs) {
                        val item = ref.jsonObject
                        val delay = item.number("referenceToSpeechStartMs")
                        val outcome = when {
                            delay == null -> "eşleşen ses başlamadı"
                            item.str("utteranceCompleted") == "true" -> "$delay ms sonra başladı, tamamlandı"
                            else -> "$delay ms sonra başladı, tamamlanma kaydı yok"
                        }
                        appendLine("${item.str("keyword")} · $outcome")
                        item.number("pausedBeforeSpeechMs")?.let {
                            appendLine("Bu sürenin $it ms bölümünde video duraklatılmıştı.")
                        }
                    }
                    appendLine("Süre, olayla o sözcüğü içeren cümlenin başlaması arasındadır. Doğruluğu ayrıca değerlendirin.")
                }
                if (report.metrics.reasons.isNotEmpty()) {
                    appendLine("\nElenme, kesinti ve hata nedenleri")
                    for ((reason, count) in report.metrics.reasons) appendLine("${description(reason.substringAfter('/'))} · $count")
                }
                append("\nJSON dosyasında model yorumları, süreler, cihaz bilgisi ve notlarınız yer alır.")
            }
            val panel = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(12), dp(20), dp(12))
            }
            panel.addView(TextView(host).apply { text = summary; textSize = 17f })
            val dialog = AlertDialog.Builder(host).setTitle("Deneme özeti")
                .setView(ScrollView(host).apply { addView(panel) }).setNegativeButton("Kapat", null).create()
            fun button(label: String, run: () -> Unit) {
                panel.addView(Button(host).apply {
                    text = label
                    textSize = 17f
                    isAllCaps = false
                    minHeight = dp(52)
                    setOnClickListener { run() }
                })
            }
            val id = header.str("id")
            val visible = report.events.filterNot { it.str("kind") in hiddenEvents }
            val marks = visible.filter { it.str("kind") in setOf("mark", "scripted") }
            if (marks.isNotEmpty()) button("İşaretleri ve örnek olayları incele") {
                timeline(header, marks, dialog, visible)
            }
            button("Olayları incele ve değerlendir") { timeline(header, visible, dialog, visible) }
            button("Deneme notu ekle") { annotate(header, null, dialog) }
            if (report.reviews.isNotEmpty()) button("Kayıtlı notları gör") {
                val notes = report.reviews.joinToString("\n\n") {
                    val stamp = it.number("elapsedMs")?.let(::time) ?: "Deneme"
                    "$stamp · ${it.str("tag")}\n${it.str("note")}".trim()
                }
                AlertDialog.Builder(host).setTitle("Değerlendirmeler").setMessage(notes)
                    .setPositiveButton("Kapat", null).show()
            }
            button("JSON olarak kaydet") {
                exportId = id
                try {
                    export.launch("cevre-${header.number("startedEpochMs")}.json")
                } catch (_: android.content.ActivityNotFoundException) {
                    toast("Dosya seçici açılamadı.")
                }
            }
            if (marks.any { it.str("picture") == "true" }) button("Görüntülerle birlikte ZIP kaydet") {
                exportId = id
                try {
                    bundle.launch("cevre-${header.number("startedEpochMs")}.zip")
                } catch (_: android.content.ActivityNotFoundException) {
                    exportId = null
                    toast("Dosya seçici açılamadı.")
                }
            }
            button("Denemeyi sil") {
                AlertDialog.Builder(host).setTitle("Deneme ve notları silinsin mi?")
                    .setNegativeButton("Vazgeç", null).setPositiveButton("Sil") { _, _ ->
                        load("Deneme silinemedi.", { delete(id) }) { dialog.dismiss(); show() }
                    }.show()
            }
            dialog.show()
        }
    }

    private fun time(ms: Long) = String.format(Locale.ROOT, "%02d:%02d", ms / 60000, ms / 1000 % 60)

    private fun eventText(item: JsonObject): String {
        val type = when (val kind = item.str("kind")) {
            "mark" -> "İşaret"
            "scripted" -> "Örnek videodaki olay"
            "video_start" -> "Video başladı"
            "video_frame" -> "Video karesi"
            "live" -> "Live bağlantı aşaması"
            "live_fallback" -> "Live kare çiftine geçildi"
            "connected" -> "Bağlantı hazır"
            "health" -> "Cihaz durumu"
            "retry" -> "Tekrar denenecek"
            "cloud_delayed" -> "Analiz gecikiyor"
            "cloud_recovered" -> "Analiz yeniden güncel"
            "speech_wait" -> "Ses bekletiliyor"
            "audio_status" -> "Ses motoru"
            "system_notice" -> "Sistem bildirimi"
            "system_started" -> "Sistem sesi başladı"
            "system_finished" -> "Sistem sesi sonucu"
            "system_dropped" -> "Sistem sesi atlandı"
            "request" -> "Görüntü gönderildi"
            "reply" -> if (item.str("fresh") == "true") "Güncel yanıt" else "Eski yanıt"
            "dropped" -> "Elenen yorum"
            "error" -> "Hata"
            "speech_queued" -> "Ses bekliyor"
            "speech_started" -> "Ses başladı"
            "speech_finished" -> "Ses sonucu"
            "camera" -> "Kamera"
            "route" -> "Rota"
            "paused" -> "Duraklatıldı"
            "resumed" -> "Sürdürüldü"
            "finish" -> "Deneme sona erdi"
            else -> kind
        }
        val text = item.str("text").ifBlank { item.str("findings") }
        return buildString {
            append("${time(item.number("elapsedMs") ?: 0)} · $type")
            item.number("request")?.let { append(" · #$it") }
            item.number("ageMs")?.let { append(" · $it ms") }
            item.number("videoMs")?.let { append(" · videoda ${time(it)}") }
            item.number("waitMs")?.let { append(" · $it ms bekleme") }
            item.number("code")?.let { append(" · kod $it") }
            item.number("limitPerMinute")?.let { append(" · $it istek/dk") }
            item.number("retryAfterMs")?.let { append(" · sunucunun önerdiği bekleme $it ms") }
            item.number("intervalMs")?.let { append(" · gönderim aralığı en az $it ms") }
            for (key in listOf("decision", "reason", "context")) {
                item.str(key).takeIf { it.isNotBlank() }?.let { append(" · ${description(it)}") }
            }
            if (text.isNotBlank()) append("\n$text")
        }
    }

    private fun timeline(header: JsonObject, entries: List<JsonObject>, parent: AlertDialog, visible: List<JsonObject>) {
        val speech = visible.filter { it.str("kind") == "speech_queued" }.associateBy { it.number("request") }
        fun describe(entry: JsonObject): String {
            val text = eventText(entry)
            if (entry.str("kind") !in setOf("speech_started", "speech_finished")) return text
            val queued = speech[entry.number("request")] ?: return text
            return "$text\n${queued.str("text")}"
        }
        val dialog = AlertDialog.Builder(host).setTitle("Değerlendirmek için olayı seçin")
            .setNegativeButton("Kapat", null).create()
        dialog.setView(list(entries, ::describe) { event ->
            dialog.dismiss()
            val detail = buildString {
                append(describe(event))
                if (event.str("kind") in setOf("mark", "scripted")) {
                    val index = visible.indexOf(event)
                    val before = visible.subList(0, index).lastOrNull { it.str("kind") in contextEvents }
                    val after = visible.subList(index + 1, visible.size).firstOrNull { it.str("kind") in contextEvents }
                    before?.let { append("\n\nÖncesinde\n${describe(it)}") }
                    after?.let { append("\n\nSonrasında\n${describe(it)}") }
                }
            }
            annotate(header, event, parent, detail)
        })
        dialog.show()
    }

    private fun annotate(header: JsonObject, entry: JsonObject?, parent: AlertDialog, detail: String = "") {
        val options = arrayOf("Doğru", "Gecikti", "Yanlış", "Kaçırdı", "Kesildi", "Gereksiz", "Diğer")
        val panel = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        if (entry != null) panel.addView(TextView(host).apply { text = detail; textSize = 17f })
        if (entry?.str("picture") == "true") {
            val image = ImageView(host).apply {
                adjustViewBounds = true
                contentDescription = "İşaret anı. Önceki kare solda, güncel kare sağda."
            }
            panel.addView(image, LinearLayout.LayoutParams(-1, -2))
            load("İşaret görüntüsü açılamadı.", {
                val path = picture(header.str("id"), requireNotNull(entry.number("seq")))
                requireNotNull(android.graphics.BitmapFactory.decodeFile(path.path))
            }) { image.setImageBitmap(it) }
        }
        val tags = Spinner(host).apply {
            contentDescription = "Değerlendirme türü"
            minimumHeight = dp(52)
            adapter = ArrayAdapter(host, android.R.layout.simple_spinner_dropdown_item, options)
            setSelection(options.lastIndex)
        }
        val note = EditText(host).apply {
            hint = "Ne oldu? Örneğin geçişteki bisiklet söylenmedi."
            minLines = 2
            filters = arrayOf(InputFilter.LengthFilter(600))
        }
        panel.addView(tags)
        panel.addView(note)
        val dialog = AlertDialog.Builder(host).setTitle("Değerlendirme ekle")
            .setView(ScrollView(host).apply { addView(panel) })
            .setNegativeButton("Vazgeç", null).setPositiveButton("Kaydet", null).show()
        val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener {
            val tag = options[tags.selectedItemPosition]
            val text = note.text.toString().trim()
            if (tag == options.last() && text.isEmpty()) {
                note.error = "Bir değerlendirme seçin veya not yazın."
                return@setOnClickListener
            }
            dialog.dismiss()
            load("Değerlendirme kaydedilemedi.", { review(header.str("id"), entry, tag, text) }) {
                parent.dismiss()
                details(header)
            }
        }
    }
}

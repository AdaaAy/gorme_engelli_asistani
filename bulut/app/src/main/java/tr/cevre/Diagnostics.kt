package tr.cevre

import android.content.SharedPreferences
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

// Only fixed stage/code names and numbers cross the storage boundary.
enum class Stage { START, RATE_WAIT, CONNECT, READY, REQUEST, WS_SENT, WS_RECEIVED, WS_PARTS, WS_CALL, WS_ACK, WS_COMPLETE, LIVE_REPORT, LIVE_TEXT, VALIDATED, STALE, VIEW_CHANGED, VIEW_UNKNOWN, TTS_DONE, TTS_CUT, TTS_START, STOP, END, ERROR }
enum class Fault(val label:String) {
    UNKNOWN("Neden bildirilmedi"), KEY("API anahtarı reddedildi"),
    ACCESS("İzin veya bölge kısıtı"), MODEL("Model bu uç noktada veya projede kullanılamıyor"),
    BILLING("Faturalandırma veya bakiye sorunu"),
    QUOTA("Kota veya hız sınırı"), INPUT("İstek biçimi reddedildi"),
    SERVER("Sunucu hatası"), DNS("Sunucu adresi çözülemedi"), TLS("Güvenli bağlantı kurulamadı"),
    NETWORK("Ağ bağlantısı kesildi"), TIMEOUT("Yanıt süresi doldu"),
    SETUP("Live kurulum onayı alınamadı"), EMPTY("Nihai yanıt metni yok"),
    THOUGHT_ONLY("Live yalnız düşünme içeriği döndürdü"), ACK_TIMEOUT("Live sahne raporundan sonra tur kapanmadı"),
    JSON("Yanıt geçerli JSON değil"), TURN("Live kare kodu eksik veya yanlış"),
    SCENE("Sahne alanları beklenen biçimde değil"), FILTER("Metin güvenlik filtresinde durdu"),
    PARTIAL("Yanıt kesildi veya engellendi"), PROTOCOL("Beklenmeyen API mesajı"),
    CAMERA("Kamera hatası"), BUDGET("Cihaz sınırı"), PAUSE("Uygulama ön plandan ayrıldı")
}

internal fun remoteFault(code:Int, detail:String):Fault {
    val s = detail.lowercase()
    return when {
        code == 402 || "billing_disabled" in s || "billing_not_enabled" in s -> Fault.BILLING
        code == 429 || "quota" in s || "rate limit" in s || "resource_exhausted" in s -> Fault.QUOTA
        code == 401 || "api key" in s || "api_key" in s || "unauthenticated" in s -> Fault.KEY
        code == 403 || "permission" in s || "location" in s -> Fault.ACCESS
        code == 404 || ("model" in s && ("not found" in s || "not available" in s ||
            "not supported for" in s)) -> Fault.MODEL
        code == 400 || code == 1007 || "invalid argument" in s || "invalid_argument" in s -> Fault.INPUT
        code in 500..599 || code == 1011 -> Fault.SERVER
        else -> Fault.UNKNOWN
    }
}
internal fun networkIssue(t:Throwable):Issue = Issue(when(t) {
    is java.net.UnknownHostException -> Fault.DNS
    is javax.net.ssl.SSLException -> Fault.TLS
    is java.io.InterruptedIOException -> Fault.TIMEOUT
    else -> Fault.NETWORK
})

class Journal(private val prefs:SharedPreferences) {
    fun entries() = prefs.getString("events","").orEmpty()
    fun clear() { prefs.edit().clear().apply() }
    @Synchronized fun add(model:Model,stage:Stage,fault:Fault? = null,code:Int? = null,ms:Long? = null) {
        val line = listOfNotNull(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString(),
            model.name,stage.name,fault?.name,code?.toString(),ms?.let { "$it ms" }).joinToString(" ")
        val next = (line+"\n"+entries()).lineSequence().take(60).joinToString("\n").trimEnd()
        prefs.edit().putString("events",next).apply()
    }
}

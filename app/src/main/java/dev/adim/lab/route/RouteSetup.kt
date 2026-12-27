package dev.adim.lab.route

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.adim.core.*
import dev.adim.lab.model.now
import kotlinx.coroutines.*
import kotlin.math.roundToInt

@Composable internal fun RouteSetup(onRoute:(FootRoute?)->Unit) {
    val ctx=LocalContext.current
    val colors=MaterialTheme.colorScheme
    val scope=rememberCoroutineScope()
    var allowed by remember { mutableStateOf(hasGpsPermission(ctx)) }
    var status by remember { mutableStateOf<String?>(null) }
    var fix by remember { mutableStateOf<Fix?>(null) }
    var ticks by remember { mutableLongStateOf(now()) }
    var busy by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Destination>>(emptyList()) }
    var preview by remember { mutableStateOf<FootRoute?>(null) }
    var target by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    fun reset() { onRoute(null); preview=null; target=null; status=null }
    fun search(block:suspend ()->Unit) {
        if(busy) return
        reset()
        busy=true
        scope.launch {
            try { block() }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                status=when(e) {
                    is IllegalArgumentException,is IllegalStateException -> e.message?.takeIf { it.length<100 }
                        ?: "Girdi veya rota geçersiz."
                    else -> "İşlem tamamlanamadı. Bağlantıyı, adresi veya GPX dosyasını kontrol edin."
                }
            } finally { busy=false }
        }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed=hasGpsPermission(ctx)
        if(!allowed) status="Rota için kesin konum izni gerekir. Yerel deney izinsiz kullanılabilir."
    }
    val speech=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        if(answer.resultCode==Activity.RESULT_OK) {
            answer.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
                reset(); results=emptyList(); query=it.take(180)
            }
        }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) search {
            val path=withContext(Dispatchers.IO) {
                checkNotNull(ctx.contentResolver.openInputStream(uri)).use { src ->
                    val bytes=ByteArray(3_000_001)
                    var used=0
                    while(used<bytes.size) {
                        val n=src.read(bytes,used,bytes.size-used)
                        if(n<=0) break
                        used+=n
                    }
                    require(used<bytes.size) { "En fazla 3 MB GPX seçin." }
                    readGpx(bytes.inputStream(0,used))
                }
            }
            target="Yerel GPX"
            preview=path
        }
    }
    val ready=fix?.takeIf { it.usable(ticks) }
    val path=preview
    val nearStart=ready!=null && path!=null && ready.point.distance(path.line.first())<=25
    LaunchedEffect(path,nearStart,allowed) { onRoute(path?.takeIf { nearStart && allowed }) }
    if(!allowed) {
        Text("GPS bu ekranda ve rotayı izlerken kullanılır. Konum günlük dosyalarına yazılmaz.")
        Button(onClick={permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))}) {
            Text("Konuma izin ver")
        }
    } else {
        LifecycleStartEffect(retry) {
            val gps=Gps(ctx) { sample -> fix=sample; ticks=now() }
            if(!gps.start(ctx)) status="GPS kapalı veya konum izni eksik."
            onStopOrDispose { gps.close(); fix=null }
        }
        LaunchedEffect(Unit) { while(isActive) { ticks=now(); delay(500) } }
        Text(if(ready==null) "GPS bekleniyor · Açık alanda 12 m veya daha iyi doğruluk gerekli"
             else "GPS hazır · Yaklaşık ±${ready.accuracy.roundToInt()} m",color=if(ready==null) colors.tertiary else colors.primary)
        if(ready==null) TextButton(onClick={status=null; retry++}) { Text("GPS'i tekrar dene") }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("GPX dosyası","Adres / ses").forEachIndexed { i,s ->
                FilterChip(selected=online==(i==1),onClick={ reset(); online=i==1 },enabled=!busy,label={Text(s)})
            }
        }
        if(!online) {
            Text("Tek parça bir yaya rotası seçin. GPX cihazda okunur. Başlangıca 25 m içinde olun.",fontSize=14.sp)
            OutlinedButton(onClick={
                runCatching { picker.launch(arrayOf("*/*")) }.onFailure { status="Dosya seçici açılamadı." }
            },enabled=!busy) { Text("GPX seç") }
        } else {
            Text("Ses tanıma ve adres arama telefonunuzdaki hizmetleri kullanır. Bu hizmetler ses veya adresi kendi sunucularına gönderebilir.",fontSize=14.sp)
            OutlinedTextField(query,{query=it.take(180); results=emptyList(); reset()},
                enabled=!busy,modifier=Modifier.fillMaxWidth(),label={Text("Adres veya enlem, boylam")},singleLine=true)
            Row {
                TextButton(enabled=!busy,onClick={
                    val intent=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"tr-TR")
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT,"Hedefi, ilçeyi ve şehri söyleyin")
                    runCatching { speech.launch(intent) }.onFailure { status="Ses tanıma bulunamadı. Hedefi yazın." }
                }) { Text("Hedefi söyle") }
                Button(enabled=!busy && query.isNotBlank(),onClick={
                    results=emptyList()
                    search { results=withContext(Dispatchers.IO) { destinations(ctx,query) } }
                }) { Text("Hedefi bul") }
            }
            if(results.isNotEmpty()) {
                Text("Doğru hedefe dokunursanız mevcut konum ve hedef FOSSGIS yaya rota sunucusuna gönderilir. Sunucu istekleri kaydeder.",fontSize=14.sp,color=colors.tertiary)
                for(place in results) OutlinedButton(onClick={
                    val origin=fix?.takeIf { it.usable(now()) } ?: return@OutlinedButton
                    search {
                        val result=withContext(Dispatchers.IO) { FootService.fetch(origin.point,place.point) }
                        preview=result
                        target=place.title
                    }
                },enabled=ready!=null && !busy) { Text("Rota al · "+place.title) }
            }
            Attribution()
        }
        if(busy) LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
        if(path!=null) {
            Text("${target.orEmpty()} · ${path.length.roundToInt()} m")
            RouteSketch(path)
            if(!nearStart) Text("Başlangıç uzak veya GPS verisi yetersiz.",color=colors.tertiary)
        }
    }
    status?.let { Text(it,color=colors.error) }
}

@Composable internal fun Attribution(google:Boolean=false) {
    if(google) { GoogleCredit(); return }
    val opener=LocalUriHandler.current
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        TextButton(onClick={runCatching { opener.openUri("https://www.openstreetmap.org/copyright") }}) {
            Text("© OpenStreetMap katkıcıları",fontSize=12.sp)
        }
        TextButton(onClick={runCatching { opener.openUri("https://www.openstreetmap.org/fixthemap") }}) {
            Text("Düzelt",fontSize=12.sp)
        }
    }
}

@Composable private fun RouteSketch(route:FootRoute) {
    val p=MaterialTheme.colorScheme
    val points=remember(route) {
        val o=route.line.first()
        route.line.map { Offset(o.east(it).toFloat(),-o.north(it).toFloat()) }
    }
    Canvas(Modifier.fillMaxWidth().height(132.dp).semantics { contentDescription="Rota şekli. Üst taraf kuzey." }) {
        val x=points.minOf { it.x }; val y=points.minOf { it.y }
        val w=points.maxOf { it.x }-x; val h=points.maxOf { it.y }-y
        val factor=minOf((size.width-40)/w.coerceAtLeast(1f),(size.height-40)/h.coerceAtLeast(1f))
        fun project(pt:Offset)=center+(pt-Offset(x+w/2,y+h/2))*factor
        for(i in 1..points.lastIndex) drawLine(p.primary,project(points[i-1]),project(points[i]),3.dp.toPx())
        drawCircle(p.onSurface,5.dp.toPx(),project(points.first()))
        drawCircle(p.tertiary,5.dp.toPx(),project(points.last()))
    }
    Text("Kuzey yukarı · Başlangıç beyaz, hedef sarı",fontSize=12.sp,color=p.onSurfaceVariant)
}

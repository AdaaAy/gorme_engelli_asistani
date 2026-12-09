package tr.cevre

import android.app.AlertDialog
import android.graphics.*
import android.media.MediaPlayer
import android.net.Uri
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*

// Real-time, muted video playback. Extract only the latest displayed texture.
class ReplayDialog(private val host:ComponentActivity,private val uri:Uri,
                   private val settings:Settings,private val budget:Budget,
                   private val online:()->Boolean,private val voice:Voice) {
    private val player=MediaPlayer()
    private val texture=TextureView(host)
    private val controls=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
    private val label=TextView(host)
    private val tags=EditText(host).apply {
        hint="Başlangıç ms | bitiş ms | etiket\n4000|12000|minder"
        minLines=2
    }
    private val markers=Button(host)
    private val image=Snapshot(host)
    private val dlg=AlertDialog.Builder(host).setTitle("Video Replay").setView(
        ScrollView(host).apply { addView(controls) }).setNegativeButton("Kapat",null).create()
    private val ref=java.security.MessageDigest.getInstance("SHA-256")
        .digest(uri.toString().toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    private val labels=host.getSharedPreferences("replay_events",0)
    private var frameCount:Int?=null
    private var prepared=false
    private var ended=false
    private var released=false
    private var job:Job?=null
    private var provider:VisionProvider?=null
    private var surface:Surface?=null
    private var history=ViewWindow()
    private var latestAt=0L
    private var latestPos=0
    private var lastSample=0L
    private var run:ReplayRun?=null
    private var pendingMark:Int?=null
    private var playingRun=false
    private var restart=CompletableDeferred<Unit>()
    private var activeFrame:ReplayFrame?=null
    private var audioFrames=mutableMapOf<Int,ReplayFrame>()
    private val buttons=mutableListOf<Button>()
    private val length get()=player.duration
    private fun button(title:String,action:()->Unit) {
        val b=Button(host).apply {text=title;isAllCaps=false;setOnClickListener {action()} }
        controls.addView(b);buttons.add(b)
    }
    private fun enabled(value:Boolean) { buttons.forEach {it.isEnabled=value}; tags.isEnabled=value }
    fun audio(id:Int,stage:AudioEnd,at:Long):Boolean {
        val f=audioFrames[id] ?: return false
        f.audio=stage
        if(stage==AudioEnd.PLAYING) f.speech=at else { f.speechEnd=at;audioFrames.remove(id) }
        return true
    }
    private fun stopSource() { provider?.close();provider=null;voice.stop() }
    fun close() {dlg.dismiss()}
    fun show() {
        controls.setPadding(16,8,16,8)
        controls.addView(texture,LinearLayout.LayoutParams(-1,(180*host.resources.displayMetrics.density).toInt()))
        controls.addView(label)
        controls.addView(tags)

        markers.text="Olay başlangıcını işaretle"
        markers.setOnClickListener {
            if(!prepared || run?.model!=null || !playingRun) return@setOnClickListener
            val pos=player.currentPosition
            val start=pendingMark
            if(start==null) {pendingMark=pos;markers.text="Olay bitişini işaretle"}
            else if(pos>start) {
                pendingMark=null;markers.text="Olay başlangıcını işaretle"
                val line="$start|$pos|nesne"
                tags.append((if(tags.text.isBlank()) "" else "\n")+line)
            }
        }
        controls.addView(markers)
        markers.contentDescription="Yerel oynatmada başlangıç ve bitişe dokunun. Ardından nesne adını düzenleyin."
        tags.setText(labels.getString(ref,if(uri.scheme=="android.resource") "4000|21000|minder\n11000|24000|terlik" else ""))
        button("Etiket zamanlarından sabit kareler · Çevrimdışı") { fixedFrames() }
        button("Yerel zaman çizelgesini oynat") { launchRun(null) }
        val modelPicker=Spinner(host).apply {
            adapter=ArrayAdapter(host,android.R.layout.simple_spinner_dropdown_item,Model.entries.map { it.title })
            setSelection(settings.model.ordinal)
            contentDescription="Video deney modeli"
        }
        controls.addView(modelPicker)
        button("Seçilen modelle oynat") {
            if(settings.key.isBlank()) { label.text="Anahtarı uygulama ayarlarına girin."; return@button }
            AlertDialog.Builder(host).setTitle("Video karelerini gönder")
                .setMessage("Yalnız kişisel veri içermeyen deney videosu kullanın. Görüntü örnekleri Google’a gönderilir. Etiket ve video sesi telefonda kalır.")
                .setPositiveButton("Başlat"){_,_-> launchRun(Model.entries[modelPicker.selectedItemPosition])}
                .setNegativeButton("Vazgeç",null).show()
        }
        controls.addView(TextView(host).apply {text="Son örnek ve model bulguları"})
        controls.addView(image,LinearLayout.LayoutParams(-1,(190*host.resources.displayMetrics.density).toInt()))
        controls.addView(Button(host).apply {text="Oynatmayı durdur";setOnClickListener {job?.cancel()} })
        enabled(false);label.text="Video hazırlanıyor"
        player.setOnPreparedListener {
            prepared=true
            host.lifecycleScope.launch {
                frameCount=withContext(Dispatchers.IO) {
                    val reader=android.media.MediaMetadataRetriever()
                    try { reader.setDataSource(host,uri)
                        if(android.os.Build.VERSION.SDK_INT>=28) reader.extractMetadata(
                            android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() else null
                    } catch(e:Exception) {null} finally {reader.release()}
                }
            }
            if(player.videoWidth.toLong()*player.videoHeight>9_000_000 || length !in 1000..300000) label.text="En fazla 9 megapiksel, 1 saniye ile 5 dakika arasında yerel video seçin."
            else { label.text="Süre $length ms. İsteğe bağlı her olay için bir satır girin.";enabled(true) }
        }
        player.setOnSeekCompleteListener { restart.complete(Unit) }
        player.setOnCompletionListener { ended=true }
        player.setOnErrorListener { _,_,_ ->
            ended=true;label.text="Video çözülemedi."
            run?.status="video hatası";job?.cancel();true
        }
        texture.surfaceTextureListener=object:TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(t:SurfaceTexture,w:Int,h:Int) {
                runCatching {
                    surface=Surface(t);player.setSurface(surface)
                    player.setDataSource(host,uri);player.setVolume(0f,0f);player.prepareAsync()
                }.onFailure {label.text="Yerel video açılamadı."}
            }
            override fun onSurfaceTextureSizeChanged(t:SurfaceTexture,w:Int,h:Int) {}
            override fun onSurfaceTextureDestroyed(t:SurfaceTexture):Boolean = true
            override fun onSurfaceTextureUpdated(t:SurfaceTexture) {
                if (!playingRun || !prepared || ended || released) return
                val at=clock()
                if(at-lastSample<100) return
                val small=texture.getBitmap(32,24) ?: return
                val pixels=IntArray(768)
                small.getPixels(pixels,0,32,0,0,32,24);small.recycle()
                for(i in pixels.indices) {
                    val rgb=pixels[i];pixels[i]=(Color.red(rgb)*77+Color.green(rgb)*150+Color.blue(rgb)*29)/256
                }
                history.add(Sample(at,0,pixels));latestPos=player.currentPosition;latestAt=at;lastSample=at
                if(audioFrames.values.any { history.check(it.at,at)==Match.CHANGED }) voice.stop()
            }
        }
        dlg.setOnDismissListener {
            released=true;playingRun=false;job?.cancel();stopSource()
            player.release();surface?.release();image.result=null
        }
        dlg.show()
    }

    private fun fixedFrames() {
        if(!prepared || job?.isActive==true) return
        val events=runCatching {parseEvents(tags.text.toString(),length)}.getOrElse {
            label.text="Etiket zamanlarını kontrol edin.";return
        }
        labels.edit().putString(ref,tags.text.toString()).apply()
        val r=ReplayRun(ref,null,length,events,settings.spatial,settings.quality,0,"etiket kareleri")
        val positions=(listOf(0)+events.map {it.at}+events.map {it.until.coerceAtMost(length-1)}).distinct().sorted()
        settings.trials.runs.addFirst(r)
        while(settings.trials.runs.size>8) settings.trials.runs.removeLast()
        enabled(false)
        job=host.lifecycleScope.launch {
            val reader=android.media.MediaMetadataRetriever()
            try {
                withContext(Dispatchers.IO) {reader.setDataSource(host,uri)}
                r.origin=clock()
                for(pos in positions) {
                    val frame=withContext(Dispatchers.IO) {
                        val bmp=reader.getFrameAtTime(pos*1000L,android.media.MediaMetadataRetriever.OPTION_CLOSEST)
                            ?: throw Issue(Fault.CAMERA)
                        encodeFrame(bmp,0,false,r.quality,clock(),System.currentTimeMillis())
                    }
                    val f=ReplayFrame(pos,frame.time,frame.jpeg.size)
                    f.done=clock();f.digest=frame.digest;f.status="sabit zaman örneği";r.frames.add(f)
                    image.result=null
                    image.background=android.graphics.drawable.BitmapDrawable(host.resources,frame.image)
                }
                r.status="etiket örnekleri tamamlandı"
            } catch(e:CancellationException) {r.status="iptal"}
            catch(e:Exception) {r.status="etiket karesi okunamadı"}
            finally {
                reader.release()
                if(!released){label.text=r.summary();enabled(true)}
            }
        }
    }
    private fun launchRun(model:Model?) {
        if(!prepared || job?.isActive==true) return
        val events=runCatching {parseEvents(tags.text.toString(),length)}.getOrElse {
            label.text="Her satıra geçerli başlangıç|bitiş|etiket girin. Süre $length ms.";return
        }
        if(model!=null && !online()) { label.text="Bulut için internet bağlantısı gerekiyor.";return }
        labels.edit().putString(ref,tags.text.toString()).apply()
        val r=ReplayRun(ref,model,length,events,settings.spatial,settings.quality,settings.interval,
            model?.let {settings.levels.getValue(it)} ?: "yerel")
        pendingMark=null;markers.text="Olay başlangıcını işaretle"
        r.totalSourceFrames=frameCount
        run=r;settings.trials.runs.addFirst(r)
        while(settings.trials.runs.size>8) settings.trials.runs.removeLast()
        enabled(false);image.result=null
        job=host.lifecycleScope.launch {
            var stage="video"
            try {
                ended=false;history=ViewWindow();latestAt=0;lastSample=0
                if(player.currentPosition!=0) {
                    restart=CompletableDeferred();player.seekTo(0,MediaPlayer.SEEK_CLOSEST)
                    withTimeout(5000){restart.await()}
                }
                if(model!=null) {
                    stage="kurulum"
                    provider=if(model==Model.LIVE) RoboticsLive(settings.key).also {it.continuous=settings.spatial}
                        else Gemini(settings.key,model,r.level).also {it.options=settings.spatial}
                    label.text="Model bağlantısı kuruluyor";val t=clock()
                    withContext(Dispatchers.IO){provider!!.open()};r.setup=clock()-t
                }
                playingRun=true;r.origin=clock();player.start();r.status="oynuyor"
                var memory=SceneMemory()
                var lastVideo=-1
                var lastAt=0L
                // Offline always uses a fixed one-second minimum sampling grid.
                val interval=if(model==null) 1000 else settings.interval.coerceAtLeast(0)
                while(!ended && r.frames.size<300) {
                    ensureActive()
                    if(model!=null && (r.frames.size>=settings.limits.session ||
                            clock()-r.origin>=settings.limits.minutes*60000L)) {r.status="cihaz sınırı";break}
                    stage="örnek bekleme"
                    if(latestAt==0L || latestPos==lastVideo || (model!=null && budget.waitMs(settings.limits)>0) ||
                        (lastVideo>=0 && latestPos-lastVideo<interval) ||
                        (model!=null && model!=Model.LIVE && settings.spatial.adaptive && lastAt>0 &&
                          clock()-lastAt<maxOf(8000,interval) && history.check(lastAt,clock())==Match.SIMILAR)) {
                        delay(75);continue
                    }
                    val pos=latestPos;val at=latestAt
                    if (clock()-at>600) {delay(75);continue}
                    val width=player.videoWidth.coerceAtLeast(1);val height=player.videoHeight.coerceAtLeast(1)
                    val scale=(r.quality.edge.toFloat()/maxOf(width,height)).coerceAtMost(1f)
                    val bitmap=texture.getBitmap((width*scale).toInt().coerceAtLeast(1),(height*scale).toInt().coerceAtLeast(1))
                        ?: throw Issue(Fault.CAMERA)
                    if(lastVideo>=0 && interval>0) r.skipped+=((pos-lastVideo)/interval-1).coerceAtLeast(0)
                    lastVideo=pos;lastAt=at
                    val frame=withContext(Dispatchers.Default) {encodeFrame(bitmap,0,false,r.quality,at,System.currentTimeMillis())}
                    val f=ReplayFrame(pos,at,frame.jpeg.size);r.frames.add(f);activeFrame=f;f.digest=frame.digest
                    label.text="Video $pos ms · ${r.frames.size}. örnek"
                    if(model==null) {
                        f.status="yerel örnek";f.done=clock()
                        image.result=null
                        image.background=android.graphics.drawable.BitmapDrawable(host.resources,frame.image)
                        continue
                    }
                    stage="analiz";budget.reserve(settings.limits)
                    f.sent=clock();val sentTick=tick()
                    val hint=if(r.options.prior && model!=Model.LIVE) memory.context() else ""
                    val remaining=(r.origin+settings.limits.minutes*60000L-clock()).coerceAtLeast(1)
                    val reply=withTimeoutOrNull(remaining) {
                        withContext(Dispatchers.IO) {provider!!.analyze(frame.jpeg,Mode.AUTO,hint)}
                    } ?: throw Issue(Fault.BUDGET)
                    ensureActive();f.done=clock();f.timeline=buildTimeline(frame,f.sent!!,sentTick,reply,r.setup)
                    f.findings=reply.scene.items
                    val id=++settings.serial
                    image.background=null
                    image.result=ResultFrame(id,frame,model,reply,Mode.AUTO,r.level,f.done!!-f.sent!!,r.setup,false)
                    val age=clock()-at
                    val match=history.check(at,clock())
                    f.status=when {
                        ended -> "video bitti"
                        age>=Mode.AUTO.ttl -> "geç"
                        match==Match.CHANGED -> "kadraj değişti"
                        match==Match.UNKNOWN -> "kadraj belirsiz"
                        else -> "geçerli"
                    }
                    if(f.status=="geçerli") {
                        val update=memory.update(reply.scene,at);f.changes=update.changes;f.text=update.message
                        update.message?.let {message ->
                            audioFrames[id]=f
                            voice.speak(message,Notice(message,at,id,Mode.AUTO.ttl))
                        }
                    } else { voice.stop(); memory=SceneMemory() }
                    label.text="Video $pos ms · ${f.status} · ${reply.scene.text}\n${f.changes.joinToString { it.kind+" "+it.f.name }}"
                }
                if(r.status=="oynuyor") r.status=if(ended) "tamamlandı" else "örnek sınırı"
            } catch(e:CancellationException) {
                if(r.status!="video hatası") r.status="durduruldu"
                activeFrame?.takeIf {it.done==null}?.status="iptal"
            } catch(e:Exception) {
                r.errorStage=stage;r.errorCode=(e as? Issue)?.code
                r.status=(e as? Issue)?.reason ?: "Video veya istek işlenemedi."
                activeFrame?.takeIf {it.done==null}?.status="hata"
            } finally {
                activeFrame=null;playingRun=false;stopSource()
                if(!released) {
                    runCatching { if(player.isPlaying) player.pause() }
                    label.text=r.summary()+"\nRapor için Denemeyi değerlendir ekranını açın."
                    enabled(true)
                }
            }
        }
    }
}

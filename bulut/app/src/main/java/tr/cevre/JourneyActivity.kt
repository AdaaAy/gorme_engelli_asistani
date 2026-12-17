package tr.cevre

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.InputFilter
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.*
import androidx.lifecycle.*
import kotlinx.coroutines.launch

class JourneyActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("journey", MODE_PRIVATE) }
    private lateinit var column: LinearLayout
    private lateinit var target: EditText
    private var origin = ""
    private lateinit var from: TextView
    private lateinit var modes: RadioGroup
    private lateinit var walk: RadioButton
    private lateinit var transit: RadioButton
    private lateinit var status: TextView
    private lateinit var lastResult: TextView
    private lateinit var start: Button
    private lateinit var stop: Button
    private lateinit var pause: Button
    private lateinit var maps: Button
    private lateinit var speak: Button
    private lateinit var cloudOptions: Button
    private lateinit var history: FieldHistory
    private lateinit var replay: FieldReplay
    private lateinit var reports: Button
    private lateinit var marker: Button
    private lateinit var speechSettings: Button
    private lateinit var models: Spinner
    private lateinit var disclosure: TextView
    private val modelChoices = Model.entries
    private val modelLabels = listOf("Gemini 3.5 Flash-Lite", "Gemini 3.8 Flash", "Robotics ER 2", "Robotics ER 2 Live")
    private val selectedModel get() = modelChoices.getOrElse(models.selectedItemPosition) { Model.LITE }
    private var pendingMap = false
    private var starting = false
    private var askedCamera = false
    private var info = ""
    private val bg = Color.rgb(11, 21, 35)
    private val accent = Color.rgb(126, 242, 208)
    private val prefsColor = Color.rgb(35, 56, 79)
    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (has(Manifest.permission.CAMERA)) {
            requestedStart()
        } else {
            starting = false
            info = "Yolculuk için kamera izni gerekiyor."
            render()
        }
    }
    private val dictate = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        if (reply.resultCode == Activity.RESULT_OK) {
            reply.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
                target.setText(it)
                target.setSelection(target.length())
                start.requestFocus()
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        history = FieldHistory(this)
        replay = FieldReplay(this)
        // Drop the retired 0.12 connection settings without touching AI Studio keys or field history.
        if (prefs.contains("googleCloud")) {
            deleteSharedPreferences("project_connection")
            deleteSharedPreferences("google_cloud_limits")
            prefs.edit().remove("googleCloud").apply()
        }
        // Version 0.7 unpacked the optional depth model into this disposable cache file.
        java.io.File(cacheDir, "depth-5ad16964.onnx").delete()
        pendingMap = savedInstanceState?.getBoolean("pending") == true
        askedCamera = prefs.getBoolean("askedCamera", false)
        val screen = ScrollView(this).apply { setBackgroundColor(bg); isFillViewport = true }
        ViewCompat.setOnApplyWindowInsetsListener(screen) { v, insets ->
            val edges = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusableInTouchMode = true
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        screen.addView(column)
        setContentView(screen)
        label("Yolculuk", 32).apply { setTextColor(accent); typeface = Typeface.DEFAULT_BOLD; ViewCompat.setAccessibilityHeading(this, true) }
        target = field("Nereye gitmek istiyorsunuz?", "Hastane, durak veya adres")
        target.setText(savedInstanceState?.getString("target") ?: lastTarget)
        speak = button("Hedefi söyle") {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Nereye gitmek istiyorsunuz?")
            try { dictate.launch(intent) } catch (_: ActivityNotFoundException) {
                info = "Sesli giriş kullanılamıyor. Hedefi yazabilirsiniz."
                render()
                target.requestFocus()
            }
        }
        origin = savedInstanceState?.getString("origin") ?: if (JourneyService.state.value.active) lastOrigin else ""
        from = label("", 18)
        label("Ulaşım şekli", 19)
        modes = RadioGroup(this)
        fun mode(name: String) = RadioButton(this).apply {
            id = View.generateViewId(); text = name; textSize = 20f; minHeight = dp(50)
            setTextColor(Color.WHITE); modes.addView(this)
        }
        walk = mode("Yürüyerek")
        transit = mode("Toplu taşıma")
        add(modes)
        modes.check(if (savedInstanceState?.getBoolean("transit") ?: prefs.getBoolean("transit", false)) transit.id else walk.id)
        val modelTitle = label("Çevreyi yorumlayan model", 20)
        models = picker(modelTitle, modelLabels, modelChoices.indexOfFirst {
            it.id == prefs.getString("model", Model.LITE.id)
        }.coerceAtLeast(0))
        disclosure = label("", 16)
        start = button("Yolculuğu başlat", true, ::prepare)
        status = label("", 17).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        // Keep the result available for review without triggering a second spoken alert.
        lastResult = label("", 19)
        maps = button("Rotayı Haritalar’da aç", action = ::openMap)
        speechSettings = button("Türkçe ses ayarlarını aç") {
            runCatching { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        marker = button("Bu anı işaretle") { command(JourneyService.MARK) }
        pause = button("Çevre uyarılarını duraklat") { command(JourneyService.TOGGLE) }
        stop = button("Yolculuğu bitir") { command(JourneyService.STOP) }
        cloudOptions = button("Ayarlar ve geçmiş", action = ::optionsDialog)
        reports = button("Deneme kayıtları") { history.show() }
        models.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                prefs.edit().putString("model", modelChoices[pos].id).apply()
                info = ""
                render()
            }
        }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { JourneyService.state.collect { value ->
            if (value.active || value.message.isNotEmpty()) starting = false
            if (!value.active && value.message.isNotEmpty() && !starting) pendingMap = false
            render()
            if (value.ready && !value.paused && pendingMap && value.audioReady) {
                pendingMap = false
                openMap()
            }
        } } }
        render()
    }
    private fun add(v: View) = column.addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    private fun label(s: String, size: Int) = TextView(this).apply {
        text = s; textSize = size.toFloat(); setTextColor(Color.WHITE); add(this)
    }
    private fun field(name: String, placeholder: String): EditText {
        val title = label(name, 20)
        return EditText(this).apply {
            id = View.generateViewId(); title.labelFor = id; hint = placeholder; textSize = 19f
            setSingleLine(); imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(InputFilter.LengthFilter(180)); minHeight = dp(54)
            setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY); add(this)
        }
    }
    private fun button(s: String, prominent: Boolean = false, action: () -> Unit) = Button(this).apply {
        text = s; textSize = 18f; isAllCaps = false; minHeight = dp(56)
        setTextColor(if (prominent) bg else Color.WHITE)
        backgroundTintList = null
        background = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x44777777),
            GradientDrawable().apply { setColor(if (prominent) accent else prefsColor); cornerRadius = dp(12).toFloat() }, null)
        setOnClickListener { action() }; add(this)
    }
    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun picker(title: TextView, items: List<String>, index: Int): Spinner = Spinner(this).apply {
        id = View.generateViewId(); title.labelFor = id; contentDescription = title.text
        adapter = ArrayAdapter(this@JourneyActivity, android.R.layout.simple_spinner_dropdown_item, items)
        minimumHeight = dp(52); setSelection(index); add(this)
    }
    private fun optionsDialog() {
        val saved = runCatching { CloudKey(this).read().isNotBlank() }.getOrDefault(false)
        val pictures = prefs.getBoolean(MARK_PICTURES, false)
        val options = arrayOf("Başlangıç konumu", "Analiz aralığı · ${intervalLabel(intervalSeconds)}", "Son yolculuk",
            if (saved) "Manuel betimleme · Anahtar kayıtlı" else "Manuel betimleme ve API anahtarı",
            "Haritalar adımları · ${MapContext.status(this)}", "Videoyla dene",
            "İşaretlere görüntü ekle · " + (if (pictures) "Açık" else "Kapalı"), "Deneme rehberi")
        AlertDialog.Builder(this).setItems(options) { _, index ->
            when (index) {
                0 -> {
                    val input = EditText(this).apply {
                        setSingleLine(); filters = arrayOf(InputFilter.LengthFilter(180))
                        hint = "Mevcut konumum"; setText(origin)
                    }
                    AlertDialog.Builder(this).setTitle(options[index]).setView(input)
                        .setPositiveButton("Uygula") { _, _ -> origin = input.text.toString().trim(); render() }
                        .setNeutralButton("Mevcut konum") { _, _ -> origin = ""; render() }
                        .setNegativeButton("Vazgeç", null).show()
                }
                1 -> intervalDialog()
                2 -> {
                    val summary = prefs.getString("summary", "Henüz yolculuk yok.")
                    val review = JourneyService.state.value.review
                    AlertDialog.Builder(this).setTitle(options[index]).setMessage("$summary\n$review".trim())
                        .setPositiveButton("Kapat", null).show()
                }
                3 -> startActivity(Intent(this, MainActivity::class.java))
                4 -> MapContext.settings(this)
                5 -> if (saved) replay.show(selectedModel, intervalSeconds * 1000L)
                    else askKey { replay.show(selectedModel, intervalSeconds * 1000L) }
                6 -> AlertDialog.Builder(this).setTitle("İşaretlere görüntü ekle")
                    .setMessage("Açarsanız yürüyüşte İşaretle’ye bastığınızda son iki kare ve varsa son model girdisi telefona kaydedilir. Bir denemede en fazla 12 görüntülü işaret tutulur. Görüntüler yalnızca görüntülü ZIP dosyasına eklenir. Kadrajda kişiler ve özel bilgiler görünebilir.")
                    .setPositiveButton(if (pictures) "Kapat" else "Aç") { _, _ ->
                        prefs.edit().putBoolean(MARK_PICTURES, !pictures).apply()
                    }.setNegativeButton("Vazgeç", null).show()
                7 -> AlertDialog.Builder(this).setTitle("İlk deneme")
                    .setMessage("""
                        1. Ana ekranda modeli seçin. Ayarlar ve geçmiş içinden Videoyla dene ve Örneği oynat seçeneklerini açın. 24 saniyelik videoyu ekranda tutun.

                        2. Minder 4. saniyede, terlikler 11. saniyede belirir. Deneme kayıtları’nda bu sözcükleri içeren seslerin ne zaman başladığı ve tamamlanıp tamamlanmadığı görünür.

                        3. Yürüyüşte Haritalar rotayı tarif eder. Gerekirse rotayı seçip Başlat’a dokunun. Çevre Asistanı yeni bulguları kısaca söyler. Aynı sahnede sessizlik beklenir. Geciken yorumlar elenebilir.

                        4. Bir sorun görürseniz bildirimde İşaretle’yi kullanın. Bitir’e dokunduktan sonra Deneme kayıtları’nda o anı seçip not ekleyin ve raporu kaydedin.

                        İlk yürüyüşü refakatle, trafikten uzak bir alanda yapın. Sessizlik yolun açık olduğunu göstermez.
                    """.trimIndent()).setPositiveButton("Kapat", null).show()
            }
        }.show()
    }

    private val intervalSeconds get() = prefs.getInt("journeyCadenceSeconds",
        prefs.getInt("intervalSeconds", 0).let { if (it == 5) 0 else it })
    private fun intervalLabel(seconds: Int) = if (seconds == 0) "En hızlı" else "$seconds saniye"

    private fun intervalDialog() {
        val choices = listOf(0, 2, 4, 5, 6, 12, 30)
        AlertDialog.Builder(this).setTitle("Hedef gönderim aralığı")
            .setSingleChoiceItems(choices.map(::intervalLabel).toTypedArray(), choices.indexOf(intervalSeconds)) { dialog, index ->
                prefs.edit().putInt("journeyCadenceSeconds", choices[index]).apply()
                dialog.dismiss()
            }.setNeutralButton("Google kotası") { _, _ -> rpmDialog() }
            .setNegativeButton("Vazgeç", null).show()
    }

    private fun rpmDialog() {
        val model = selectedModel
        val input = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = "Dakikada istek sayısı (RPM)"
            filters = arrayOf(InputFilter.LengthFilter(7))
            setText(modelRpm(model)?.toString().orEmpty())
            setSelectAllOnFocus(true)
        }
        val dialog = AlertDialog.Builder(this).setTitle(model.title)
            .setMessage("Google sınırı bildirirse bu değer otomatik kaydedilir. Projenizin kotası değişirse yeni RPM değerini girin veya yeniden öğrenmeyi seçin. Bu ayar yalnızca gönderim hızını düzenler.")
            .setView(input)
            .setPositiveButton("Uygula", null)
            .setNeutralButton("Yeniden öğren") { _, _ -> saveModelRpm(model, null); render() }
            .setNegativeButton("Vazgeç", null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val rpm = input.text.toString().toIntOrNull()
            if (rpm == null || rpm <= 0) input.error = "Pozitif bir sayı girin"
            else {
                saveModelRpm(model, rpm)
                dialog.dismiss()
                render()
            }
        }
    }

    private fun askKey(afterSave: () -> Unit = ::prepare) {
        val input = EditText(this).apply {
            hint = "Google AI Studio anahtarı"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSaveEnabled = false; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        val dialog = AlertDialog.Builder(this).setTitle("Bulut anahtarını bir kez kaydet")
            .setView(input).setNegativeButton("Vazgeç",null).setPositiveButton("Kaydet ve başlat",null).create()
        dialog.create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.setOnDismissListener { input.text.clear() }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val key = input.text.toString().trim()
            if (key.length !in 12..512 || key.any { it.code !in 33..126 }) input.error = "Anahtarı kontrol edin"
            else if (runCatching { CloudKey(this).save(key) }.isFailure) input.error = "Anahtar saklanamadı"
            else { dialog.dismiss(); afterSave() }
        }
    }

    private fun prepare() {
        if (starting || JourneyService.state.value.active) return
        if (target.text.isBlank()) { target.error = "Bir hedef girin"; target.requestFocus(); return }
        if (runCatching { CloudKey(this).read() }.getOrNull().isNullOrBlank()) {
            askKey(); return
        }
        if (!has(Manifest.permission.CAMERA) && askedCamera && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            info = "İzinler bölümünden kamerayı açıp yolculuğu başlatın."
            render()
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            return
        }
        val needed = mutableListOf<String>()
        if (!has(Manifest.permission.CAMERA)) {
            needed += Manifest.permission.CAMERA
            askedCamera = true
            prefs.edit().putBoolean("askedCamera", true).apply()
        }
        if (!prefs.getBoolean("optionalAsked", false)) {
            if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) {
                needed += Manifest.permission.ACCESS_FINE_LOCATION
                needed += Manifest.permission.ACCESS_COARSE_LOCATION
            }
            if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) needed += Manifest.permission.POST_NOTIFICATIONS
            prefs.edit().putBoolean("optionalAsked", true).apply()
        }
        if (needed.isEmpty()) requestedStart() else permissions.launch(needed.toTypedArray())
    }
    private fun requestedStart() {
        if (JourneyService.state.value.active || starting) return
        lastTarget = target.text.toString().trim()
        lastOrigin = origin
        prefs.edit().putBoolean("transit", transit.isChecked).apply()
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(target.windowToken, 0)
        info = ""
        JourneyService.state.value = JourneyState()
        starting = true
        pendingMap = true
        render()
        try { startForegroundService(Intent(this, JourneyService::class.java).setAction(JourneyService.START)
            .putExtra("model",selectedModel.id)
            .putExtra("transit", transit.isChecked)
            .putExtra("intervalSeconds", intervalSeconds)) }
        catch (_: RuntimeException) {
            starting = false; pendingMap = false; info = "Kamera hizmeti başlatılamadı."; render()
        }
    }
    private fun openMap() {
        pendingMap = false
        val builder = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
            .appendQueryParameter("api", "1")
            .appendQueryParameter("destination", target.text.toString().trim())
            .appendQueryParameter("travelmode", if (transit.isChecked) "transit" else "walking")
        if (origin.isNotEmpty()) builder.appendQueryParameter("origin", origin)
        else if (walk.isChecked) builder.appendQueryParameter("dir_action", "navigate")
        val intent = Intent(Intent.ACTION_VIEW, builder.build())
        try { startActivity(Intent(intent).setPackage("com.google.android.apps.maps")) }
        catch (_: ActivityNotFoundException) {
            try { startActivity(intent) } catch (_: ActivityNotFoundException) {
                info = "Harita açılamadı. Haritalar uygulamasını etkinleştirin."; render()
            }
        }
    }
    private fun command(action: String) { startService(Intent(this, JourneyService::class.java).setAction(action)) }
    private fun render() {
        val state = JourneyService.state.value
        val busy = starting || state.active
        target.isEnabled = !busy
        speak.isVisible = !busy
        from.text = "Başlangıç · $origin"
        from.isVisible = origin.isNotEmpty()
        walk.isEnabled = !busy
        transit.isEnabled = !busy
        models.isEnabled = !busy
        start.isVisible = !busy
        disclosure.isVisible = !busy
        if (!busy) {
            disclosure.text = "Yol tarifini Haritalar verir. Kamera kareleri Google AI Studio API’sine gönderilir. Yorumlar ve süreler telefona kaydedilir." +
                (modelRpm(selectedModel)?.let { "\nGoogle kotası · ${rpmText(it)}" } ?: "")
        }
        maps.isVisible = state.ready
        speechSettings.isVisible = state.active && state.audio.isNotEmpty() && !state.audioReady &&
            !state.audio.contains("hazırlanıyor")
        marker.isVisible = state.ready && !state.paused
        reports.isVisible = !busy
        stop.isVisible = state.active
        pause.isVisible = state.ready
        cloudOptions.isVisible = !busy
        pause.text = if (state.paused) "Çevre uyarılarını sürdür" else "Çevre uyarılarını duraklat"
        val lines = buildList {
            if (info.isNotEmpty()) add(info)
            if (starting) add("Kamera hazırlanıyor.")
            else if (state.message.isNotEmpty()) add(state.message)
            if (state.active && state.audio.isNotEmpty()) add(state.audio)
            if (state.active && state.cloud.isNotEmpty()) add(state.cloud)
        }.joinToString("\n")
        status.isVisible = lines.isNotBlank()
        if (status.text.toString() != lines) status.text = lines
        lastResult.isVisible = state.lastResult.isNotBlank()
        if (lastResult.text.toString() != state.lastResult) lastResult.text = state.lastResult
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("pending", pendingMap)
        outState.putString("target", target.text.toString())
        outState.putString("origin", origin)
        outState.putBoolean("transit", transit.isChecked)
    }
    private companion object {
        var lastTarget = ""
        var lastOrigin = ""
    }
}

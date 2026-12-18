package tr.cevre

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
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
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.*
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.*
import kotlinx.coroutines.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import android.location.LocationManager
import android.location.LocationListener
import android.location.Location

internal fun journeyPermissions(freeWalk: Boolean, optionalAsked: Boolean, has: (String) -> Boolean) = buildList {
    if (!has(Manifest.permission.CAMERA)) add(Manifest.permission.CAMERA)
    if (freeWalk || optionalAsked) return@buildList
    if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}

class JourneyActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("journey", MODE_PRIVATE) }
    private lateinit var column: LinearLayout
    private lateinit var target: EditText
    private var origin = ""
    private lateinit var from: TextView
    private lateinit var home: LinearLayout
    private lateinit var journey: LinearLayout
    private lateinit var confirmation: LinearLayout
    private lateinit var candidate: TextView
    private val confirmationBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { finishVoiceInput() }
    }
    private lateinit var preview: LinearLayout
    private lateinit var previewName: TextView
    private lateinit var previewMode: TextView
    private lateinit var previewInfo: TextView
    private lateinit var screen: ScrollView
    private val previewBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { showPreview(false) }
    }
    private lateinit var camera: WalkingView
    private lateinit var cameraPicture: FrameLayout
    private lateinit var frameLabel: TextView
    private lateinit var walkInfo: TextView
    private lateinit var summary: TextView
    private lateinit var status: TextView
    private lateinit var feedback: TextView
    private lateinit var primary: Button
    private lateinit var stop: Button
    private lateinit var pause: Button
    private lateinit var maps: Button
    private lateinit var history: FieldHistory
    private lateinit var replay: FieldReplay
    private lateinit var marker: Button
    private lateinit var speechSettings: Button
    private var transit = false
    private val modelChoices = Model.entries
    private val modelLabels = listOf("Gemini 3.5 Flash-Lite", "Gemini 3.8 Flash", "Robotics ER 2", "Robotics ER 2 Live")
    private val selectedModel get() = modelChoices.firstOrNull { it.id == prefs.getString("model", null) } ?: Model.LITE
    private lateinit var previewMap: JourneyMap
    private lateinit var walkingMap: JourneyMap
    private lateinit var routeDetails: TextView
    private var previewJob: Job? = null
    private var previewRoute = RouteView()
    private val routePermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        loadPreview()
    }
    private var freeWalk = false
    private var starting = false
    private var askedCamera = false
    private var info = ""
    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (has(Manifest.permission.CAMERA)) {
            requestedStart()
        } else {
            starting = false
            info = getString(R.string.camera_permission)
            render()
        }
    }
    private val dictate = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        val heard = if (reply.resultCode == Activity.RESULT_OK) {
            reply.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }?.trim()
        } else null
        when {
            heard.isNullOrEmpty() -> finishVoiceInput(getString(R.string.voice_empty))
            heard.length > TARGET_LIMIT -> finishVoiceInput(getString(R.string.voice_long))
            else -> reviewVoiceInput(heard)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        history = FieldHistory(this)
        replay = FieldReplay(this)
        // Version 0.7 unpacked the optional depth model into this disposable cache file.
        java.io.File(cacheDir, "depth-5ad16964.onnx").delete()
        freeWalk = savedInstanceState?.getBoolean("freeWalk") == true
        askedCamera = prefs.getBoolean("askedCamera", false)
        onBackPressedDispatcher.addCallback(this, previewBack)
        onBackPressedDispatcher.addCallback(this, confirmationBack)
        screen = ScrollView(this).apply { setBackgroundColor(Color.WHITE) }
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        ViewCompat.setOnApplyWindowInsetsListener(screen) { v, insets ->
            val edges = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isFocusableInTouchMode = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        screen.addView(column)
        setContentView(screen)
        WindowCompat.getInsetsController(window, screen).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        val root = column
        home = section()
        column = home
        home.setPadding(dp(18), dp(12), dp(18), dp(12))
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        add(header)
        header.addView(TextView(this).apply {
            text = getString(R.string.brand)
            wrapText(21)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Leaf.ink)
            leading(Symbol.Logo, 40, Leaf.green)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val settings = ImageButton(this).apply {
            id = View.generateViewId()
            contentDescription = getString(R.string.options)
            setImageDrawable(icon(Symbol.Settings))
            background = surface(Leaf.soft, Leaf.soft)
            setOnClickListener { optionsDialog() }
        }
        header.addView(settings, dp(48), dp(48))
        feedback = label("").apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            badge()
        }
        val question = heading(R.string.destination_question)
        question.textSize = 36f
        question.id = View.generateViewId()
        primary = button(R.string.speak_target, true) {
            if (target.text.isNotBlank()) showPreview(true) else dictateTarget()
        }.apply {
            id = View.generateViewId()
            accessibilityTraversalAfter = question.id
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        target = field(getString(R.string.write_target), getString(R.string.target_hint))
        root.nextFocusForwardId = primary.id
        primary.accessibilityTraversalBefore = target.id
        target.setText(savedInstanceState?.getString("target") ?: lastTarget)
        var hasTarget = target.text.isNotBlank()
        updatePrimary(hasTarget)
        target.doAfterTextChanged {
            val entered = !it.isNullOrBlank()
            if (hasTarget != entered) {
                hasTarget = entered
                updatePrimary(hasTarget)
            }
        }
        button(R.string.free_walk, true) { prepare(free = true) }.apply {
            id = View.generateViewId()
            accessibilityTraversalAfter = target.id
            tint(Leaf.mint, Leaf.ink, Leaf.green)
            leading(Symbol.Walk, 32, Leaf.ink)
            ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_CLICK,
                getString(R.string.action_free_walk)) { view, _ -> view.performClick() }
        }
        origin = savedInstanceState?.getString("origin") ?: if (JourneyService.state.value.active) lastOrigin else ""
        from = label("")
        transit = savedInstanceState?.getBoolean("transit") ?: prefs.getBoolean("transit", false)
        label(getString(R.string.travel_mode), 21).typeface = Typeface.DEFAULT_BOLD
        travelChoices()
        cityHeader(152, homeCard = true)
        val recent = button(R.string.history) { history.showJourneys() }
        recent.leading(Symbol.History)
        recent.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        recent.tint(Color.WHITE, Leaf.ink, Leaf.soft)
        recent.setCompoundDrawablesRelative(recent.compoundDrawablesRelative[0], null, recent.icon(Symbol.Next, 22), null)
        recent.id = View.generateViewId()
        recent.nextFocusForwardId = settings.id
        settings.accessibilityTraversalAfter = recent.id
        column = root
        confirmation = section().apply {
            setPadding(dp(18), dp(24), dp(18), dp(12))
            isVisible = false
        }
        column = confirmation
        heading(R.string.check_target)
        candidate = label("", 24).apply { badge() }
        button(R.string.confirm_target, true) {
            target.setText(candidate.text)
            target.setSelection(target.length())
            finishVoiceInput()
        }.leading(Symbol.Next, 28, Color.WHITE)
        button(R.string.repeat_target, true, ::dictateTarget).apply {
            tint(Leaf.mint, Leaf.ink, Leaf.green)
            leading(Symbol.Voice, 32, Leaf.ink)
        }
        button(R.string.cancel_target) { finishVoiceInput() }
        column = root
        preview = section()
        column = preview
        button(R.string.edit_destination) { showPreview(false) }
        previewMap = JourneyMap(this, this)
        column.addView(previewMap, LinearLayout.LayoutParams(-1, dp(mapHeight(420))))
        column = sheet(overlap = false)
        previewMode = label("").apply { badge() }
        previewName = heading(R.string.preview)
        button(R.string.preview_maps) { requestPreview() }.leading(Symbol.Map)
        label(getString(R.string.disclosure), AppStyle.caption).setTextColor(Leaf.green)
        previewInfo = label("").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        button(R.string.start_trip, true) { prepare(free = false) }.leading(Symbol.Next, 26, Color.WHITE)
        column = root
        journey = section()
        column = journey
        buildWalkingScreen()
        previewBack.isEnabled = savedInstanceState?.getBoolean("preview") == true && target.text.isNotBlank()
        savedInstanceState?.getString("candidate")?.let(::reviewVoiceInput)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.RESUMED) { JourneyService.state.collect { value ->
            if (value.active || value.message.isNotEmpty()) starting = false
            render()
        } } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) {
            JourneyService.routeState.collect { render() }
        } }
        if (previewBack.isEnabled) loadPreview()
        render()
    }
    private fun buildWalkingScreen() {
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        fun tool(symbol: Symbol, label: Int, action: () -> Unit) {
            header.addView(ImageButton(this).apply {
                background = surface(Leaf.soft, Leaf.soft)
                setImageDrawable(icon(symbol))
                contentDescription = getString(label)
                setOnClickListener { action() }
            }, dp(48), dp(48))
        }
        tool(Symbol.Back, R.string.walk_background) { moveTaskToBack(true) }
        header.addView(TextView(this).apply {
            setText(R.string.active_trip)
            wrapText(23)
            gravity = Gravity.CENTER
            setTextColor(Leaf.ink)
            typeface = Typeface.DEFAULT_BOLD
            ViewCompat.setAccessibilityHeading(this, true)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        tool(Symbol.Settings, R.string.walk_settings) {
            val state = JourneyService.state.value
            AlertDialog.Builder(this).setTitle(R.string.walk_settings)
                .setMessage(listOf(getString(if (state.freeWalk) R.string.free_walk else modeLabel()), state.audio.takeIf { !state.audioReady }.orEmpty()).filter { it.isNotBlank() }.joinToString("\n"))
                .setPositiveButton(android.R.string.ok, null).show()
        }
        column.addView(header, LinearLayout.LayoutParams(-1, -2))
        summary = label("", 21).apply {
            badge()
            leading(if (transit) Symbol.Bus else Symbol.Walk)
            (layoutParams as LinearLayout.LayoutParams).apply { marginStart = dp(14); marginEnd = dp(14) }
        }
        walkingMap = JourneyMap(this, this, follow = true)
        column.addView(walkingMap, LinearLayout.LayoutParams(-1, dp(mapHeight(230))))
        routeDetails = label("").apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            badge()
        }
        camera = WalkingView(this)
        val picture = FrameLayout(this).apply {
            addView(camera, FrameLayout.LayoutParams(-1, -1))
        }
        frameLabel = TextView(this).apply {
            setText(R.string.walk_frame)
            wrapText(14)
            setTextColor(Color.WHITE)
            background = surface(Leaf.ink, Color.WHITE)
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        picture.addView(frameLabel, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.TOP).apply {
            topMargin = dp(8)
            marginStart = dp(8)
        })
        cameraPicture = picture
        column.addView(picture, LinearLayout.LayoutParams(-1, dp(mapHeight(160))))
        column = sheet()
        status = label("", 22).apply {
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(96)
            badge()
        }
        pause = button(R.string.walk_pause, true) { command(JourneyService.PAUSE) }
        maps = button(R.string.walk_map) { command(JourneyService.ROUTE_RETRY) }.apply {
            leading(Symbol.Map)
        }
        stop = button(R.string.walk_finish) { command(JourneyService.STOP) }.apply {
            contentDescription = getString(R.string.finish_trip)
            leading(Symbol.Stop)
        }
        if (resources.configuration.run { screenWidthDp >= 360 && fontScale <= 1.15f }) {
            val row = LinearLayout(this)
            column.removeView(maps)
            column.removeView(stop)
            row.addView(maps, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
            row.addView(stop, LinearLayout.LayoutParams(0, -2, 1f))
            add(row)
        }
        walkInfo = label("").apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        speechSettings = button(R.string.audio_settings) {
            runCatching { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        marker = button(R.string.mark) { command(JourneyService.MARK) }
    }

    override fun onStop() {
        camera.clear()
        super.onStop()
    }

    private fun updatePrimary(hasTarget: Boolean) {
        primary.setText(if (hasTarget) R.string.preview else R.string.speak_target)
        if (hasTarget) primary.leading(Symbol.Next, 28, Color.WHITE) else primary.leading(Symbol.Voice, 52)
        val action = if (hasTarget) R.string.action_preview else R.string.action_speak_target
        ViewCompat.replaceAccessibilityAction(primary, AccessibilityActionCompat.ACTION_CLICK,
            getString(action)) { view, _ -> view.performClick() }
    }
    private fun reviewVoiceInput(heard: String) {
        if (starting || JourneyService.state.value.active) return
        candidate.text = heard
        ViewCompat.setAccessibilityPaneTitle(confirmation, getString(R.string.voice_review, heard))
        confirmationBack.isEnabled = true
        render()
        screen.scrollTo(0, 0)
    }

    private fun finishVoiceInput(message: String = "") {
        confirmationBack.isEnabled = false
        candidate.text = ""
        info = message
        render()
        screen.scrollTo(0, 0)
        if (message.isNotEmpty()) target.requestFocus() else primary.requestFocus()
    }

    private fun dictateTarget() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.destination_question))
        try { dictate.launch(intent) } catch (_: ActivityNotFoundException) {
            finishVoiceInput(getString(R.string.speech_unavailable))
        } catch (_: SecurityException) {
            finishVoiceInput(getString(R.string.speech_unavailable))
        }
    }
    private fun showPreview(show: Boolean) {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(target.windowToken, 0)
        target.clearFocus()
        previewBack.isEnabled = show
        info = ""
        previewJob?.cancel()
        previewRoute = RouteView()
        previewMap.show(previewRoute)
        render()
        if (show) loadPreview()
        screen.scrollTo(0, 0)
    }

    private fun travelChoices() {
        val stacked = resources.configuration.run { screenWidthDp < 360 || fontScale > 1.15f }
        val group = RadioGroup(this).apply {
            orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        }
        fun choice(title: Int, symbol: Symbol): RadioButton {
            val item = RadioButton(this).apply {
                id = View.generateViewId()
                buttonDrawable = null
                gravity = Gravity.CENTER
                wrapText()
                setText(title)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Leaf.ink)
                setPadding(dp(6), dp(12), dp(6), dp(12))
                if (stacked) leading(symbol) else {
                    setCompoundDrawablesRelative(null, icon(symbol, 36), null, null)
                    compoundDrawablePadding = dp(6)
                }
                minHeight = dp(62)
                fun style(selected: Boolean) {
                    background = if (selected) surface(Leaf.mint, Leaf.ink) else surface(Leaf.soft, Leaf.soft)
                }
                style(false)
                setOnCheckedChangeListener { _, selected -> style(selected) }
            }
            val params = if (stacked) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f)
            if (group.isNotEmpty()) {
                if (stacked) params.topMargin = dp(10) else params.marginStart = dp(10)
            }
            group.addView(item, params)
            return item
        }
        val walk = choice(R.string.walking, Symbol.Walk)
        val bus = choice(R.string.transit, Symbol.Bus)
        group.check(if (transit) bus.id else walk.id)
        group.setOnCheckedChangeListener { _, id -> transit = id == bus.id }
        add(group)
    }

    private fun mapHeight(limit: Int) = resources.configuration.run {
        if (fontScale > 1.3f || screenHeightDp < 600) 132 else minOf(limit, screenHeightDp * limit / 800)
    }

    private fun cityHeader(height: Int, homeCard: Boolean = false, back: Boolean = false) {
        val frame = FrameLayout(this).apply {
            if (homeCard) {
                background = surface(Leaf.soft)
                clipToOutline = true
            }
        }
        val showExample = false
        frame.addView(CityIllustration(this, preview = showExample), FrameLayout.LayoutParams(-1, dp(height)))
        if (homeCard || back) {
            val control = ImageButton(this).apply {
                background = surface(Color.WHITE, Leaf.soft)
                setImageDrawable(icon(if (back) Symbol.Back else Symbol.Locate))
                contentDescription = getString(if (back) R.string.edit_destination else R.string.change_origin)
                setOnClickListener { if (back) showPreview(false) else originDialog() }
            }
            frame.addView(control, FrameLayout.LayoutParams(dp(52), dp(52),
                if (back) Gravity.START or Gravity.TOP else Gravity.END or Gravity.BOTTOM).apply {
                setMargins(dp(12), dp(12), dp(12), dp(12))
            })
        }
        frame.addView(TextView(this).apply {
            setText(if (showExample) R.string.route_illustration else R.string.illustration)
            wrapText(14)
            setTextColor(Leaf.ink)
            setPadding(dp(9), dp(6), dp(9), dp(6))
            background = surface(Color.WHITE, Color.WHITE)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.BOTTOM).apply {
            marginStart = dp(10)
            bottomMargin = dp(if (homeCard) 12 else 32)
            marginEnd = dp(if (homeCard) 80 else 10)
        })
        column.addView(frame, LinearLayout.LayoutParams(-1, -2).apply {
            if (homeCard) bottomMargin = dp(12)
        })
    }

    private fun sheet(overlap: Boolean = true) = section().apply {
        background = surface(Color.WHITE, Color.WHITE).apply { cornerRadius = dp(26).toFloat() }
        setPadding(dp(18), dp(22), dp(18), dp(14))
        (layoutParams as LinearLayout.LayoutParams).topMargin = if (overlap) -dp(22) else 0
    }

    private fun TextView.badge() {
        background = surface(Leaf.mint, Leaf.mint)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        typeface = Typeface.DEFAULT_BOLD
    }

    private fun modeLabel() = if (transit) R.string.transit else R.string.walking
    private fun section() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; add(this) }
    private fun heading(title: Int) = label(getString(title), AppStyle.heading).apply {
        typeface = Typeface.DEFAULT_BOLD
        ViewCompat.setAccessibilityHeading(this, true)
    }
    private fun add(v: View) = column.addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
    private fun label(s: String, size: Int = AppStyle.body) = TextView(this).apply {
        text = s; wrapText(size); setTextColor(Leaf.ink); add(this)
    }
    private fun EditText.addressStyle() {
        isSingleLine = false
        wrapText()
        minHeight = dp(56)
        imeOptions = EditorInfo.IME_ACTION_DONE
    }
    private fun field(name: String, placeholder: String): EditText {
        val title = label(name, 20)
        return EditText(this).apply {
            id = View.generateViewId(); title.labelFor = id; hint = placeholder
            addressStyle()
            filters = arrayOf(InputFilter.LengthFilter(TARGET_LIMIT))
            background = surface(Color.WHITE, Leaf.line)
            leading(Symbol.Search)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextColor(Leaf.ink); setHintTextColor(Leaf.green); add(this)
        }
    }
    private fun button(title: Int, prominent: Boolean = false, action: () -> Unit) = Button(this).apply {
        setText(title)
        actionStyle(prominent)
        typeface = Typeface.DEFAULT_BOLD
        if (prominent) {
            textSize = 24f
            tint(Leaf.ink, Color.WHITE, Leaf.ink)
        } else tint(Color.WHITE, Leaf.ink, Leaf.green)
        setOnClickListener { action() }
        add(this)
    }
    private fun has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun originDialog() {
        val input = EditText(this).apply {
            addressStyle()
            filters = arrayOf(InputFilter.LengthFilter(180))
            hint = getString(R.string.current_location)
            setText(origin)
        }
        AlertDialog.Builder(this).setTitle(R.string.change_origin).setView(input)
            .setPositiveButton(R.string.apply_origin) { _, _ -> origin = input.text.toString().trim(); render() }
            .setNeutralButton(R.string.current_location) { _, _ -> origin = ""; render() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun settingsMenu(title: Int, vararg actions: Pair<Int, () -> Unit>) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val dialog = AlertDialog.Builder(this).setTitle(title)
            .setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton(R.string.close_panel, null).create()
        for ((label, action) in actions) {
            panel.addView(Button(this).apply {
                setText(label)
                actionStyle()
                tint(Color.WHITE, Leaf.ink, Leaf.green)
                setOnClickListener { dialog.dismiss(); action() }
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        dialog.show()
    }

    private fun optionsDialog() = settingsMenu(R.string.options,
        R.string.change_origin to ::originDialog,
        R.string.developer_settings to ::developerOptions)

    private fun developerOptions() = settingsMenu(R.string.developer_settings,
        R.string.cloud_key_title to { askKey {} },
        R.string.model to ::modelDialog,
        R.string.analysis_interval to ::intervalDialog,
        R.string.reports to { history.show() },
        R.string.technical_summary to ::technicalSummary,
        R.string.manual_description to { startActivity(Intent(this, MainActivity::class.java)) },
        R.string.video_trial to {
            if (hasCloudKey()) replay.show(selectedModel, intervalSeconds * 1000L)
            else askKey { replay.show(selectedModel, intervalSeconds * 1000L) }
        },
        R.string.mark_pictures to ::pictureSettings,
        R.string.trial_guide to {
            AlertDialog.Builder(this).setTitle(R.string.trial_guide).setMessage(R.string.trial_guide_text)
                .setPositiveButton(R.string.close_panel, null).show()
        })

    private fun modelDialog() {
        AlertDialog.Builder(this).setTitle(R.string.model)
            .setSingleChoiceItems(ArrayAdapter(this, R.layout.choice, modelLabels), modelChoices.indexOf(selectedModel)) { dialog, pos ->
                prefs.edit().putString("model", modelChoices[pos].id).apply()
                dialog.dismiss()
            }.show()
    }

    private fun technicalSummary() {
        val summary = prefs.getString("summary", getString(R.string.history_empty))
        val review = JourneyService.state.value.review
        AlertDialog.Builder(this).setTitle(R.string.technical_summary).setMessage("$summary\n$review".trim())
            .setPositiveButton(R.string.close_panel, null).show()
    }

    private fun pictureSettings() {
        val pictures = prefs.getBoolean(MARK_PICTURES, false)
        AlertDialog.Builder(this).setTitle(R.string.mark_pictures).setMessage(R.string.mark_pictures_details)
            .setPositiveButton(if (pictures) R.string.disable_setting else R.string.enable_setting) { _, _ ->
                prefs.edit().putBoolean(MARK_PICTURES, !pictures).apply()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun hasCloudKey() = runCatching { CloudKey(this).read().isNotBlank() }.getOrDefault(false)

    private val intervalSeconds get() = prefs.getInt("journeyCadenceSeconds",
        prefs.getInt("intervalSeconds", 0).let { if (it == 5) 0 else it })
    private fun intervalLabel(seconds: Int) = if (seconds == 0) "En hızlı" else "$seconds saniye"

    private fun intervalDialog() {
        val choices = listOf(0, 2, 4, 5, 6, 12, 30)
        AlertDialog.Builder(this).setTitle("Hedef gönderim aralığı")
            .setSingleChoiceItems(ArrayAdapter(this, R.layout.choice, choices.map(::intervalLabel)), choices.indexOf(intervalSeconds)) { dialog, index ->
                prefs.edit().putInt("journeyCadenceSeconds", choices[index]).apply()
                dialog.dismiss()
            }.setNegativeButton("Vazgeç", null).show()
    }

    private fun askKey(afterSave: () -> Unit) {
        val input = EditText(this).apply {
            minHeight = dp(56)
            hint = getString(R.string.cloud_key_title)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSaveEnabled = false; importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.cloud_key_title)
            .setView(input).setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.save_key, null).create()
        dialog.create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.setOnDismissListener { input.text.clear() }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val key = input.text.toString().trim()
            if (key.length !in 12..512 || key.any { it.code !in 33..126 }) input.error = getString(R.string.check_key)
            else if (runCatching { CloudKey(this).save(key) }.isFailure) input.error = getString(R.string.key_save_failed)
            else { dialog.dismiss(); afterSave() }
        }
    }

    private fun prepare(free: Boolean) {
        if (starting || JourneyService.state.value.active) return
        if (!free && target.text.isBlank()) { target.error = "Bir hedef girin"; target.requestFocus(); return }
        if (!hasCloudKey()) {
            AlertDialog.Builder(this).setTitle(R.string.cloud_setup_title).setMessage(R.string.cloud_setup_details)
                .setPositiveButton(R.string.options) { _, _ -> optionsDialog() }
                .setNegativeButton(android.R.string.cancel, null).show()
            return
        }
        if (!has(Manifest.permission.CAMERA) && askedCamera && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
            info = getString(R.string.camera_settings)
            render()
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            return
        }
        freeWalk = free
        val optionalAsked = prefs.getBoolean("optionalAsked", false)
        val needed = journeyPermissions(free, optionalAsked, ::has)
        if (Manifest.permission.CAMERA in needed) {
            askedCamera = true
            prefs.edit().putBoolean("askedCamera", true).apply()
        }
        if (!free && !optionalAsked) prefs.edit().putBoolean("optionalAsked", true).apply()
        if (needed.isEmpty()) requestedStart() else permissions.launch(needed.toTypedArray())
    }
    private fun requestedStart() {
        if (JourneyService.state.value.active || starting) return
        if (!freeWalk) {
            lastTarget = target.text.toString().trim()
            lastOrigin = origin
            prefs.edit().putBoolean("transit", transit).apply()
        }
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(target.windowToken, 0)
        info = ""
        previewJob?.cancel()
        JourneyService.routeState.value = RouteView()
        JourneyService.state.value = JourneyState()
        starting = true
        render()
        try { startForegroundService(Intent(this, JourneyService::class.java).setAction(JourneyService.START)
            .putExtra("model",selectedModel.id)
            .putExtra(JourneyService.FREE_WALK, freeWalk)
            .putExtra("transit", !freeWalk && transit)
            .putExtra("destination", if (freeWalk) "" else lastTarget)
            .putExtra("origin", if (freeWalk) "" else lastOrigin)
            .putExtra("intervalSeconds", intervalSeconds)) }
        catch (_: RuntimeException) {
            starting = false; info = getString(R.string.camera_start_error); render()
        }
    }
    private fun requestPreview() {
        if (origin.isBlank() && !has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            routePermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else loadPreview()
    }

    @android.annotation.SuppressLint("MissingPermission")
    private suspend fun previewPosition(): com.google.android.gms.maps.model.LatLng? {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) return null
        val manager = getSystemService(LocationManager::class.java)
        return withTimeoutOrNull(12000) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        val point = location.routePosition(clock()) ?: return
                        manager.removeUpdates(this)
                        if (continuation.isActive) continuation.resume(point)
                    }
                    @Deprecated("Android compatibility") override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit
                    @Deprecated("Android compatibility")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                }
                continuation.invokeOnCancellation { runCatching { manager.removeUpdates(listener) } }
                try {
                    manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
                } catch (_: Exception) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }

    private fun loadPreview() {
        previewJob?.cancel()
        if (!previewBack.isEnabled) return
        val destination = target.text.toString().trim()
        val start = origin
        val byTransit = transit
        previewRoute = RouteView(status = R.string.route_loading)
        render()
        previewJob = lifecycleScope.launch {
            previewRoute = try {
                if (!BuildConfig.MAPS_AVAILABLE || BuildConfig.ROUTES_API_KEY.isBlank()) {
                    RouteView(status = R.string.route_keys_missing)
                } else {
                    val point = if (start.isBlank()) previewPosition() else null
                    if (point == null && start.isBlank()) RouteView(status = R.string.route_waiting)
                    else RouteView(RoutesClient(this@JourneyActivity).compute(start, point, destination, byTransit), point, status = R.string.route_preview_ready)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                RouteView(status = R.string.route_error)
            }
            previewMap.show(previewRoute)
            render()
        }
    }

    private fun routeText(view: RouteView): String = listOfNotNull(
        getString(view.status),
        view.route?.let { getString(R.string.route_summary, it.meters, (it.seconds + 59) / 60) },
        view.instruction.takeIf { it.isNotBlank() },
        view.route?.steps?.filter { it.transit }?.joinToString("\n") { it.instruction }
            ?.takeIf { view.status == R.string.route_preview_ready && it.isNotBlank() }
    ).joinToString("\n")

    private fun command(action: String) { startService(Intent(this, JourneyService::class.java).setAction(action)) }
    private fun render() {
        val state = JourneyService.state.value
        val busy = starting || state.active
        if (busy) {
            previewBack.isEnabled = false
            confirmationBack.isEnabled = false
        }
        confirmation.isVisible = confirmationBack.isEnabled
        home.isVisible = !busy && !previewBack.isEnabled && !confirmation.isVisible
        preview.isVisible = !busy && previewBack.isEnabled
        if (!busy) camera.clear()
        if (journey.isVisible && !busy && state.message.isNotBlank()) info = ""
        if (journey.isVisible != busy) screen.scrollTo(0, 0)
        journey.isVisible = busy
        if (preview.isVisible) {
            previewName.text = target.text.toString().trim()
            previewMode.text = if (origin.isEmpty()) getString(modeLabel())
                else getString(R.string.trip_summary, getString(modeLabel()), getString(R.string.origin, origin))
            previewMode.leading(if (transit) Symbol.Bus else Symbol.Walk)
            previewInfo.isVisible = true
            previewInfo.text = routeText(previewRoute)
            return
        }
        if (!busy) {
            from.isVisible = origin.isNotEmpty()
            from.text = getString(R.string.origin, origin)
            val message = info.ifEmpty { state.message }
            feedback.isVisible = message.isNotBlank()
            if (feedback.text.toString() != message) feedback.text = message
            return
        }
        val free = if (state.active) state.freeWalk else freeWalk
        val byBus = !free && transit
        val destination = if (free) getString(R.string.free_walk)
            else lastTarget.ifBlank { target.text.toString().ifBlank { getString(modeLabel()) } }
        if (summary.text != destination || summary.tag != byBus) {
            summary.tag = byBus
            summary.text = destination
            summary.leading(if (byBus) Symbol.Bus else Symbol.Walk)
        }
        val route = JourneyService.routeState.value
        walkingMap.isVisible = !free
        val cameraHeight = dp(mapHeight(if (free) 315 else 160))
        if (cameraPicture.layoutParams.height != cameraHeight) {
            cameraPicture.layoutParams = cameraPicture.layoutParams.apply { height = cameraHeight }
        }
        routeDetails.isVisible = !free
        walkingMap.show(route)
        val routeText = routeText(route)
        if (routeDetails.text.toString() != routeText) routeDetails.text = routeText
        maps.isVisible = state.ready && !free && route.status in listOf(R.string.route_error, R.string.route_off_route, R.string.route_waiting)
        maps.contentDescription = getString(R.string.walk_map)
        speechSettings.isVisible = state.active && state.audio.isNotEmpty() && !state.audioReady &&
            !state.audio.contains("hazırlanıyor")
        marker.isVisible = state.ready && !state.paused
        stop.isVisible = state.active
        pause.isVisible = state.ready
        val action = getString(if (state.paused) R.string.walk_resume else R.string.walk_pause)
        if (pause.text != action || pause.compoundDrawablesRelative[0] == null) {
            val commandAction = if (state.paused) JourneyService.RESUME else JourneyService.PAUSE
            pause.setOnClickListener { command(commandAction) }
            pause.text = action
            pause.contentDescription = getString(if (state.paused) R.string.resume_description else R.string.pause_description)
            pause.leading(if (state.paused) Symbol.Play else Symbol.Pause, 26, Color.WHITE)
        }
        val value = state.card(this, clock())
        camera.show(state, value)
        frameLabel.isVisible = value.finding?.box != null
        if (status.text.toString() != value.text || status.tag != value.tone) {
            val tone = value.tone
            status.tag = tone
            status.accessibilityLiveRegion = if (tone == WalkTone.CRITICAL)
                View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE else View.ACCESSIBILITY_LIVE_REGION_POLITE
            status.background = status.surface(tone.fill, tone.fill)
            status.setTextColor(tone.ink)
            status.leading(tone.icon, 36, tone.ink)
            status.text = value.text
        }
        val detail = listOf(info, state.audio.takeIf { !state.audioReady }.orEmpty())
            .filter { it.isNotBlank() }.joinToString("\n")
        walkInfo.isVisible = detail.isNotBlank()
        if (walkInfo.text.toString() != detail) walkInfo.text = detail
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (confirmationBack.isEnabled) outState.putString("candidate", candidate.text.toString())
        outState.putBoolean("preview", previewBack.isEnabled)
        outState.putBoolean("freeWalk", freeWalk)
        outState.putString("target", target.text.toString())
        outState.putString("origin", origin)
        outState.putBoolean("transit", transit)
    }
    private companion object {
        const val TARGET_LIMIT = 180
        var lastTarget = ""
        var lastOrigin = ""
    }
}

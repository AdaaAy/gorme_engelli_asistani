package tr.cevre

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.RecognizerIntent
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import android.widget.Button
import android.widget.EditText
import androidx.core.view.descendants
import androidx.core.view.doOnPreDraw
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JourneyScreenTest {
    @Test fun offlineCandidateRunsRoutedAndFreeWalkThroughCameraService() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("offlineCandidate") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
        assertNull("Use an offline test emulator", connectivity.activeNetwork)
        val key = CloudKey(context)
        assertTrue("Use an emulator without a configured key", key.read().isEmpty())
        val monitor = instrumentation.addMonitor(IntentFilter(Intent.ACTION_VIEW).apply {
            addDataScheme("https")
        }, null, true)
        fun awaitState(label: String, condition: (JourneyState) -> Boolean) {
            val deadline = android.os.SystemClock.elapsedRealtime() + 15_000
            while (!condition(JourneyService.state.value) && android.os.SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(100)
            }
            assertTrue(label, condition(JourneyService.state.value))
        }
        try {
            key.save("offline-test-placeholder")
            ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
                for (free in listOf(false, true)) {
                    scenario.onActivity { activity ->
                        val field = activity.findViewById<ViewGroup>(android.R.id.content).descendants
                            .filterIsInstance<EditText>().single()
                        field.setText(if (free) "" else "Konak")
                        if (free) activity.click(R.string.free_walk)
                        else {
                            activity.click(R.string.preview)
                            activity.click(R.string.start_trip)
                        }
                    }
                    awaitState("Camera ready. Free walk = $free") { it.active && it.ready && it.freeWalk == free }
                    if (!free && monitor.hits == 0) {
                        scenario.onActivity { if (monitor.hits == 0) it.click(R.string.walk_map) }
                    }
                    awaitState("Offline warning") { it.delayNotice == context.getString(R.string.walk_connection) }
                    assertEquals(1, monitor.hits)
                    scenario.onActivity { it.click(R.string.walk_pause) }
                    awaitState("Analysis paused") { it.paused && it.visual == null && it.frame == null }
                    scenario.onActivity { it.click(R.string.walk_resume) }
                    awaitState("Analysis resumed") { it.active && it.ready && !it.paused && it.frame != null }
                    scenario.onActivity { it.click(R.string.walk_finish) }
                    awaitState("Trip finished") { !it.active && it.message == context.getString(R.string.trip_finished) }
                }
            }
        } finally {
            context.stopService(Intent(context, JourneyService::class.java))
            instrumentation.removeMonitor(monitor)
            key.save("")
        }
    }

    @Test fun settingsAndHistoryKeepTechnicalToolsSeparate() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val context = instrumentation.targetContext
        fun node(id: Int): AccessibilityNodeInfo? {
            automation.waitForIdle(250, 5000)
            val name = context.getString(id)
            return requireNotNull(automation.rootInActiveWindow).findAccessibilityNodeInfosByText(name)
                .firstOrNull { it.text?.toString() == name }
        }
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val views = activity.findViewById<ViewGroup>(android.R.id.content).descendants
                views.single { it.contentDescription == context.getString(R.string.options) }.performClick()
            }
            assertNotNull("Başlangıç konumu. Pencere: ${automation.rootInActiveWindow?.packageName}", node(R.string.change_origin))
            assertNull(node(R.string.cloud_key_title))
            assertNull(node(R.string.reports))
            val developer = requireNotNull(node(R.string.developer_settings))
            val bounds = android.graphics.Rect()
            developer.getBoundsInScreen(bounds)
            val minimum = (48 * context.resources.displayMetrics.density).toInt()
            assertTrue(bounds.height() >= minimum && developer.isClickable)
            assertTrue(developer.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            assertNotNull(node(R.string.model))
            assertTrue(requireNotNull(node(R.string.cloud_key_title)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            assertNotNull(node(R.string.cloud_key_title))
            automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            instrumentation.waitForIdleSync()
            val title = context.getString(R.string.journey_history)
            automation.executeAndWaitForEvent({
                scenario.onActivity { it.click(R.string.history) }
            }, { event ->
                event.eventType == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                    event.text.any { it.toString() == title }
            }, 5000)
            assertNotNull(node(R.string.journey_history))
            assertNull(node(R.string.reports))
            assertNull(node(R.string.technical_summary))
        }
    }

    @Test fun directionsRespectPreviewModeAndOneTimeHandoff() {
        val ready = JourneyState(active = true, ready = true, audioReady = true)
        assertTrue(ready.shouldOpenMaps(true))
        assertFalse(ready.shouldOpenMaps(false))
        for (state in listOf(ready.copy(freeWalk = true), ready.copy(paused = true),
            ready.copy(audioReady = false), ready.copy(ready = false), ready.copy(mapsOpened = true))) {
            assertFalse(state.shouldOpenMaps(true))
        }
        val name = "İzmir & Çevresi #1"
        val walk = directionsUri(name, "", false, true)
        assertEquals(name, walk.getQueryParameter("destination"))
        assertEquals("navigate", walk.getQueryParameter("dir_action"))
        assertEquals("walking", walk.getQueryParameter("travelmode"))
        assertNull(directionsUri(name, "", false, false).getQueryParameter("dir_action"))
        val transit = directionsUri(name, "", true, true)
        assertEquals("transit", transit.getQueryParameter("travelmode"))
        assertNull(transit.getQueryParameter("dir_action"))
        val from = directionsUri(name, "Üçyol", false, true)
        assertNull(from.getQueryParameter("dir_action"))
        assertEquals("Üçyol", from.getQueryParameter("origin"))
    }

    @Test fun mapButtonReturnsWithoutResendingDirections() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val manager = instrumentation.targetContext.packageManager
        org.junit.Assume.assumeNotNull(manager.getLaunchIntentForPackage(MAPS_PACKAGE))
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            val route = instrumentation.addMonitor(IntentFilter(Intent.ACTION_VIEW).apply {
                addDataScheme("https")
            }, null, true)
            val resume = instrumentation.addMonitor(IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }, null, true)
            try {
                scenario.onActivity {
                    it.findViewById<ViewGroup>(android.R.id.content).descendants
                        .filterIsInstance<EditText>().single().setText("Konak")
                    JourneyService.state.value = JourneyState(active = true, ready = true)
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { it.click(R.string.walk_map) }
                assertEquals(1, route.hits)
                assertTrue(JourneyService.state.value.mapsOpened)
                scenario.onActivity { it.click(R.string.walk_map) }
                assertEquals(1, resume.hits)
                assertEquals(1, route.hits)
            } finally {
                instrumentation.removeMonitor(route)
                instrumentation.removeMonitor(resume)
                JourneyService.state.value = JourneyState()
            }
        }
    }

    @Test fun transientFocusLossWaitsUntilOtherSpeechReleasesFocus() {
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            val manager = InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(AudioManager::class.java)
            val lost = CountDownLatch(1)
            val gained = CountDownLatch(1)
            val focus = JourneyFocus(manager, { lost.countDown() }, { gained.countDown() })
            val navigation = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setOnAudioFocusChangeListener { }.build()
            try {
                scenario.onActivity { assertTrue(focus.acquire()) }
                assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, manager.requestAudioFocus(navigation))
                assertTrue("Geçici odak kaybı", lost.await(4, TimeUnit.SECONDS))
                scenario.onActivity {
                    assertTrue(focus.waiting)
                    assertFalse(focus.acquire())
                }
                manager.abandonAudioFocusRequest(navigation)
                assertTrue("Odak geri geldi", gained.await(4, TimeUnit.SECONDS))
                scenario.onActivity { assertTrue(focus.acquire()) }
            } finally {
                manager.abandonAudioFocusRequest(navigation)
                scenario.onActivity { focus.release() }
            }
        }
    }

    @Test fun walkingControlsAndAlertsAreExposedToScreenReaders() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val context = instrumentation.targetContext
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            val bitmap = android.graphics.Bitmap.createBitmap(240, 320, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.DKGRAY)
            fun verify(impact: String?, paused: Boolean, expected: String) {
                scenario.onActivity {
                    it.findViewById<ViewGroup>(android.R.id.content).descendants
                        .filterIsInstance<EditText>().single().setText("Ulukent İstasyonu")
                    val frame = WalkFrame(clock(), bitmap, null)
                    val visual = impact?.let {
                        val obstacle = Finding("Direk", Relation.path, false, Box(250, 420, 880, 580),
                            spatial = SpatialRole(Priority.P1, "orta", "Önünde bir direk var.", 1, impact = it))
                        WalkVisual(WalkStamp.read(frame, 0), frame, Scene(true, "", listOf(obstacle)))
                    }
                    JourneyService.state.value = JourneyState(active = true, ready = true, paused = paused, mapsOpened = paused,
                        frame = if (paused) null else frame, visual = visual)
                }
                automation.waitForIdle(250, 5000)
                val root = requireNotNull(automation.rootInActiveWindow)
                val card = root.findAccessibilityNodeInfosByText(expected).single { it.text.toString() == expected }
                assertEquals(if (impact == "full") android.view.View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
                    else android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE, card.liveRegion)
                val action = if (paused) R.string.resume_description else R.string.pause_description
                for (id in listOf(action, if (paused) R.string.maps else R.string.open_maps, R.string.finish_trip)) {
                    val name = context.getString(id)
                    assertTrue(name, root.findAccessibilityNodeInfosByText(name).any {
                        it.isClickable && it.contentDescription == name
                    })
                }
            }
            try {
                verify(null, false, context.getString(R.string.analysis_pending))
                verify("partial", false, "Önünde bir direk var.")
                verify("full", false, context.getString(R.string.walk_blocked, "Direk"))
                verify(null, true, context.getString(R.string.walk_paused))
            } finally {
                JourneyService.state.value = JourneyState()
            }
        }
    }

    @Test fun primaryActionTracksDestinationInAccessibilityTree() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val automation = instrumentation.uiAutomation
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            fun verify(destination: String, title: Int, action: Int) {
                scenario.onActivity {
                    it.findViewById<ViewGroup>(android.R.id.content).descendants
                        .filterIsInstance<EditText>().single().setText(destination)
                }
                automation.waitForIdle(200, 5000)
                val root = requireNotNull(automation.rootInActiveWindow)
                val name = context.getString(title)
                val button = root.findAccessibilityNodeInfosByText(name).single { it.text == name }
                assertEquals(Button::class.java.name, button.className.toString())
                assertTrue(button.isClickable && button.isEnabled && button.isVisibleToUser)
                assertEquals(context.getString(action), button.actionList.single {
                    it.id == AccessibilityNodeInfo.ACTION_CLICK
                }.label.toString())
                assertEquals(context.getString(R.string.destination_question), button.traversalAfter.text.toString())
                val field = button.traversalBefore
                assertTrue(field.isEditable)
                val label = root.findAccessibilityNodeInfosByText(context.getString(R.string.write_target)).single()
                assertEquals(field, label.labelFor)
            }
            verify("", R.string.speak_target, R.string.action_speak_target)
            verify("Ulukent", R.string.preview, R.string.action_preview)
            verify("   ", R.string.speak_target, R.string.action_speak_target)
        }
    }

    private fun JourneyActivity.click(title: Int) {
        findViewById<ViewGroup>(android.R.id.content).descendants.filterIsInstance<Button>()
            .single { it.isShown && it.text == getString(title) }.performClick()
    }

    private fun recognize(scenario: ActivityScenario<JourneyActivity>, action: Int, result: String?) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val reply = if (result == null) Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            else Instrumentation.ActivityResult(Activity.RESULT_OK,
                Intent().putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, arrayListOf(result)))
        val monitor = instrumentation.addMonitor(IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), reply, true)
        try {
            scenario.onActivity { it.click(action) }
            instrumentation.waitForIdleSync()
            assertEquals(1, monitor.hits)
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test fun voiceReviewSupportsRetryCancelAndTyping() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val context = instrumentation.targetContext
        fun JourneyActivity.field() = findViewById<ViewGroup>(android.R.id.content).descendants
            .filterIsInstance<EditText>().single()
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            scenario.onActivity { it.field().setText("") }
            recognize(scenario, R.string.speak_target, "Konak")
            scenario.onActivity {
                assertTrue(it.field().text.isEmpty())
                assertTrue(it.visible(R.string.confirm_target))
                assertTrue(it.visible(R.string.repeat_target))
                assertTrue(it.visible(R.string.cancel_target))
            }
            recognize(scenario, R.string.repeat_target, "  Alsancak Garı  ")
            scenario.recreate()
            automation.waitForIdle(200, 5000)
            val root = requireNotNull(automation.rootInActiveWindow)
            val name = context.getString(R.string.voice_review, "Alsancak Garı")
            assertTrue(root.findAccessibilityNodeInfosByText("Alsancak Garı").any {
                it.text == "Alsancak Garı" && it.parent.paneTitle == name
            })
            scenario.onActivity {
                it.click(R.string.confirm_target)
                assertEquals("Alsancak Garı", it.field().text.toString())
                assertTrue(it.visible(R.string.preview))
                assertFalse(it.visible(R.string.start_trip))
                it.field().setText("")
            }
            for (back in listOf(false, true)) {
                recognize(scenario, R.string.speak_target, "Konak")
                scenario.onActivity {
                    if (back) it.onBackPressedDispatcher.onBackPressed() else it.click(R.string.cancel_target)
                    assertTrue(it.visible(R.string.speak_target))
                    assertTrue(it.field().text.isEmpty())
                }
            }
            for (failure in listOf("  ", "a".repeat(181), null)) {
                recognize(scenario, R.string.speak_target, failure)
                scenario.onActivity {
                    assertTrue(it.visible(R.string.speak_target))
                    assertTrue(it.field().isShown && it.field().text.isEmpty())
                }
            }
            scenario.onActivity {
                it.field().setText("Üçyol")
                assertTrue(it.visible(R.string.preview))
                assertFalse(JourneyService.state.value.active)
            }
        }
    }

    @Test fun freeWalkOnlyNeedsCameraEvenBeforeFirstRoute() {
        val camera = android.Manifest.permission.CAMERA
        for (asked in listOf(false, true)) {
            assertEquals(listOf(camera), journeyPermissions(true, asked) { false })
            assertTrue(journeyPermissions(true, asked) { it == camera }.isEmpty())
        }
        val route = journeyPermissions(false, false) { it == camera }
        assertTrue(android.Manifest.permission.ACCESS_FINE_LOCATION in route)
        assertTrue(android.Manifest.permission.ACCESS_COARSE_LOCATION in route)
    }

    @Test fun freeWalkIsAccessibleWithoutDestination() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val context = instrumentation.targetContext
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            instrumentation.waitForIdleSync()
            scenario.onActivity { activity ->
                val views = activity.findViewById<ViewGroup>(android.R.id.content).descendants
                views.filterIsInstance<EditText>().single().setText("")
                val button = views.filterIsInstance<Button>().single { it.text == context.getString(R.string.free_walk) }
                button.requestRectangleOnScreen(android.graphics.Rect(0, 0, button.width, button.height), true)
            }
            automation.waitForIdle(200, 5000)
            val name = context.getString(R.string.free_walk)
            val node = requireNotNull(automation.rootInActiveWindow).findAccessibilityNodeInfosByText(name).single()
            assertTrue(node.isVisibleToUser && node.isEnabled && node.isClickable)
            assertEquals(context.getString(R.string.action_free_walk),
                node.actionList.single { it.id == AccessibilityNodeInfo.ACTION_CLICK }.label.toString())
        }
    }

    @Test fun journeyControlsFollowServiceStateWithoutStartingCamera() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            fun checkState(state: JourneyState, check: JourneyActivity.() -> Unit) {
                scenario.onActivity { JourneyService.state.value = state }
                instrumentation.waitForIdleSync()
                scenario.onActivity { it.check() }
            }
            val ready = JourneyState(active = true, ready = true, message = "Kamera açık.")
            try {
                checkState(JourneyState()) {
                    assertTrue(visible(R.string.speak_target))
                    val field = findViewById<ViewGroup>(android.R.id.content)
                        .descendants.filterIsInstance<EditText>().single()
                    field.setText("Ulukent")
                    assertTrue(visible(R.string.preview))
                }
                checkState(ready.copy(ready = false)) {
                    assertTrue(visible(R.string.walk_finish))
                    assertFalse(visible(R.string.walk_pause))
                }
                checkState(ready) {
                    assertFalse(visible(R.string.preview))
                    assertTrue(visible(R.string.walk_pause))
                    assertTrue(visible(R.string.mark))
                }
                checkState(ready.copy(freeWalk = true, audioReady = true)) {
                    assertFalse(visible(R.string.walk_map))
                    assertTrue(visible(R.string.walk_pause))
                    val labels = findViewById<ViewGroup>(android.R.id.content).descendants
                        .filterIsInstance<TextView>().filter { it.isShown }.map { it.text.toString() }
                    assertTrue(getString(R.string.free_walk) in labels)
                    assertFalse("Ulukent" in labels)
                }
                checkState(ready.copy(paused = true)) {
                    assertTrue(visible(R.string.walk_map))
                    assertTrue(visible(R.string.walk_resume))
                    assertTrue(visible(R.string.walk_finish))
                    assertFalse(visible(R.string.mark))
                }
                checkState(JourneyState(message = instrumentation.targetContext.getString(R.string.trip_finished))) {
                    assertTrue(findViewById<ViewGroup>(android.R.id.content).descendants
                        .filterIsInstance<TextView>().any { it.isShown && it.text == getString(R.string.trip_finished) })
                    assertTrue(visible(R.string.preview))
                    assertFalse(visible(R.string.walk_finish))
                }
            } finally {
                JourneyService.state.value = JourneyState()
            }
        }
    }

    @Test fun analysisCommandsAreIdempotentAndDiscardPreviousResults() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val frame = WalkFrame(10000L, android.graphics.Bitmap.createBitmap(32, 32,
            android.graphics.Bitmap.Config.ARGB_8888), null)
        val visual = WalkVisual(WalkStamp.read(frame, 0), frame, Scene(true, "", emptyList()))
        val idle = JourneyState()
        assertSame(idle, idle.changeAnalysis(JourneyService.RESUME))
        for (free in listOf(true, false)) {
            val ready = JourneyState(active = true, ready = true, frame = frame, visual = visual,
                freeWalk = free, cameraWarning = "Karanlık", delayNotice = "Gecikme")
            val paused = ready.changeAnalysis(JourneyService.PAUSE)
            assertTrue(paused.paused)
            assertSame(paused, paused.changeAnalysis(JourneyService.PAUSE))
            assertNull(paused.visual)
            assertNull(paused.frame)
            assertEquals(WalkTone.PAUSED, paused.card(context, frame.at).tone)
            val resumed = paused.changeAnalysis(JourneyService.RESUME)
            assertEquals(free, resumed.freeWalk)
            assertFalse(resumed.paused)
            assertSame(resumed, resumed.changeAnalysis(JourneyService.RESUME))
            assertEquals(context.getString(R.string.walk_wait), resumed.card(context, frame.at).text)
            assertEquals(context.getString(R.string.analysis_pending),
                resumed.copy(frame = frame).card(context, frame.at).text)
        }
    }

    @Test fun errorsReplaceFindingsAndAnnounceCameraLossImmediately() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val context = instrumentation.targetContext
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            val active = JourneyState(active = true, ready = true)
            try {
                for (id in listOf(R.string.walk_connection, R.string.walk_quota, R.string.walk_interrupted)) {
                    val message = context.getString(id)
                    val lost = id == R.string.walk_interrupted
                    scenario.onActivity { activity ->
                        JourneyService.state.value = active.copy(cameraLost = lost,
                            delayNotice = if (lost) context.getString(R.string.walk_quota) else message)
                        activity.window.decorView.doOnPreDraw {
                            activity.findViewById<ViewGroup>(android.R.id.content).descendants
                                .filterIsInstance<TextView>().firstOrNull { it.isShown && it.text == message }
                                ?.let { it.requestRectangleOnScreen(android.graphics.Rect(0, 0, it.width, it.height), true) }
                        }
                    }
                    automation.waitForIdle(250, 5000)
                    val root = requireNotNull(automation.rootInActiveWindow)
                    val card = root.findAccessibilityNodeInfosByText(message).single { it.text == message }
                    assertEquals(if (lost) android.view.View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE
                        else android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE, card.liveRegion)
                }
            } finally {
                JourneyService.state.value = JourneyState()
            }
        }
    }

    @Test fun warningRequiresFreshEvidenceAndPausingHidesIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val at = 10000L
        val bitmap = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
        val frame = WalkFrame(at, bitmap, null)
        val base = WalkStamp.read(frame, 0)
        val state = JourneyState(active = true, ready = true, frame = frame)
        val box = Box(130, 200, 900, 650)
        fun obstacle(impact: String, uncertain: Boolean = false): JourneyState {
            val role = SpatialRole(Priority.P1, "orta", "Ortada bir direk var.", 1, impact = impact)
            val item = Finding("Direk", Relation.path, uncertain, box, spatial = role)
            return state.copy(visual = WalkVisual(base, frame, Scene(true, "", listOf(item))))
        }
        assertEquals(WalkTone.WAITING, state.card(context, at).tone)
        val clear = WalkVisual(base, frame, Scene(true, "", emptyList()))
        assertEquals(WalkTone.ACTIVE, state.copy(visual = clear).card(context, at).tone)
        assertEquals(WalkTone.WARNING, obstacle("partial").card(context, at).tone)
        assertEquals(WalkTone.WARNING, obstacle("full", true).card(context, at).tone)
        val blocked = obstacle("full")
        assertEquals(WalkTone.CRITICAL, blocked.card(context, at).tone)
        assertEquals(box, blocked.card(context, at).finding?.box)
        assertNull(blocked.card(context, at + 1401).finding)
        assertNull(blocked.copy(frame = frame.copy(at = at + 8000)).card(context, at + 8000).finding)
        assertEquals(WalkTone.PAUSED, blocked.copy(paused = true).card(context, at).tone)
        assertNull(blocked.copy(cameraLost = true).card(context, at).finding)
        assertNull(blocked.copy(cameraWarning = "Karanlık").card(context, at).finding)
        assertNull(blocked.copy(delayNotice = "Gecikme").card(context, at).finding)
    }

    @Test fun textAndTouchTargetsFitAtCurrentDisplayScale() {
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            fun verify(change: JourneyActivity.() -> Unit) {
                val drawn = CountDownLatch(1)
                scenario.onActivity {
                    it.change()
                    it.window.decorView.doOnPreDraw { drawn.countDown() }
                    it.window.decorView.invalidate()
                }
                assertTrue(drawn.await(5, TimeUnit.SECONDS))
                scenario.onActivity { activity ->
                    val root = activity.findViewById<ViewGroup>(android.R.id.content)
                    val minimum = (48 * activity.resources.displayMetrics.density + .5f).toInt()
                    val views = root.descendants.filter { it.isShown }.toList()
                    assertTrue(views.any { it is Button })
                    for (view in views) {
                        if (view.isClickable) {
                            assertTrue("48 dp: $view", view.height >= minimum && view.width >= minimum)
                        }
                        if (view !is TextView || view.text.isEmpty()) continue
                        val layout = requireNotNull(view.layout)
                        val available = view.height - view.compoundPaddingTop - view.compoundPaddingBottom
                        assertTrue("Dikey: ${view.text}", layout.height <= available)
                        for (line in 0 until layout.lineCount) {
                            assertEquals(view.text.toString(), 0, layout.getEllipsisCount(line))
                            assertTrue("Yatay: ${view.text}", layout.getLineMax(line) <= layout.width + 1)
                        }
                    }
                }
            }
            try {
                verify { }
                recognize(scenario, R.string.speak_target, "Ulukent İstasyonu ".repeat(10))
                verify { assertTrue(visible(R.string.confirm_target)) }
                verify { click(R.string.cancel_target) }
                verify {
                    findViewById<ViewGroup>(android.R.id.content).descendants
                        .filterIsInstance<EditText>().single().setText("Ulukent İstasyonu ".repeat(10))
                }
                verify {
                    findViewById<ViewGroup>(android.R.id.content).descendants.filterIsInstance<Button>()
                        .single { it.text == getString(R.string.preview) }.performClick()
                    assertTrue(visible(R.string.start_trip))
                    assertFalse(JourneyService.state.value.active)
                }
                verify {
                    onBackPressedDispatcher.onBackPressed()
                    assertTrue(visible(R.string.preview))
                }
                verify {
                    JourneyService.state.value = JourneyState(active = true, ready = true,
                        message = "Kamera açık.", audio = "Türkçe ses ayarlarını kontrol edin.")
                }
                for (impact in listOf("partial", "full")) verify {
                    val frame = WalkFrame(clock(), android.graphics.Bitmap.createBitmap(64, 96,
                        android.graphics.Bitmap.Config.ARGB_8888), null)
                    val item = Finding("Direk", Relation.path, false, Box(100, 220, 860, 700),
                        spatial = SpatialRole(Priority.P1, "orta", "Önünde bir direk var.", 1, impact = impact))
                    JourneyService.state.value = JourneyService.state.value.copy(frame = frame,
                        visual = WalkVisual(WalkStamp.read(frame, 0), frame, Scene(true, "", listOf(item))))
                }
                for (id in listOf(R.string.walk_connection, R.string.walk_quota, R.string.walk_delay,
                    R.string.camera_dark, R.string.camera_open_error, R.string.camera_timeout)) verify {
                    JourneyService.state.value = JourneyState(active = true, ready = true, delayNotice = getString(id))
                }
                verify { JourneyService.state.value = JourneyState(active = true, ready = true, cameraLost = true) }
                verify { JourneyService.state.value = JourneyService.state.value.copy(paused = true) }
            } finally {
                JourneyService.state.value = JourneyState()
            }
        }
    }

    private fun JourneyActivity.visible(title: Int) =
        findViewById<ViewGroup>(android.R.id.content).descendants
            .filterIsInstance<Button>().any { it.isShown && it.text.toString() == getString(title) }
}

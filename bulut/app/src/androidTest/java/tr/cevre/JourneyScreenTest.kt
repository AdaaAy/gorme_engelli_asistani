package tr.cevre

import android.view.ViewGroup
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
                    assertTrue(visible(R.string.start_trip))
                }
                checkState(ready.copy(ready = false)) {
                    assertTrue(visible(R.string.finish_trip))
                    assertFalse(visible(R.string.pause_description))
                }
                checkState(ready) {
                    assertFalse(visible(R.string.start_trip))
                    assertTrue(visible(R.string.pause_description))
                    assertTrue(visible(R.string.mark))
                }
                checkState(ready.copy(paused = true)) {
                    assertTrue(visible(R.string.resume_description))
                    assertTrue(visible(R.string.finish_trip))
                    assertFalse(visible(R.string.mark))
                }
                checkState(JourneyState()) {
                    assertTrue(visible(R.string.start_trip))
                    assertFalse(visible(R.string.finish_trip))
                }
            } finally {
                JourneyService.state.value = JourneyState()
            }
        }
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
                verify {
                    findViewById<ViewGroup>(android.R.id.content).descendants
                        .filterIsInstance<EditText>().single().setText("Ulukent İstasyonu ".repeat(10))
                }
                verify {
                    JourneyService.state.value = JourneyState(active = true, ready = true,
                        message = "Kamera açık.", audio = "Türkçe ses ayarlarını kontrol edin.")
                }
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

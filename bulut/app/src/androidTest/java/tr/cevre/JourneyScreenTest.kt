package tr.cevre

import android.widget.Button
import android.widget.EditText
import androidx.core.view.descendants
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
                    val field = findViewById<android.view.ViewGroup>(android.R.id.content)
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

    private fun JourneyActivity.visible(title: Int) =
        findViewById<android.view.ViewGroup>(android.R.id.content).descendants
            .filterIsInstance<Button>().any { it.isShown && it.text.toString() == getString(title) }
}

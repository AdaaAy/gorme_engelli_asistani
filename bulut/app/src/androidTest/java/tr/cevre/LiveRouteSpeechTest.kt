package tr.cevre

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LiveRouteSpeechTest {
    @Test fun realRouteStepIsSpokenWithSimulatedPosition() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveRoute") == "true")
        assumeTrue(BuildConfig.ROUTES_API_KEY.isNotBlank())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val route = runBlocking {
            RoutesClient(context).compute("Konak Meydanı İzmir", null, "Alsancak Garı İzmir", false)
        }
        val step = route.steps.first { it.instruction.isNotBlank() && distance(it.points.first(), it.points.last()) > 20 }
        val progress = RouteProgress(route.copy(steps = listOf(step)))
        val position = step.points.first()
        assertEquals("", progress.update(position, 1).instruction)
        val result = progress.update(position, 2)
        assertEquals(R.string.route_active, result.status)
        assertEquals(step.instruction, result.instruction)

        val delivered = CountDownLatch(1)
        val field = FieldLog(context, "route_test", 0, false, source = "route_test")
        ActivityScenario.launch(JourneyActivity::class.java).use { scenario ->
            lateinit var speaker: JourneyAudio
            scenario.onActivity { speaker = JourneyAudio(it, field, { _, _, _ -> null }, {}) }
            try {
                var ready = false
                val deadline = SystemClock.elapsedRealtime() + 15000
                while (!ready && SystemClock.elapsedRealtime() < deadline) {
                    scenario.onActivity { ready = speaker.ready }
                    if (!ready) SystemClock.sleep(200)
                }
                assertTrue("Turkish voice must be ready", ready)
                scenario.onActivity {
                    assertTrue(speaker.navigation("Deneme rota anonsu. ${result.instruction}", { true }) {
                        delivered.countDown()
                    })
                }
                assertTrue("The route utterance must complete", delivered.await(20, TimeUnit.SECONDS))
            } finally {
                scenario.onActivity { speaker.close() }
                field.finish("Rota sesi denemesi")
            }
        }
    }
}

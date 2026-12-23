package dev.adim.lab.objects

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.adim.core.objects.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectOverlayTest {
    @get:Rule val ui = createAndroidComposeRule<ObjectDetectionActivity>()
    private val frame = ObjectFrame(1, 100, 640, 320)
    private val result = ObjectResult(frame, 200, "test", 50,
        listOf(DetectedObject(ObjectLabel.PERSON, .8f, ObjectBox(.1f, .2f, .4f, .9f))))

    @Test fun overlayReportsObjectsToTalkBack() {
        show(frame)
        ui.onNodeWithContentDescription("Fotoğraf üzerinde 1 nesne kutusu. Nesneler aşağıdaki listede okunabilir.").assertExists()
    }

    @Test fun anotherFramesBoxesAreNotDisplayed() {
        show(frame.copy(id = 2))
        ui.onNodeWithContentDescription("Fotoğraf üzerinde 0 nesne kutusu. Nesneler aşağıdaki listede okunabilir.").assertExists()
    }

    private fun show(key: ObjectFrame) = ui.runOnUiThread {
        ui.activity.setContent {
            MaterialTheme { Box { ObjectOverlay(key, result, Modifier.size(300.dp)) } }
        }
    }
}

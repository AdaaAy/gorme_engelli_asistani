package tr.cevre

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JourneyInputDeviceTest {
    @Test fun twoPanelsKeepTheirOrder() {
        val a = Bitmap.createBitmap(180, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val b = Bitmap.createBitmap(180, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        Canvas(b).drawRect(30f, 50f, 140f, 200f, Paint().apply { color = Color.YELLOW })
        val first = WalkFrame(1000, a, null)
        val last = WalkFrame(1800, b, null)
        fun image(bytes: ByteArray) = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        val rgb = image(walkPacket(first, last))
        assertEquals(364, rgb.width)
        assertTrue(Color.red(rgb.getPixel(20,20)) > 220)
        assertTrue(Color.blue(rgb.getPixel(205,20)) > 220)
        val frames = WalkFrames()
        frames.add(first); frames.add(last)
        assertNotNull(frames.pair(2200))
        assertNull(frames.pair(4000))
        frames.clear(); assertNull(frames.pair(2200))
    }
}

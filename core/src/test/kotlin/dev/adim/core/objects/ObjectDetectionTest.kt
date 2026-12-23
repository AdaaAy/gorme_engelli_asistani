package dev.adim.core.objects

import kotlin.test.*

class ObjectDetectionTest {
    private fun row(l: Float = 160f, t: Float = 0f, r: Float = 480f, b: Float = 640f,
                    score: Float = .9f, label: Float = 2f) = floatArrayOf(l, t, r, b, score, label)

    @Test fun portraitPaddingIsRemovedBeforeNormalizing() {
        val box = decodeObjects(arrayOf(row()), ObjectLetterbox(320, 640, 640)).single().box
        assertEquals(ObjectBox(0f, 0f, 1f, 1f), box)
    }

    @Test fun landscapeAndPaddingOnlyBoxes() {
        val rows = arrayOf(row(0f, 160f, 640f, 480f), row(0f, 0f, 640f, 100f))
        val result = decodeObjects(rows, ObjectLetterbox(640, 320, 640))
        assertEquals(1, result.size)
        assertEquals(ObjectBox(0f, 0f, 1f, 1f), result.single().box)
    }

    @Test fun invalidRowsCannotBecomeObjects() {
        val bad = arrayOf(row(score = Float.NaN), row(score = 1.1f), row(score = .1f),
            row(label = 6f), row(label = -1f), row(label = 1.5f), row(l = Float.POSITIVE_INFINITY),
            row(l = 500f, r = 400f), row(t = 100f, b = 100f))
        assertTrue(decodeObjects(bad, ObjectLetterbox(640, 640, 640)).isEmpty())
        assertFailsWith<IllegalArgumentException> {
            decodeObjects(arrayOf(FloatArray(10)), ObjectLetterbox(640, 640, 640))
        }
    }

    @Test fun sixLabelsKeepTheirExportOrder() {
        val found = decodeObjects(Array(6) { row(label = it.toFloat()) }, ObjectLetterbox(640, 640, 640))
        assertEquals(ObjectLabel.entries.toList(), found.map { it.label })
    }

    @Test fun resultCannotBeReusedForAnotherOrOldFrame() {
        val frame = ObjectFrame(1, 1_000, 640, 320)
        val result = ObjectResult(frame, 1_100, "model-sha", 50, emptyList())
        assertTrue(result.isCurrentFor(frame, 1_200, 300))
        assertFalse(result.isCurrentFor(frame.copy(id = 2), 1_200, 300))
        assertFalse(result.isCurrentFor(frame.copy(width = 320), 1_200, 300))
        assertFalse(result.isCurrentFor(frame, 1_301, 300))
        assertFalse(result.isCurrentFor(frame, 1_050, 300))
        assertFalse(result.isCurrentFor(frame, 1_200, -1))
    }

    @Test fun overlayUsesActualImageAreaInBothOrientations() {
        val frame = ObjectFrame(1, 1, 640, 320)
        assertEquals(ObjectViewport(0f, 75f, 300f, 150f), ObjectViewport.fit(frame, 300f, 300f))
        assertEquals(ObjectViewport(75f, 0f, 150f, 300f),
            ObjectViewport.fit(frame.copy(width = 320, height = 640), 300f, 300f))
    }
}

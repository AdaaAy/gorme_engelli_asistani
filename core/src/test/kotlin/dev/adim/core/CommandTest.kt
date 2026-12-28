package dev.adim.core

import kotlin.test.*

class CommandTest {
    @Test fun aButtonIsNamedByItsLabelOrAPartOfIt() {
        assertEquals(3,matches("Duraktayım","Duraktayım"))
        assertEquals(2,matches("hemen yazıyı oku","Yazıyı oku"))
        assertEquals(1,matches("oku","Yazıyı oku"))
        assertEquals(1,matches("bitir","Takibi bitir"))
        assertEquals(0,matches("bitirme","Bitir"))
        assertEquals(0,matches("","Bitir"))
    }

    @Test fun aStopWordCountsOverTheReadingUnlessTheTextHoldsIt() {
        assertTrue(saidOver("bugün hava güzel dur","dur","Bugün hava güzel."))
        assertFalse(saidOver("sonraki durak","dur","Sonraki durak."))
        assertFalse(saidOver("lütfen dur","dur","Lütfen dur."))
        assertFalse(saidOver("yazı okumayı durdur","yazı okumayı durdur",""))
    }
}

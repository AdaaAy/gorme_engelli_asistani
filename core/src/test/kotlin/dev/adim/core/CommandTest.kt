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
}

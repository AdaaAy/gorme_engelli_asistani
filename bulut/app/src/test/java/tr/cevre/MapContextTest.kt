package tr.cevre

import org.junit.Assert.*
import org.junit.Test

class MapContextTest {
    @Test fun onlyAnUnambiguousStepCanBeSentToTheModel() {
        val result = MapStep.parse(listOf("100 m sonra SAĞA DÖNÜN", "Örnek Cad. 34, Daire 2", "Sağa dönün"))
        assertEquals("sağa dönüş", result?.label)
        assertEquals(MapStep.LEFT, MapStep.parse(listOf("Sola dönüş")))
        assertEquals(MapStep.LEFT, MapStep.parse(listOf("Turn left onto Private Road")))
        assertEquals(MapStep.STRAIGHT, MapStep.parse(listOf("Düz ilerleyin")))
        assertEquals(MapStep.WALK, MapStep.parse(listOf("Durağa kadar yürüyün")))
        assertEquals(MapStep.BOARD, MapStep.parse(listOf("25 numaralı otobüse binin")))
        assertEquals(MapStep.ALIGHT, MapStep.parse(listOf("Örnek durağında inin")))
    }

    @Test fun avoidUnrelatedOrAmbiguousCues() {
        assertFalse(isMapGuidance(false, "navigation"))
        assertFalse(isMapGuidance(true, "promo"))
        assertTrue(isMapGuidance(true, "navigation"))
        assertNull(MapStep.parse(listOf(null, "Osmanlı Caddesi 12", "Tahmini varış 15.25")))
        assertNull(MapStep.parse(listOf("Sağa dönmeyin")))
        assertNull(MapStep.parse(listOf("Sağa dönüş yasaktır")))
        assertNull(MapStep.parse(listOf("Don't turn left")))
        assertNull(MapStep.parse(listOf("Sola dönün", "Daha sonra sağa dönün")))
        assertNull(MapStep.parse(listOf("Sağa dönün", "Rota yeniden hesaplanıyor")))
        assertNull(MapStep.parse(listOf("Solağan Mahallesi")))
    }

    @Test fun oldOrRemovedUpdatesDoNotOutliveNavigation() {
        val window = MapStepWindow()
        window.update(1, 20_000, 16_000, MapStep.RIGHT)
        assertNull(window.current(20_000))
        window.update(1, 21_000, 3_000, MapStep.LEFT)
        window.update(1, 22_000, 5_000, MapStep.RIGHT)
        window.remove(2, 23_000)
        assertEquals(MapStep.LEFT, window.current(33_000))
        assertNull(window.current(33_001))
        window.update(1, 37_000, 0, MapStep.BOARD)
        window.remove(1, 37_001)
        window.update(1, 37_002, 3, MapStep.BOARD)
        assertNull(window.current(37_001))
        window.update(1, 38_000, 0, MapStep.WALK)
        window.update(1, 39_000, 0, null)
        assertNull(window.current(39_001))
    }

    @Test fun resetForASecondJourneyOrPermissionLossAlsoRejectsDelayedFirstJourneySignals() {
        val window = MapStepWindow()
        window.update(1, 10_000, 0, MapStep.LEFT)
        window.clear(11_000)
        window.update(1, 12_000, 1_500, MapStep.RIGHT)
        assertNull(window.current(12_000))
        window.update(1, 13_000, 0, MapStep.STRAIGHT)
        assertEquals(MapStep.STRAIGHT, window.current(13_000))
    }
}

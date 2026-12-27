package dev.adim.core

import kotlin.test.*

class AnswerTest {
    @Test fun onlyAPlainYesStarts() {
        for(s in listOf("evet","Evet.","evet başlat","başlasın")) assertEquals(true,answer(listOf(s)),s)
        for(s in listOf("hayır","başlatma","evet hayır")) assertEquals(false,answer(listOf(s)),s)
        for(s in listOf("evet ama bekle","ne dedin","")) assertNull(answer(listOf(s)),s)
        assertNull(answer(emptyList()))
        // Only the most likely reading counts.
        assertNull(answer(listOf("elma","evet")))
    }
}

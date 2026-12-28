package dev.adim.core

import kotlin.test.*

class AnswerTest {
    @Test fun aPlainNameOpensItsMode() {
        for(s in listOf("yürü","Yürü.","yürüyüş modu","yürümek istiyorum")) assertEquals(Choice.WALK,choice(listOf(s)),s)
        for(s in listOf("hedefe git","Hedef","hedefe gitmek istiyorum")) assertEquals(Choice.ROUTE,choice(listOf(s)),s)
        for(s in listOf("yazı oku","Yazı okuma modu","oku lütfen")) assertEquals(Choice.READ,choice(listOf(s)),s)
        for(s in listOf("hayır","yürümek istemiyorum","hiçbiri")) assertEquals(Choice.NONE,choice(listOf(s)),s)
        // "yürüme" may mean "do not walk".
        for(s in listOf("evet","yürüme","yürü deme","yazı oku yürü","ne dedin","")) assertNull(choice(listOf(s)),s)
        assertNull(choice(emptyList()))
        // Only the most likely reading counts.
        assertNull(choice(listOf("elma","yürü")))
    }
}

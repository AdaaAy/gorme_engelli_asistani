package dev.adim.core

import java.util.Locale

/** [NONE] is a clear no: nothing is opened and the question is not repeated. */
enum class Choice { WALK, ROUTE, READ, NONE }

/** What was answered to "Hangi modu kullanmak istersiniz?". Only the whole, plain name of a mode opens it; null is anything else. */
fun choice(heard:List<String>):Choice? {
    val said=heard.firstOrNull()?.lowercase(Locale.forLanguageTag("tr"))?.filter { it.isLetter() || it==' ' } ?: return null
    val words=said.split(' ').filter { it.isNotEmpty() }
    if(words.any { it in NO }) return Choice.NONE
    return NAMES[words.filterNot { it in POLITE }.joinToString(" ")]
}
private val NAMES=buildMap {
    for(s in listOf("yürü","yürüyüş","yürüyelim","yürümek")) put(s,Choice.WALK)
    for(s in listOf("hedefe git","hedef","hedefe gitmek","git")) put(s,Choice.ROUTE)
    for(s in listOf("yazı oku","yazı","oku","yazı okuma","yazı okumak")) put(s,Choice.READ)
}
private val POLITE=setOf("mod","modu","modunu","lütfen","istiyorum")
private val NO=setOf("hayır","başlatma","istemiyorum","yok","hiçbiri")

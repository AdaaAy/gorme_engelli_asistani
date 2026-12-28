package dev.adim.core

import java.util.Locale

/** What was answered to "Yürüyüş başlasın mı?". Only a whole, plain yes starts; null is anything else. */
fun answer(heard:List<String>):Boolean? {
    val said=heard.firstOrNull()?.lowercase(Locale.forLanguageTag("tr"))?.filter { it.isLetter() || it==' ' }?.trim() ?: return null
    val words=said.split(' ').filter { it.isNotEmpty() }
    if(words.any { it in NO }) return false
    return if(words.isNotEmpty() && words.all { it in YES }) true else null
}
private val YES=setOf("evet","başlat","başlasın")
private val NO=setOf("hayır","başlatma","başlamasın","istemiyorum","yok")

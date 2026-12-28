package dev.adim.core

import java.util.Locale

private fun words(text:String)=text.lowercase(Locale.forLanguageTag("tr")).split(' ')
    .map { w -> w.filter { it.isLetter() } }.filter { it.isNotEmpty() }

/** How well a spoken command names a button: 3 the whole label, 2 label inside a sentence, 1 part of the label, 0 not. */
fun matches(heard:String,label:String):Int {
    val said=words(heard)
    val name=words(label)
    return when {
        said.isEmpty() || name.isEmpty() -> 0
        said==name -> 3
        said.containsAll(name) -> 2
        name.containsAll(said) && said.any { it.length>=3 } -> 1
        else -> 0
    }
}

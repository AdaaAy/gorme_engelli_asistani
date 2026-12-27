package dev.adim.core

import java.util.Locale

/** One paragraph found in a photo. The edges are fractions of the upright picture, 0 is left and top. */
data class TextBlock(val lines:List<String>,val left:Float,val top:Float,val right:Float,val bottom:Float,val english:Boolean=false)

/** Text with the language it should be spoken in. */
data class ReadText(val text:String,val english:Boolean=false)

/** How to move the camera when text runs out of the picture. */
enum class Reframe { LEFT, RIGHT, UP, DOWN, BACK }

/**
 * Turns the blocks of a photo into text to show and sentences to say. The shown text is never corrected.
 * Only the spoken one is written so that the voice says words instead of letters.
 */
object Reading {
    /** Some speech engines refuse more than 4000 characters at once. */
    const val PART=600
    private const val EDGE=.01f
    private val ends=setOf('.','!','?',':',';','…')
    private val turkish=Locale.forLanguageTag("tr")
    private const val VOWELS="AEIİOÖUÜÂÎÛ"
    /** Has a vowel and is still said letter by letter. Words without a vowel, like KDV, are always left alone. */
    private val spelled=setOf("ABD","AB","AVM","ATM","USB","TCDD","AŞ")
    private val capitals=Regex("(?<![\\p{L}\\p{N}])\\p{Lu}{2,}(?![\\p{L}\\p{N}])")
    /** Single capitals with one space between them, as on wide signs: Ç I K I Ş. */
    private val spaced=Regex("(?<![\\p{L}\\p{N}])\\p{Lu}(?: \\p{Lu}){2,}(?![\\p{L}\\p{N}])")

    /** One paragraph for each block, in reading order. Empty when nothing readable was found. */
    fun paragraphs(blocks:List<TextBlock>):List<ReadText> = order(blocks.filter(::readable)).map { b ->
        val text=join(b.lines)
        // Short texts are easily taken for English. A Turkish letter settles it.
        ReadText(text,b.english && text.none { it in "çğıöşüÇĞİÖŞÜ" })
    }

    private fun readable(b:TextBlock)=b.lines.any { line -> line.any { it.isLetterOrDigit() } }

    /** From top to bottom. Blocks next to each other are read from left to right. */
    private fun order(blocks:List<TextBlock>):List<TextBlock> {
        val rows=ArrayList<MutableList<TextBlock>>()
        for(b in blocks.sortedBy { it.top }) {
            val first=rows.lastOrNull()?.first()
            val shared=if(first==null) 0f else minOf(first.bottom,b.bottom)-maxOf(first.top,b.top)
            if(first!=null && shared>.5f*minOf(first.bottom-first.top,b.bottom-b.top)) rows.last()+=b else rows+=mutableListOf(b)
        }
        return rows.flatMap { row -> row.sortedBy { it.left } }
    }

    private fun join(lines:List<String>):String {
        val out=StringBuilder()
        for(raw in lines) {
            val line=raw.trim()
            if(line.none { it.isLetterOrDigit() }) continue
            // A word that was split at the end of the line. "2020-2026" and "A-B" keep their hyphen.
            if(out.length>1 && out.last()=='-' && out[out.length-2].isLetter() && line.first().isLowerCase()) out.setLength(out.length-1)
            else if(out.isNotEmpty()) out.append(' ')
            out.append(line)
        }
        return out.toString()
    }

    /** Voices say words in capitals letter by letter. EXIT must not become "exıt", so w, x and q rule out Turkish. */
    fun aloud(text:String,english:Boolean)=capitals.replace(spaced.replace(text) { it.value.replace(" ","") }) { m ->
        val word=m.value
        if(word in spelled || word.none { it in VOWELS }) word
        else word.lowercase(if(english || word.any { it in "WXQ" }) Locale.ROOT else turkish)
    }

    /** Sentences for the speech engine: a pause after each paragraph, and no part longer than [limit]. */
    fun parts(paragraphs:List<ReadText>,limit:Int=PART):List<ReadText> = paragraphs.flatMap { p ->
        val said=aloud(p.text,p.english)
        val text=if(said.last() in ends) said else "$said."
        val parts=ArrayList<String>()
        var rest=text
        while(rest.length>limit) {
            val cut=rest.lastIndexOf(' ',limit).takeIf { it>0 } ?: limit
            parts+=rest.substring(0,cut).trim()
            rest=rest.substring(cut).trim()
        }
        if(rest.isNotEmpty()) parts+=rest
        parts.map { ReadText(it,p.english) }
    }

    /** Text that touches the border may be cut. Null when nothing touches it. */
    fun reframe(blocks:List<TextBlock>):Reframe? {
        val seen=blocks.filter(::readable)
        val left=seen.any { it.left<=EDGE }; val right=seen.any { it.right>=1-EDGE }
        val up=seen.any { it.top<=EDGE }; val down=seen.any { it.bottom>=1-EDGE }
        return when {
            listOf(left,right,up,down).count { it }>1 -> Reframe.BACK
            left -> Reframe.LEFT
            right -> Reframe.RIGHT
            up -> Reframe.UP
            down -> Reframe.DOWN
            else -> null
        }
    }
}

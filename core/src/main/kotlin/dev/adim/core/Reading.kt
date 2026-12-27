package dev.adim.core

/** One paragraph found in a photo. The edges are fractions of the upright picture, 0 is left and top. */
data class TextBlock(val lines:List<String>,val left:Float,val top:Float,val right:Float,val bottom:Float)

/** How to move the camera when text runs out of the picture. */
enum class Reframe { LEFT, RIGHT, UP, DOWN, BACK }

/** Turns the blocks of a photo into text to show and sentences to say. It never corrects or completes a word. */
object Reading {
    /** Some speech engines refuse more than 4000 characters at once. */
    const val PART=600
    private const val EDGE=.01f
    private val ends=setOf('.','!','?',':',';','…')

    /** One paragraph for each block, in reading order. Empty when nothing readable was found. */
    fun paragraphs(blocks:List<TextBlock>):List<String> = order(blocks.filter(::readable)).map { join(it.lines) }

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

    /** Sentences for the speech engine: a pause after each paragraph, and no part longer than [limit]. */
    fun parts(paragraphs:List<String>,limit:Int=PART):List<String> = paragraphs.flatMap { p ->
        val text=if(p.last() in ends) p else "$p."
        val parts=ArrayList<String>()
        var rest=text
        while(rest.length>limit) {
            val cut=rest.lastIndexOf(' ',limit).takeIf { it>0 } ?: limit
            parts+=rest.substring(0,cut).trim()
            rest=rest.substring(cut).trim()
        }
        if(rest.isNotEmpty()) parts+=rest
        parts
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

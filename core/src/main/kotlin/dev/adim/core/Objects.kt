package dev.adim.core

/** Classes of the demo screen, by COCO id. Everything else the model knows is left out. */
enum class Thing(val id:Int,val title:String) {
    PERSON(0,"insan"), CAR(2,"otomobil"), BUS(5,"otobüs"), TRUCK(7,"kamyon"), MOTORCYCLE(3,"motosiklet"), BICYCLE(1,"bisiklet")
}

/** Box edges are shares of the camera image, 0 to 1. No distance is known. */
data class Found(val thing:Thing,val score:Float,val left:Float,val top:Float,val right:Float,val bottom:Float)

/** Shown on the demo screen only. It has no path to a warning, a beep or speech. */
object Objects {
    const val SIDE=320
    const val ROW=6
    const val SCORE=.35f

    /** Rows of left, top, right, bottom, score, class in pixels of the letterboxed input. The model already removed repeats. */
    fun read(rows:FloatArray,fit:Fit):List<Found> {
        require(rows.size%ROW==0)
        val out=ArrayList<Found>()
        for(i in rows.indices step ROW) {
            val score=rows[i+4]
            if(!(score>=SCORE)) continue
            val thing=Thing.entries.firstOrNull { it.id==rows[i+5].toInt() } ?: continue
            fun x(v:Float)=((v-fit.left)/fit.width).coerceIn(0f,1f)
            fun y(v:Float)=((v-fit.top)/fit.height).coerceIn(0f,1f)
            val f=Found(thing,score,x(rows[i]),y(rows[i+1]),x(rows[i+2]),y(rows[i+3]))
            if(f.right>f.left && f.bottom>f.top) out+=f
        }
        return out.sortedByDescending { it.score }
    }

    /** An empty result is never called empty street. */
    fun summary(found:List<Found>)=if(found.isEmpty()) "Şu an tanınan insan veya araç yok"
        else Thing.entries.mapNotNull { t -> found.count { it.thing==t }.takeIf { it>0 }?.let { "$it ${t.title}" } }.joinToString(" · ")
}

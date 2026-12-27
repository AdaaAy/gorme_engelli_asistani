package dev.adim.core

/**
 * Classes that are named, by COCO id. Everything else the model knows is left out. The stop sign is left out on
 * purpose: its Turkish name contains the word "dur". [tall] and [broad] are usual sizes in metres.
 * [warns] is false for what is only mentioned when the user asks.
 */
enum class Thing(val id:Int,val title:String,val tall:Float,val broad:Float?=null,val vehicle:Boolean=false,val warns:Boolean=true) {
    PERSON(0,"insan",1.7f,.5f), CAR(2,"araba",1.5f,1.8f,vehicle=true), BUS(5,"otobüs",3f,2.5f,vehicle=true),
    TRUCK(7,"kamyon",2.8f,2.3f,vehicle=true), MOTORCYCLE(3,"motosiklet",1.2f,vehicle=true), BICYCLE(1,"bisiklet",1.05f,vehicle=true),
    DOG(16,"köpek",.55f), BENCH(13,"bank",.85f,1.5f), CHAIR(56,"sandalye",.9f,.5f), PLANT(58,"saksı",.7f,.5f),
    HYDRANT(10,"yangın musluğu",.75f,.3f), LIGHT(9,"trafik ışığı",.9f,warns=false)
}

/** Box edges are shares of the camera image, 0 to 1. The model knows no distance. */
data class Found(val thing:Thing,val score:Float,val left:Float,val top:Float,val right:Float,val bottom:Float)

/** Reads the object model. Used by the demo screen and, through [ObjectWatch], by the spoken names. */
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

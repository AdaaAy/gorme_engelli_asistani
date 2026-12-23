package dev.adim.core

import kotlin.random.Random

data class Listening(val stage:String,val target:Int,val profile:SoundProfile)

/** Test the recommendation on fresh, paired angles with counterbalanced order. */
class AudioStudy(private val baseline:SoundProfile,seed:Long) {
    private val random=Random(seed)
    private val optimizer=AudioOptimizer(baseline,seed)
    private val training=mutableListOf<Double>()
    private val original=mutableListOf<Double>()
    private val proposed=mutableListOf<Double>()
    private var checks=emptyList<Listening>()
    val validation get()=checks.isNotEmpty()
    val generation get()=optimizer.generation
    val index get()=if(validation) original.size+proposed.size else training.size
    val total get()=if(validation) checks.size else 7
    val done get()=validation && index==total
    val baseError get()=original.average()
    val tunedError get()=proposed.average()
    val recommendation get()=if(done && tunedError<baseError) optimizer.recommendation else null
    val canCheck get()=!validation && index==0 && generation>0
    private fun angle()=(if(random.nextBoolean()) 1 else -1)*random.nextInt(60,121)
    private var target=angle()
    fun next():Listening {
        check(!done)
        return if(validation) checks[index] else Listening("SEARCH",target,optimizer.candidates()[index])
    }
    fun finish(score:Double) {
        require(score.isFinite() && score>=0)
        when(next().stage) {
            "BASE" -> original+=score
            "TUNED" -> proposed+=score
            else -> {
                training+=score
                target=angle()
                if(training.size==7) {
                    optimizer.advance(training)
                    training.clear()
                    if(generation==28) validate(true)
                }
            }
        }
    }
    fun validate(full:Boolean) {
        check(canCheck)
        val count=if(full) 32 else 4
        val first=random.nextBoolean()
        checks=List(count) { i->
            val d=angle()
            val a=Listening("BASE",d,baseline)
            val b=Listening("TUNED",d,optimizer.recommendation)
            if(first==(i%2==0)) listOf(a,b) else listOf(b,a)
        }.flatten()
    }
}

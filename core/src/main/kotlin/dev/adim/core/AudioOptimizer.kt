package dev.adim.core

import kotlin.math.*
import java.util.Random

private typealias Vec = DoubleArray
private typealias Mat = Array<Vec>
private fun matrix(f:(Int,Int)->Double)=Array(3) { i-> Vec(3) { j-> f(i,j) } }
private fun unit(i:Int,j:Int)=if(i==j) 1.0 else 0.0
private fun norm(a:Vec)=sqrt(a.sumOf { it*it })
private fun Mat.timesVec(x:Vec)=Vec(3) { i-> (0..2).sumOf { j-> this[i][j]*x[j] } }

/** Jacobi eigensystem for a symmetric positive definite 3x3 covariance. */
private class Basis(c:Mat) {
    val root:Mat
    val inverse:Mat
    init {
        val a=matrix { i,j->c[i][j] }
        val v=matrix(::unit)
        repeat(12) {
            for(p in 0..1) for(q in p+1..2) {
                if(abs(a[p][q])<1e-13) continue
                val theta=.5*atan2(2*a[p][q],a[q][q]-a[p][p])
                val cs=cos(theta)
                val sn=sin(theta)
                fun rotate(r:Vec) {
                    val x=r[p]; val y=r[q]
                    r[p]=cs*x-sn*y; r[q]=sn*x+cs*y
                }
                a.forEach(::rotate)
                v.forEach(::rotate)
                for(i in 0..2) {
                    val x=a[p][i]; val y=a[q][i]
                    a[p][i]=cs*x-sn*y; a[q][i]=sn*x+cs*y
                }
            }
        }
        val d=Vec(3) { sqrt(max(a[it][it],1e-10)) }
        root=matrix { i,j->v[i][j]*d[j] }
        inverse=matrix { i,j->(0..2).sumOf { k->v[i][k]*v[j][k]/d[k] } }
    }
}

/** Bounded full covariance CMA-ES. Pitch range, stereo separation and repetition rate. */
class AudioOptimizer(private val base:SoundProfile,seed:Long) {
    private val rng=Random(seed)
    private val weights=Vec(3) { ln(3.5/(it+1)) }.apply {
        val total=sum()
        for(i in indices) this[i]/=total
    }
    private val mu=1.0/weights.sumOf { it*it }
    private val cs=(mu+2)/(mu+8)
    private val cc=(4+mu/3)/(7+2*mu/3)
    private val c1=2/(4.3.pow(2)+mu)
    private val cmu=min(1-c1,2*(mu-2+1/mu)/(25+mu))
    private val chi=sqrt(3.0)*(1-1.0/12+1.0/189)
    private val ps=Vec(3)
    private val pc=Vec(3)
    private var cov=matrix(::unit)
    private var mean=doubleArrayOf((base.pitchRange-.1)/.6,(base.spread-.4)/.6,
        (1000.0/base.intervalMs-.625)/(1000.0/300-.625)).map { it.coerceIn(.0,1.0) }.toDoubleArray()
    private var sigma=.22
    private var batch=emptyList<Vec>()
    var generation=0
        private set
    private fun profile(x:Vec)=base.copy(pitchRange=(.1+.6*x[0]).toFloat(),spread=(.4+.6*x[1]).toFloat(),
        intervalMs=(1000/(.625+x[2]*(1000.0/300-.625))).roundToInt(),calibrated=false)
    val recommendation get()=profile(mean)

    fun candidates():List<SoundProfile> {
        if(batch.isEmpty()) {
            val root=Basis(cov).root
            batch=List(7) {
                val y=root.timesVec(Vec(3) { rng.nextGaussian() })
                Vec(3) { j->(mean[j]+sigma*y[j]).coerceIn(0.0,1.0) }
            }
        }
        return batch.map(::profile)
    }
    fun advance(errors:List<Double>) {
        require(batch.size==7 && errors.size==7 && errors.all { it.isFinite() && it>=0 })
        val elite=errors.indices.sortedBy { errors[it] }.take(3)
        val steps=elite.map { k->Vec(3) { (batch[k][it]-mean[it])/sigma } }
        val y=Vec(3) { i-> (0..2).sumOf { weights[it]*steps[it][i] } }
        val z=Basis(cov).inverse.timesVec(y)
        generation++
        for(i in 0..2) ps[i]=(1-cs)*ps[i]+sqrt(cs*(2-cs)*mu)*z[i]
        val h=if(norm(ps)/sqrt(1-(1-cs).pow(2*generation))<1.9*chi) 1.0 else .0
        for(i in 0..2) pc[i]=(1-cc)*pc[i]+h*sqrt(cc*(2-cc)*mu)*y[i]
        cov=matrix { i,j->
            (1-c1-cmu+(1-h)*c1*cc*(2-cc))*cov[i][j]+c1*pc[i]*pc[j]+
                cmu*(0..2).sumOf { weights[it]*steps[it][i]*steps[it][j] }
        }
        mean=Vec(3) { (mean[it]+sigma*y[it]).coerceIn(.0,1.0) }
        sigma=(sigma*exp(cs/(1+cs)*(norm(ps)/chi-1))).coerceIn(.01,.45)
        batch=emptyList()
    }
}

/** Integrate only a continuous five second observation. All times are monotonic nanoseconds. */
class TurnTrial(startYaw:Double,private val delta:Int,private val start:Long) {
    init { require(abs(delta) in 60..120 && startYaw.isFinite()) }
    private val goal=startYaw+delta
    private var prev=start
    private var prior=abs(delta).toDouble()
    private var integral=0.0
    fun error(yaw:Double)=signedDegrees(goal-yaw)
    fun sample(yaw:Double,time:Long):Double? {
        require(yaw.isFinite() && time-prev in 0..250_000_000L)
        val end=start+5_000_000_000L
        val diff=abs(error(yaw))
        integral+=(prior+diff)*.5*(min(time,end)-prev)
        prev=min(time,end)
        prior=diff
        return if(time>=end) integral/5e9/abs(delta) else null
    }
}

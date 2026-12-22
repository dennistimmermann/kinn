package com.tmrmn.kinn

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import java.util.Random
import kotlin.math.min
import kotlin.math.sin

// The streamers, the same ones every time: how far each flies from its end of the bar (x along it, y away from it), its spin
// in degrees, its size and colour; dp is the size of one dp. Confetti (Graphics.kt) draws them too.
class Streamer(val left:Boolean,val x:Float,val y:Float,val spin:Float,val w:Float,val h:Float,val color:Int)
private val colors=listOf(0xFFF5532E,0xFF415F91,0xFFE8B400,0xFF8E4A63,0xFFFFFFFF).map { it.toInt() }
fun streamers(dp:Float) = Random(7).let { r -> List(40) { i ->
    fun f(a:Float,b:Float)=(a+(b-a)*r.nextFloat())*dp
    Streamer(i%2==0,f(30f,200f),f(120f,320f),f(180f,900f)/dp,f(6f,9f),f(12f,18f),colors[i%colors.size]) } }

// Two small party poppers firing from the bar's two ends: rounded streamers arc away from the bar and inward, then drift
// down the screen and fade, and the view removes itself.
class Poppers(c:Context,private val side:Int,inset:Int): View(c) {
    private val bits=streamers(c.resources.displayMetrics.density)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge=c.dp(14).toFloat(); private val bottom=inset.toFloat(); private val drop=c.dp(160).toFloat(); private val flutter=c.dp(10).toFloat()
    private var t=0f
    init {
        ValueAnimator.ofFloat(0f,1f).apply {
            duration=unscaled(Timing.poppers)
            // Android's default would ease in and hold the burst back.
            interpolator=null
            addUpdateListener { t=it.animatedValue as Float; invalidate() }
            addListener(object:AnimatorListenerAdapter() {
                override fun onAnimationEnd(a:Animator) { (parent as? ViewGroup)?.removeView(this@Poppers) }
            })
            start()
        }
    }
    override fun onDraw(canvas:Canvas) {
        // Shooting up to the peak, decelerating; then drifting down while fluttering, fading out towards the end.
        val peak=Timing.burst.toFloat()/Timing.poppers
        val rise=min(t/peak,1f).let { 1-(1-it)*(1-it)*(1-it) }
        val fall=((t-peak)/(1-peak)).coerceIn(0f,1f)
        for(b in bits) {
            val wobble=flutter*sin(fall*12f+b.spin)*fall
            // Along the bar (a) and away from it (d), then turned to the bar's edge; the drop is always down the screen.
            val long=if(side==Gravity.BOTTOM) width else height
            val a=(if(b.left) edge+b.x*rise*.8f+b.x*.2f*fall else long-edge-b.x*rise*.8f-b.x*.2f*fall)+wobble
            val d=bottom+b.y*rise
            val (x,y0)=when(side) { Gravity.RIGHT -> width-d to height-a; Gravity.LEFT -> d to a; else -> a to height-d }
            val y=y0+drop*fall*fall
            paint.color=b.color; paint.alpha=(255*(1-fall*fall*fall)).toInt()
            canvas.save(); canvas.rotate(b.spin*t,x,y)
            canvas.drawRoundRect(x-b.w/2,y-b.h/2,x+b.w/2,y+b.h/2,b.w/2,b.w/2,paint)
            canvas.restore()
        }
    }
}

package com.tmrmn.kinn

import android.animation.ValueAnimator
import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt

// The arrival, after onboarding and for five taps on About's Version: the page jumps out of the way while Kinn accelerates in
// and the vibration builds up; everything holds, silent, for Timing.drop; then the strong buzz and the poppers
// (BarService.celebrate()), and the page drops back.
object Arrival {
    private const val height=48 // how far the page lifts, dp
    private const val step=40L  // one level of the build-up, ms

    private var side=Gravity.BOTTOM
    private var lifted by mutableFloatStateOf(0f)

    // Returns Timing.stay after the reveal, or at once when the arrival is skipped.
    suspend fun play() {
        side=BarService.live?.celebrate() ?: return
        val start=withFrameNanos { it }
        try {
            do {
                val ms=withFrameNanos { (it-start)/1e6f }
                lifted=lift(ms)
            } while(ms<Timing.reveal+Timing.stay)
        } finally { lifted=0f }
    }

    // Moves the page away from Kinn's edge.
    fun GraphicsLayerScope.makeRoom() {
        val d=lifted*height.dp.toPx()
        when(side) { Gravity.RIGHT -> translationX=-d; Gravity.LEFT -> translationX=d; else -> translationY=-d }
    }

    // The page's lift ms after the start: up to 1, decelerating, as Kinn slides in, held, then swinging back to 0.
    fun lift(ms:Float):Float {
        val left=(1-ms/Timing.arrival).coerceAtLeast(0f)
        val s=(ms-Timing.reveal)/1000
        return if(s<0) 1-left*left*left else exp(-7*s)*cos(9*s)
    }

    // The build-up's vibration levels, 1 to 255: from barely there to a bit over half, so the reveal stands out.
    fun levels() = IntArray((Timing.arrival/step).toInt()) { i -> (i.toFloat()/(Timing.arrival/step)).let { (255*(.06f+.5f*it*it)).roundToInt() } }

    // One vibration, as Android takes about 70 ms to replace one with another: the build-up, only with control over the
    // strength, the silence and the reveal. As touch feedback, so Android's setting for that applies.
    fun vibrate(c:Context) {
        val vibrator=c.getSystemService(Vibrator::class.java)
        val build=levels().let { if(vibrator.hasAmplitudeControl()) it else IntArray(it.size) }
        vibrator.vibrate(VibrationEffect.createWaveform(LongArray(build.size) { step }+longArrayOf(Timing.drop,120,50,50,50,50),build+intArrayOf(0,255,190,130,80,35),-1),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
    }
}

// A duration Android's animator scale stretches back to ms; only while animations are on (the scale isn't 0).
fun unscaled(ms:Long) = (ms/ValueAnimator.getDurationScale()).toLong()

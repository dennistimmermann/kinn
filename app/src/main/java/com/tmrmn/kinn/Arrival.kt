package com.tmrmn.kinn

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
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
import kotlin.math.max
import kotlin.math.roundToInt

// The arrival, how Kinn shows the first time (BarService.arrive()): it accelerates in while the vibration builds up; as it
// lands the poppers fire, then, after Timing.drop in silence, a deep thock. Over Kinn's own pages, from onboarding's
// "Let's go!" and five taps on About's Version (play()), the page jumps out of the way meanwhile and drops back with the thock.
object Arrival {
    private const val height=48 // how far the page lifts, dp
    private const val step=40L  // one level of the build-up without an envelope, ms
    private const val peak=.35f // the build-up's strength at its end; low, so the reveal stands out
    private const val rumble=60f // the sweep's start, Hz (the Pixel 11 Pro's motor: 131 by itself, 50 to 165 possible)

    private var side=Gravity.BOTTOM
    private var lifted by mutableFloatStateOf(0f)

    // Returns Timing.stay after the reveal, or at once when the arrival is skipped.
    suspend fun play() {
        side=BarService.live?.celebrate() ?: return
        try { frames(Timing.reveal+Timing.stay) { lifted=lift(it) } } finally { lifted=0f }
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

    // The build-up's strength at t (0 to 1) without a sweep: from barely there to full.
    fun strength(t:Float) = .1f+.9f*t*t

    // The build-up: where the motor's frequency can be set (Android 16), a sweep from a low rumble to the motor's own frequency,
    // which makes it stronger by itself (12 times on the Pixel 11 Pro), so the strength set stays about the same. Else at the motor's
    // own frequency, growing up to peak; nothing without control over the strength.
    fun build(c:Context) {
        val vibrator=c.getSystemService(Vibrator::class.java)
        if(Build.VERSION.SDK_INT>=36 && vibrator.areEnvelopeEffectsSupported()) {
            val own=vibrator.resonantFrequency
            val low=max(rumble,vibrator.frequencyProfile?.minFrequencyHz ?: rumble)
            vibrator.play(VibrationEffect.WaveformEnvelopeBuilder().addControlPoint(.4f,low,20)
                .addControlPoint(peak,own,Timing.arrival-20).addControlPoint(0f,own,20).build())
        } else if(vibrator.hasAmplitudeControl()) {
            // Two levels short: the Pixel 8's motor took about 80 ms to wind down, which swallowed the drop.
            val count=(Timing.arrival/step).toInt()-2
            vibrator.play(VibrationEffect.createWaveform(LongArray(count) { step },IntArray(count) { (255*peak*strength(it.toFloat()/count)).roundToInt() },-1))
        }
    }

    // The reveal: a click with a deep thud under it, or a heavy click where the motor has no thud.
    fun knock(c:Context) {
        val vibrator=c.getSystemService(Vibrator::class.java)
        val hits=intArrayOf(VibrationEffect.Composition.PRIMITIVE_CLICK,VibrationEffect.Composition.PRIMITIVE_THUD)
        vibrator.play(if(vibrator.areAllPrimitivesSupported(*hits)) VibrationEffect.startComposition().apply { hits.forEach { addPrimitive(it) } }.compose()
            else VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
    }

    // As touch feedback, so Android's setting for that applies; with it off the arrival plays without vibration.
    private fun Vibrator.play(effect:VibrationEffect) = vibrate(effect,VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
}

// Calls frame with the ms passed, up to ms, in real time: Compose's own animations follow Android's animator scale.
suspend fun frames(ms:Long,frame:(Float)->Unit) {
    val start=withFrameNanos { it }
    do {
        val passed=withFrameNanos { (it-start)/1e6f }
        frame(passed)
    } while(passed<ms)
}

// A duration Android's animator scale stretches back to ms; only while animations are on (the scale isn't 0).
fun unscaled(ms:Long) = (ms/ValueAnimator.getDurationScale()).toLong()

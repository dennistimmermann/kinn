package com.tmrmn.kinn

import android.content.Context
import android.os.Build
import kotlin.math.abs
import kotlin.math.ceil

// Burn-in protection, Samsung's pattern (One UI SystemUI's marqueeNavigationBarIcon): a counter along the bar and one across
// it, each moving 1 per step and bouncing within its range; a count is a quarter dp.
private object Shift {
    const val along=16
    const val across=10
}

// On by default where Android's own bar moves its icons too (One UI); pref "shift" keeps the range (% of Samsung's) while off.
fun Context.shifting()=prefs.getBoolean("shiftOn",Build.MANUFACTURER.equals("samsung",true))
fun Context.range()=prefs.getInt("shift",100).coerceIn(10,100)

// Steps both counters (while on); kept in local prefs so the position survives restarts.
fun Context.step() {
    if(!shifting()) return
    val e=local.edit()
    for((axis,range) in listOf("H" to Shift.along,"V" to Shift.across)) {
        var dir=local.getInt("shiftDir$axis",1)
        var at=local.getInt("shift$axis",0)+dir
        if(abs(at)>range) { dir=-dir; at+=2*dir }
        e.putInt("shift$axis",at).putInt("shiftDir$axis",dir)
    }
    e.apply()
}

// The icons' offset in px along and across the bar, scaled by the range.
fun Context.shift():Pair<Float,Float> {
    if(!shifting()) return 0f to 0f
    val scale=range()/100f*resources.displayMetrics.density/4
    return ceil(local.getInt("shiftH",0)*scale) to ceil(local.getInt("shiftV",0)*scale)
}

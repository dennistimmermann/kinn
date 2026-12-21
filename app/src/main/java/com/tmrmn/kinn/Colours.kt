package com.tmrmn.kinn

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.ContextThemeWrapper
import androidx.core.graphics.ColorUtils
import com.google.android.material.R as M
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.MaterialColors
import kotlin.math.abs
import kotlin.math.min

// Material roles (public theme attributes) a "Wallpaper colours" swatch takes its colours from. Material's dynamic colours
// expose no fixed roles for a seed, so these are roles whose tones don't depend on the seed (tones in comments).
private object Role {
    val dark = M.attr.colorOnPrimary to android.R.attr.colorPrimary  // bar 20, buttons 80: calmer than the container pair (a content-based seed's own tone)
    val light = M.attr.colorPrimaryInverse to M.attr.colorOnSurface  // bar 80, buttons 10
    // The swatch's lower right quadrant; the top half is the bar and the lower left the buttons, so it shows what Kinn gets.
    val accent = M.attr.colorTertiaryContainer
    const val apart = 15f    // seeds closer in hue (degrees) are one swatch
}

// A swatch of "Wallpaper colours" in light or dark mode: Kinn's (bar, buttons) and its quadrants' colours.
class Swatch(val look:Pair<Int,Int>, val shown:List<Int>)
// By dark mode, with what they were computed from; a new wallpaper or system theme changes the key.
private val computed = HashMap<Boolean,Pair<List<Any?>,List<Swatch>>>()

// The first swatch is the system's own theme (Material's dynamic colours without a seed, so it matches exactly); then one
// per distinct seed of the wallpaper, through Material's content-based dynamic colours.
fun Context.swatches(dark:Boolean):List<Swatch> {
    val wallpaper = getSystemService(WallpaperManager::class.java).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
    val system = getColor(android.R.color.system_accent1_500)
    val key = listOf(wallpaper,system)
    computed[dark]?.takeIf { it.first==key }?.let { return it.second }

    fun hue(c:Int) = FloatArray(3).also { ColorUtils.colorToM3HCT(c,it) }[0]
    val seeds = wallpaper?.run { listOfNotNull(primaryColor,secondaryColor,tertiaryColor) }.orEmpty().map { it.toArgb() }
        .fold(listOf(system)) { kept,s -> if(kept.all { abs(hue(it)-hue(s)).let { d -> min(d,360-d) }>=Role.apart }) kept+s else kept }.drop(1)
    val mode = Configuration(resources.configuration).apply {
        uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or if(dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO }
    val base = ContextThemeWrapper(createConfigurationContext(mode),M.style.Theme_Material3_DayNight)
    val (bar,buttons) = if(dark) Role.dark else Role.light
    return (listOf(null)+seeds).map { seed ->
        val c = DynamicColors.wrapContextIfAvailable(base,DynamicColorsOptions.Builder().apply { seed?.let { setContentBasedSource(it) } }.build())
        fun role(attr:Int) = MaterialColors.getColor(c,attr,0)
        Swatch(role(bar) to role(buttons),listOf(role(bar),role(buttons),role(Role.accent)))
    }.also { computed[dark] = key to it }
}

// Whether the swatches show dark mode: pref "swatchMode" 0 follows the system (dark), 1 light, 2 dark.
fun Context.swatchDark(dark:Boolean) = when(prefs.getInt("swatchMode",0)) { 1 -> false; 2 -> true; else -> dark }

// Kinn's bar (corners too) and button colours. Pref "colours": 0 white on black, 1 the wallpaper colours' swatch at pref
// "seed" (the system's theme when out of range), 2 custom from the "<part>Hue" (°), "<part>Sat" and "<part>Light" (%) prefs
// of the bar ("bar") and the buttons ("key"). Icon brightness stays the buttons' alpha.
val hsl = listOf("Hue","Sat","Light")
fun Context.colours(dark:Boolean=resources.configuration.isNightModeActive):Pair<Int,Int> = when(prefs.getInt("colours",0)) {
    1 -> swatches(swatchDark(dark)).let { it.getOrElse(prefs.getInt("seed",0)) { _ -> it[0] } }.look
    2 -> listOf("bar","key").map { part -> hsl.map { prefs.getInt(part+it,0) }.let { (h,s,l) -> ColorUtils.HSLToColor(floatArrayOf(h.toFloat(),s/100f,l/100f)) } }
        .let { (bar,key) -> bar to key }
    else -> Color.BLACK to Color.WHITE
}

package com.tmrmn.kinn

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable

// What Kinn takes from other apps' resources: the icons of Android's navigation buttons, by each vendor's names, and the
// launcher's dimensions and texts.

// Each button's icon is Android's own, from the package that draws the bar (the launcher on Pixels, SystemUI on One UI;
// Android itself for the keyboard switcher), so it follows system updates; else, for Back, Home and Recents, copies
// bundled from a Pixel. Buttons without one draw none (see read()).
// One UI keeps its own icons under ic_samsung_sysbar_*; its ic_sysbar_* take their colour from a SystemUI theme Kinn can't load.
private val icons=mapOf("back" to listOf("ic_samsung_sysbar_back","ic_sysbar_back"),"home" to listOf("ic_samsung_sysbar_home","ic_sysbar_home"),
    "recent_apps" to listOf("ic_samsung_sysbar_recent","ic_sysbar_recent"),"accessibility_button" to listOf("ic_sysbar_accessibility_button"),
    "rotate_suggestion" to listOf("ic_sysbar_rotate_button_ccw_start_0"),"ime_switcher" to listOf("ic_ime_switcher"),
    // Nothing's voice input, shown with the keyboard.
    "ai_voice_input_button" to listOf("taskbar_ai_voice_button_light"))
private val bundled=mapOf("back" to R.drawable.nav_back,"home" to R.drawable.nav_home,"recent_apps" to R.drawable.nav_recent)
// The package that draws Android's bar: the launcher's taskbar on Pixels, SystemUI on One UI; set when its buttons are read.
var navPackage:String?=null
// Icons and launcher dimensions are looked up once and kept in memory; a configuration change (a theme, dark mode, a
// rotation) empties the cache, so themed icons follow.
// shortcut: a launcher or SystemUI updated from a store while Kinn runs shows its new icons only after the next
// configuration change or restart; add a package-replaced listener if that matters.
private val cache = HashMap<String,Any?>()
fun clearCache() = cache.clear()
@Suppress("UNCHECKED_CAST")
private fun <T> cached(key:String, load:()->T?):T? = if(cache.containsKey(key)) cache[key] as T? else load().also { cache[key]=it }

fun Context.navIcon(id:String):Drawable? {
    val pkg=if(id=="ime_switcher") "android" else navPackage ?: launcher()
    return cached<Drawable.ConstantState>("icon $pkg/$id") {
        (runCatching { packageManager.getResourcesForApplication(pkg!!).let { r ->
            r.getDrawable(icons.getValue(id).map { r.getIdentifier(it,"drawable",pkg) }.first { it!=0 },null) } }.getOrNull()
            ?: bundled[id]?.let { getDrawable(it) })?.constantState
    }?.newDrawable(resources)
}

// The default launcher's package.
fun Context.launcher() = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName

// A resource of the current launcher by name, or null when it has none.
private fun <T> Context.fromLauncher(name:String,type:String,get:(Resources,Int)->T):T? = cached("$type $name") {
    val home=launcher()
    runCatching { packageManager.getResourcesForApplication(home!!).let { r ->
        get(r,r.getIdentifier(name,type,home).also { require(it!=0) }) } }.getOrNull()
}
// A dimension in px.
fun Context.launcherDimen(name:String) = fromLauncher(name,"dimen",Resources::getDimensionPixelSize)
fun Context.launcherText(name:String) = fromLauncher<String>(name,"string",Resources::getString)

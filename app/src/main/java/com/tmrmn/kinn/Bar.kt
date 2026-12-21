package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityService
import android.animation.*
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.*
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.os.*
import android.provider.Settings
import android.util.Log
import android.view.*
import android.view.WindowManager.LayoutParams as LP
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.animation.DecelerateInterpolator
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.*
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.R as M
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.MaterialColors
import java.util.Random
import kotlin.concurrent.thread
import kotlin.math.*

val Context.prefs get() = getSharedPreferences("kinn", 0)
private fun android.graphics.Insets.side() = maxOf(left,right,bottom)
// Gesture navigation still reports a navigation inset (the handle) but nothing tappable in it.
fun WindowInsets.gestures() = getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).side()>0 &&
    getInsetsIgnoringVisibility(WindowInsets.Type.tappableElement()).side()==0
fun Context.dp(n:Int) = (resources.displayMetrics.density*n).roundToInt()
fun Context.screenRadius() = getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
    .getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: dp(32)
// Pref "radius": -1 the screen's own corner radius, -2 (default) half of it, else dp.
fun Context.radius():Int {
    val r = prefs.getInt("radius", -2)
    return when {
        r >= 0 -> dp(r)
        r == -2 -> screenRadius()/2
        else -> screenRadius()
    }
}

// Drawn for a bottom bar; side bars rotate the canvas so the bar edge stays at the bottom.
// radius: the corners' radius in px, drawn against the bar edge. The view reaches Corners.overlap px into the bar and fills it:
// at a fractional offset (the App bar mid-drag) both soft edges would otherwise leave a faint line between them.
// shortcut: needs an opaque bar colour (the overlap would show darker with alpha); round the offsets instead if colours get alpha.
class Corners(c:Context,val side:Int,color:Int): View(c) {
    companion object { const val overlap=1 }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color=color }
    var radius = 0f
        set(v) { if(field!=v) { field=v; invalidate() } }
    override fun onDraw(canvas:Canvas) {
        when(side) {
            Gravity.RIGHT -> { canvas.translate(0f,height.toFloat()); canvas.rotate(-90f) }
            Gravity.LEFT -> { canvas.translate(width.toFloat(),0f); canvas.rotate(90f) }
        }
        val vertical = side!=Gravity.BOTTOM
        val length = (if(vertical) height else width).toFloat()
        val thickness = if(vertical) width.toFloat() else height.toFloat()
        val r = min(radius, length/2)
        canvas.translate(0f,thickness-overlap-r)
        canvas.drawRect(0f,r,length,r+overlap,paint)
        val path = Path().apply {
            moveTo(0f,0f)
            arcTo(0f,-r,2*r,r,180f,-90f,false)
            lineTo(0f,r)
            close()
        }
        canvas.drawPath(path,paint)
        canvas.translate(length,0f)
        canvas.scale(-1f,1f)
        canvas.drawPath(path,paint)
    }
}

// One of the buttons on Android's navigation bar: its view id ("back", "home", "recent_apps", "ime_switcher", …), its
// spoken name, and where it sits along the bar, as fractions of the bar's length from its left or top end.
data class Button(val id:String, val name:String, val start:Float, val end:Float)

// Android's buttons as last read from its bar on this edge, kept for the next start; until then Back, Home and Recents
// at 11 % margins, as on a Pixel 11 Pro. Side bars stack keys like the native bar: Back at the bottom on the right edge.
fun Context.buttons(side:Int):List<Button> = prefs.getString("buttons$side",null)?.lines()?.map { it.split('\t').let { (id,name,s,e) -> Button(id,name,s.toFloat(),e.toFloat()) } }
    ?: listOf("back" to R.string.back,"home" to R.string.home,"recent_apps" to R.string.recents).let { if(side==Gravity.RIGHT) it.reversed() else it }
        .mapIndexed { pos,(id,name) -> Button(id,getString(name),.11f+pos*.26f,.11f+(pos+1)*.26f) }
fun Context.save(side:Int,list:List<Button>) =
    prefs.edit().putString("buttons$side",list.joinToString("\n") { listOf(it.id,it.name,it.start,it.end).joinToString("\t") }).apply()

// Each button's icon is Android's own, from the package that draws the bar (the launcher on Pixels, SystemUI on One UI;
// Android itself for the keyboard switcher), so it follows system updates; else, for Back, Home and Recents, copies
// bundled from a Pixel. Buttons without an icon are left out (see read()).
// One UI keeps its own icons under ic_samsung_sysbar_*; its ic_sysbar_* take their colour from a SystemUI theme Kinn can't load.
private val icons=mapOf("back" to listOf("ic_samsung_sysbar_back","ic_sysbar_back"),"home" to listOf("ic_samsung_sysbar_home","ic_sysbar_home"),
    "recent_apps" to listOf("ic_samsung_sysbar_recent","ic_sysbar_recent"),"accessibility_button" to listOf("ic_sysbar_accessibility_button"),
    "rotate_suggestion" to listOf("ic_sysbar_rotate_button_ccw_start_0"),"ime_switcher" to listOf("ic_ime_switcher"))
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

class Key(c:Context,val button:Button): View(c) {
    private val icon = c.navIcon(button.id)?.mutate()
    // While the keyboard is open Android turns Back into "hide keyboard": a quarter turn counter-clockwise (clockwise
    // right-to-left), so it points down, with an animator's defaults both ways: 300 ms, accelerate-decelerate (Launcher3's
    // RotateDrawable, -90°, in NavbarButtonsViewController); Android's animator scale applies.
    private var turn = 0f
    // The button colour, set by row(); Back outlives rebuilds, so a colour change reaches it there.
    var tint = Color.WHITE
        set(v) { if(field!=v) { field=v; invalidate() } }
    private var target = 0f
    private var spin:ValueAnimator?=null
    fun point(down:Boolean) {
        val to=if(!down) 0f else if(resources.configuration.layoutDirection==View.LAYOUT_DIRECTION_RTL) 90f else -90f
        if(to==target) return
        target=to
        spin?.cancel()
        spin=ValueAnimator.ofFloat(turn,to).apply {
            duration=300
            interpolator=AccelerateDecelerateInterpolator()
            addUpdateListener { turn=it.animatedValue as Float; invalidate() }
            start()
        }
    }
    init {
        contentDescription = button.name
        isFocusable = true
        // Pressed by the touch areas above it.
        background = c.pill()
    }
    override fun onDraw(canvas:Canvas) {
        (background as Pill).color=tint
        val icon=icon ?: return
        icon.setTint(tint)
        // Read at each draw: Back outlives rebuilds (for its turn), so a brightness change must reach it too.
        icon.alpha=255*context.brightness()/100
        val l=(width-icon.intrinsicWidth)/2; val t=(height-icon.intrinsicHeight)/2
        icon.setBounds(l,t,l+icon.intrinsicWidth,t+icon.intrinsicHeight)
        // Only the icon moves; the touch zones and the press pill stay.
        val (along,across)=context.shift()
        if((parent as? LinearLayout)?.orientation==LinearLayout.VERTICAL) canvas.translate(across,along) else canvas.translate(along,across)
        canvas.rotate(turn,width/2f,height/2f)
        icon.draw(canvas)
    }
}

// A resource of the current launcher by name, or null when it has none.
private fun <T> Context.fromLauncher(name:String,type:String,get:(Resources,Int)->T):T? = cached("$type $name") {
    val home=launcher()
    runCatching { packageManager.getResourcesForApplication(home!!).let { r ->
        get(r,r.getIdentifier(name,type,home).also { require(it!=0) }) } }.getOrNull()
}
// A dimension in px.
fun Context.launcherDimen(name:String) = fromLauncher(name,"dimen",Resources::getDimensionPixelSize)
fun Context.launcherText(name:String) = fromLauncher<String>(name,"string",Resources::getString)

// Android's own nav-button press (SystemUI's KeyButtonRipple): a faint pill in the button colour at the button's centre, as tall as the
// button (the bar less inset each side), growing to 1.35 times the button's length (at most max), fading out on release.
// Sizes, timings and alpha (peak) from AOSP, checked against a recording on a Pixel 11 Pro.
class Pill(private val max:Int, private val inset:Int, private val peak:Float=.2f): Drawable() {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    var color=Color.WHITE
    private var grow=0f
    private var glow=0f
    private var pressed=false
    private var anim:ValueAnimator?=null
    private var fade:ValueAnimator?=null
    override fun isStateful()=true
    override fun onStateChange(state:IntArray):Boolean {
        val p=android.R.attr.state_pressed in state
        if(p==pressed) return false
        pressed=p
        if(p) {
            fade?.cancel(); anim?.cancel()
            glow=peak
            anim=ValueAnimator.ofFloat(0f,1.35f).apply { duration=350; interpolator=PathInterpolator(0f,0f,.2f,1f)
                addUpdateListener { grow=it.animatedValue as Float; invalidateSelf() }; start() }
        } else fade=ValueAnimator.ofFloat(glow,0f).apply { duration=450; interpolator=PathInterpolator(0f,0f,.8f,1f)
            addUpdateListener { glow=it.animatedValue as Float; invalidateSelf() }; start() }
        return true
    }
    override fun draw(canvas:Canvas) {
        if(glow<=0f) return
        val b=bounds
        val across=b.width()>=b.height()
        val thick=(if(across) b.height() else b.width())-2f*inset
        val long=min(if(across) b.width() else b.height(),max)*grow
        val (w,h)=if(across) long to thick else thick to long
        paint.color=color
        paint.alpha=(255*glow).toInt()
        canvas.drawRoundRect(b.exactCenterX()-w/2,b.exactCenterY()-h/2,b.exactCenterX()+w/2,b.exactCenterY()+h/2,thick/2,thick/2,paint)
    }
    override fun setAlpha(a:Int) {}
    override fun setColorFilter(f:ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
}
fun Context.pill(peak:Float=.2f) = Pill(launcherDimen("key_button_ripple_max_width") ?: dp(95),dp(2),peak)

// The press pill while Kinn is hidden, drawn without its bar over Android's, light or dark: mid grey at 35 % shows about as
// strongly as Android's own pills (white at 20 % on a dark bar, black at 10 % on a light one).
private object Ghost {
    const val colour=Color.GRAY
    const val peak=.35f
}

// What a long press or a swipe on Kinn's bar does (Gesture): 0 is Android's own, its long press, or for a swipe nothing (Android's
// bar has none); Kinn's own actions are Android's global actions, apart from the assistant and the App bar. Prefs keep the
// index, so new actions go at the end.
enum class Action(val title:Int, val global:Int=0) {
    System(R.string.hold_system),
    Lock(R.string.lock_screen,AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN),
    Screenshot(R.string.screenshot,AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT),
    Notifications(R.string.notifications,AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS),
    QuickSettings(R.string.quick_settings,AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS),
    Power(R.string.power_menu,AccessibilityService.GLOBAL_ACTION_POWER_DIALOG),
    Split(R.string.split_screen,AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN),
    Media(R.string.play_pause,AccessibilityService.GLOBAL_ACTION_KEYCODE_HEADSETHOOK),
    Assistant(R.string.assistant),
    // Recents twice (see BarService.act).
    Previous(R.string.previous_app,AccessibilityService.GLOBAL_ACTION_RECENTS),
    AppBar(R.string.app_bar),
}
// Where an Action is picked: holding Back, Home or Recents, or swiping up, left or right on Kinn's bar. pref keeps the Action's
// index; each kind has its switch (on, off by default), and while it is off its gestures are Android's own.
enum class Gesture(val pref:String, val on:String, val default:Action=Action.System) {
    Back("holdBack","holdOn"), Home("holdHome","holdOn"), Recents("holdRecents","holdOn"),
    Up("swipeUp","swipeOn",Action.AppBar), Left("swipeLeft","swipeOn"), Right("swipeRight","swipeOn"),
}
fun Context.picked(g:Gesture) = Action.entries.getOrNull(prefs.getInt(g.pref,g.default.ordinal)) ?: g.default
fun Context.action(g:Gesture) = if(prefs.getBoolean(g.on,false)) picked(g) else Action.System
// Holds by Android's view id; other buttons always do Android's own.
val holds = mapOf("back" to Gesture.Back,"home" to Gesture.Home,"recent_apps" to Gesture.Recents)
fun Context.hold(id:String) = holds[id]?.let(::action) ?: Action.System
// The App bar is there while a gesture that is on opens it.
fun Context.dockUsed() = Gesture.entries.any { action(it)==Action.AppBar }

// The App bar: a row of apps you pick below Kinn's buttons, which rise with it, or above them (pref "appBarAbove"), opened by
// the gestures set to it (with Forward only); sizes in dp.
object Dock {
    const val most=6     // apps it holds
    const val size=76    // the row's thickness around its icons
    const val pad=8      // and more on its edge side: between the icons and the screen's edge (below) or the bar (above)
    const val icon=52    // the visible circle: Pixel's dock icon (57 dp box, its art ~92 % of it), the same at every density
    const val slot=64    // an app's width, its label's too
    const val gap=8      // between the bar and Remove, shown while an app is dragged
    const val recent=5   // recent apps shown, the one in front aside
    const val days=7     // how far back recent apps are looked for
    const val lift=1.1f  // a held app's scale
}
// Like Pixel's dock: Dock.icon, but no wider than a slot leaves room for on a narrow screen.
fun Context.dockIcon() = min(dp(Dock.icon),resources.displayMetrics.widthPixels.coerceAtMost(resources.displayMetrics.heightPixels)/Dock.most-dp(12))
// The picked apps in order: package names joined by commas (pref "appBarApps").
fun Context.dockApps() = prefs.getString("appBarApps","")!!.split(',').filter { it.isNotEmpty() }
// Apps by when they last came to the front, newest first, from Android's usage stats (empty without Usage access): up to
// Dock.recent launcher apps, newest last (on the right, next to the app in front, as in Pixel's Recents), those in skip and
// those closed in Recents since (dismissed()) left out.
fun Context.recentApps(skip:Set<String?>):List<String> {
    val now=System.currentTimeMillis()
    val events=getSystemService(UsageStatsManager::class.java).queryEvents(now-Dock.days*86_400_000L,now)
    val last=HashMap<String,Long>()
    val e=UsageEvents.Event()
    while(events.getNextEvent(e)) if(e.eventType==UsageEvents.Event.ACTIVITY_RESUMED) last[e.packageName]=e.timeStamp
    val closed=dismissed()
    return last.entries.filter { it.value>maxOf(closed[it.key] ?: 0,closed["*"] ?: 0) }.sortedByDescending { it.value }.asSequence().map { it.key }.filter { it !in skip && entry(it)!=null }.take(Dock.recent).toList().asReversed()
}
// Apps closed in Recents (BarService.closed), "*" for all (Clear all), by when: pref "dismissed", package=time joined by commas.
fun Context.dismissed() = prefs.getString("dismissed","")!!.split(',').mapNotNull { p ->
    p.substringAfter('=').toLongOrNull()?.let { p.substringBefore('=') to it } }.toMap()
fun Context.dismiss(pkg:String) {
    val now=System.currentTimeMillis()
    // Older ones can't matter: recent apps only go back Dock.days.
    val keep=dismissed().filterValues { now-it<Dock.days*86_400_000L }+(pkg to now)
    prefs.edit().putString("dismissed",keep.entries.joinToString(",") { "${it.key}=${it.value}" }).apply()
}
// Launcher apps by name; a name two apps share is left out.
fun Context.labels():Map<String,String> = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
    .groupBy({ it.loadLabel(packageManager).toString() },{ it.activityInfo.packageName }).mapNotNull { (k,v) -> v.distinct().singleOrNull()?.let { k to it } }.toMap()
// The App bar shows the recent apps (pref "appBarSource" 1) instead of the picked ones (0).
fun Context.recentDock() = prefs.getInt("appBarSource",0)==1
fun Context.saveDock(list:List<String>) = prefs.edit().putString("appBarApps",list.joinToString(",")).apply()
// An app's launcher entry, or null once it has none (uninstalled, disabled).
fun Context.entry(pkg:String) = packageManager.getLaunchIntentForPackage(pkg)?.let { packageManager.resolveActivity(it,0)?.activityInfo }
// An app's launcher icon in a circle, size px across. An adaptive icon's layers reach a quarter past its bounds, so they fill it.
fun Context.roundIcon(info:ActivityInfo,size:Int):Bitmap = Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888).also { b ->
    val icon=info.loadIcon(packageManager).apply { setBounds(0,0,size,size) }
    val canvas=Canvas(b)
    if(icon !is AdaptiveIconDrawable) return@also icon.draw(canvas)
    canvas.clipPath(Path().apply { addCircle(size/2f,size/2f,size/2f,Path.Direction.CW) })
    icon.background?.draw(canvas)
    icon.foreground?.draw(canvas)
}

// Of Kinn's icons, in %; dimmer icons for a bar that blends in. Pref -1 follows the screen's brightness: its setting is
// linear in light, so the square root gives roughly what the brightness slider shows; 20 % at the dimmest.
fun Context.brightness():Int {
    val b = prefs.getInt("brightness",80)
    if (b >= 0) return b
    val screen = Settings.System.getInt(contentResolver,Settings.System.SCREEN_BRIGHTNESS,255)/255f
    val span = span()
    return (span.first+(span.last-span.first)*sqrt(screen)).roundToInt()
}
// Following the screen: the icons' brightness at its lowest and at its highest.
fun Context.span() = prefs.getInt("brightnessMin",20)..prefs.getInt("brightnessMax",80)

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

// Burn-in protection, Samsung's pattern (One UI SystemUI's marqueeNavigationBarIcon): a counter along the bar and one across
// it, each moving 1 per step and bouncing within its range; a count is a quarter dp.
private object Shift {
    const val along=16
    const val across=10
}

// On by default where Android's own bar moves its icons too (One UI); pref "shift" keeps the range (% of Samsung's) while off.
fun Context.shifting()=prefs.getBoolean("shiftOn",Build.MANUFACTURER.equals("samsung",true))
fun Context.range()=prefs.getInt("shift",100).coerceIn(10,100)

// Steps both counters (while on); kept in prefs so the position survives restarts.
fun Context.step() {
    if(!shifting()) return
    val e=prefs.edit()
    for((axis,range) in listOf("H" to Shift.along,"V" to Shift.across)) {
        var dir=prefs.getInt("shiftDir$axis",1)
        var at=prefs.getInt("shift$axis",0)+dir
        if(abs(at)>range) { dir=-dir; at+=2*dir }
        e.putInt("shift$axis",at).putInt("shiftDir$axis",dir)
    }
    e.apply()
}

// The icons' offset in px along and across the bar, scaled by the range.
fun Context.shift():Pair<Float,Float> {
    if(!shifting()) return 0f to 0f
    val scale=range()/100f*resources.displayMetrics.density/4
    return ceil(prefs.getInt("shiftH",0)*scale) to ceil(prefs.getInt("shiftV",0)*scale)
}

// A view (key) for each of Android's buttons where Android has it: Kinn's keys, or the pills for presses while it is hidden.
// BarService.zones lays the touch areas over it.
fun Context.row(side:Int,key:(Button)->View) = LinearLayout(this).apply {
    // Android's press pill can be wider than its button; the row's own bounds still clip it, and the keys a slide uncovers (pin()).
    clipChildren=false
    outlineProvider=ViewOutlineProvider.BOUNDS
    clipToOutline=true
    if(side!=Gravity.BOTTOM) orientation = LinearLayout.VERTICAL
    fun weight(w:Float) = if(side==Gravity.BOTTOM) LinearLayout.LayoutParams(0,-1,w) else LinearLayout.LayoutParams(-1,0,w)
    var at=0f
    for(b in buttons(side)) {
        addView(Space(context),weight(b.start-at))
        addView(key(b),weight(b.end-b.start))
        at=b.end
    }
    addView(Space(context),weight(1-at))
}

// BarService's timings in ms, in one place; slides follow Android's animator scale.
private object Timing {
    const val grace=120L     // a hide waits this long for a transient bar replacing Android's
    const val hint=500L      // the Game Dashboard hint lapses without Android's bar
    const val stale=500L     // at most this long, Android's bar window outlives a hide
    const val watch=1000L    // per-frame checks after a touch
    const val echo=100L      // an ACTION_OUTSIDE this soon after a touch on Kinn is Android's echo of it
    const val throttle=50L   // content-change checks, button and Recents re-reads
    const val debounce=80L   // redraw after preference, configuration and rotation changes
    const val catchup=80L    // slide-in racing Android's bar
    const val steady=250L    // Android's bar shown this long has nothing to race
    const val calm=250L      // the other slides
    const val arrival=1250L  // celebration slide-in
    const val poppers=3000L
    const val quick=200L     // Previous app (experimental): Recents again this soon is Pixel's quick switch
    const val snap=250L      // the App bar snapping open or closed
}

// A swipe that runs an action (not the App bar's, which follows the finger) runs on release once it went this far (dp) or this
// fast (dp/s) its way: past the touch slop alone a tap or a long press drifting a little would trigger it.
private object Flick {
    const val reach=24
    const val speed=1000
}

class BarService: AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        var live:BarService?=null; private set
        // Onboarding is open: Kinn stays out of view until "Done" reveals it (celebrate()).
        var held=false
            set(v) { field=v; live?.let { it.handler.post(it.refresh) } }
    }
    private val handler = Handler(Looper.getMainLooper())
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val refresh = Runnable { drawBar() }
    private val receiver = object: BroadcastReceiver() {
        override fun onReceive(c:Context,intent:Intent) {
            if(intent.action==Intent.ACTION_SCREEN_OFF) step()
            drawBar()
        }
    }
    // A 90°→270° flip changes no Configuration field, so watch the display rotation too.
    // Only rotation: onDisplayChanged also fires on refresh-rate switches, which redrawing would retrigger.
    private var rotation = -1
    private val display = object: DisplayManager.DisplayListener {
        override fun onDisplayChanged(id:Int) {
            val r = getSystemService(DisplayManager::class.java).getDisplay(id)?.rotation ?: return
            if(id==Display.DEFAULT_DISPLAY && r!=rotation) { rotation=r; step(); schedule() }
        }
        override fun onDisplayAdded(id:Int) {}
        override fun onDisplayRemoved(id:Int) {}
    }
    private var shown = true
    // The screen's brightness, for icons that follow it.
    private val light = object: ContentObserver(handler) {
        override fun onChange(self:Boolean) { if(prefs.getInt("brightness",80)<0) drawBar() }
    }
    // A new wallpaper recolours the "Wallpaper colours" swatches.
    private val wallpaper = WallpaperManager.OnColorsChangedListener { _,_ -> schedule() }
    // When Android last reported its bar shown.
    private var shownAt = 0L
    // Apps mostly show Android's bar in response to a tap and only report it ~100 ms after it slid in,
    // so for a second after each touch (seen as ACTION_OUTSIDE or a touch on Kinn's window) check every frame.
    private var watchUntil = 0L
    // Until when a touch in an app (not on Kinn) may be a drag; see typing.
    private var outsideUntil = 0L
    private var touchedAt = 0L
    // Whether Android's nav bar window is in the window list. Android reports transient bars (swipe to peek, after
    // unlock) as hidden to every app, but their window is still listed.
    private var navWindow = false
    // Pixel's Game Dashboard button reaches the window list 20–60 ms (once 200 ms) before Android's bar on the same edge
    // swipe in games, so its appearance right after a touch shows Kinn early; without the bar it lapses after 500 ms.
    private var hinted=false
    private var hintUntil=0L
    // Android's navigation bar: the system window overlapping the bar's strip and no larger than it (the status bar and
    // shade are system windows too).
    private fun navBar(list:List<AccessibilityWindowInfo>):AccessibilityWindowInfo? {
        val m=wm.currentWindowMetrics
        val ins=m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        val b=m.bounds
        val strip=when { ins.right>0 -> Rect(b.right-ins.right,b.top,b.right,b.bottom); ins.left>0 -> Rect(b.left,b.top,b.left+ins.left,b.bottom)
            else -> Rect(b.left,b.bottom-ins.bottom,b.right,b.bottom) }
        val r=Rect()
        return list.firstOrNull { w -> w.type==AccessibilityWindowInfo.TYPE_SYSTEM &&
            w.getBoundsInScreen(r).let { Rect.intersects(r,strip) && r.width()<=strip.width() && r.height()<=strip.height() } }
    }
    private fun AccessibilityNodeInfo.children()=(0 until childCount).mapNotNull { getChild(it) }
    // Android's buttons: the clickable nodes in its bar, at any depth (One UI groups them in layouts accessibility reports).
    private fun AccessibilityNodeInfo.buttons():List<AccessibilityNodeInfo> = children().flatMap { if(it.isClickable) listOf(it) else it.buttons() }
    private var navId=-1
    private var navBounds:Rect?=null
    // Opening the keyboard sends a burst of changes from Android's bar, and each read takes several calls to Android
    // (up to 30 ms), which stalled Kinn's animations; the buttons are read once the burst is over.
    private val reread=Runnable { navBar(getWindows())?.let(::read) }
    // Reads the window list, and Android's buttons from its bar.
    private fun report() {
        val list=getWindows()
        val bar=navBar(list)
        // The Game Dashboard button: a window type accessibility has no mapping for (-1), button-sized.
        val r=Rect()
        val limit=dp(64)
        val dashboard=list.any { w -> w.type==-1 && w.getBoundsInScreen(r).let { r.width()<=limit && r.height()<=limit } }
        val now=SystemClock.uptimeMillis()
        if(dashboard && !hinted && now<watchUntil) { hintUntil=now+Timing.hint; handler.postAtTime(refresh,hintUntil) }
        hinted=dashboard
        foreground(list)
        keyboard=list.any { it.type==AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        navWindow=bar!=null
        // Buttons are re-read when Android's bar window appears or moves; changes inside it arrive as content changes.
        val bounds=bar?.let { Rect().also { r -> it.getBoundsInScreen(r) } }
        if(bar==null) staleUntil=0L else if(bar.id!=navId || bounds!=navBounds) read(bar)
        navId=bar?.id ?: -1
        navBounds=bounds
        drawBar()
    }
    // The foreground app is the owner of the topmost application window (the list is in z-order), picture-in-picture aside.
    // Read from the window list, not from events, which can arrive late from windows already gone. Its root is only
    // fetched when that window changes; a window without content yet is read on the next change.
    private var appWindow=-1
    private fun foreground(list:List<AccessibilityWindowInfo>) {
        val w=list.firstOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode } ?: return
        if(w.id==appWindow) return
        val p=w.root?.packageName?.toString() ?: return
        appWindow=w.id
        app=p
        atHome=p==launcher()
        if(!atHome) overview=false
        if(opened) recents()
    }
    // Android's buttons: its bar's clickable children, saved per edge when they change (which redraws Kinn). Mid-transition
    // (rotation) they can be listed outside the bar or laid out for the other edge; only settled layouts count: every button
    // inside the bar, none overlapping.
    private fun read(bar:AccessibilityWindowInfo) {
        val root=bar.root ?: return
        val r=Rect().also { bar.getBoundsInScreen(it) }
        val vertical=r.height()>r.width()
        val length=(if(vertical) r.height() else r.width()).toFloat()
        navPackage=root.packageName?.toString()
        val nodes=root.buttons()
        if(nodes.isEmpty() || nodes.any { !r.contains(Rect().also { b -> it.getBoundsInScreen(b) }) }) return
        val list=nodes.map { n ->
            val b=Rect().also { n.getBoundsInScreen(it) }
            val (s,e)=if(vertical) (b.top-r.top) to (b.bottom-r.top) else (b.left-r.left) to (b.right-r.left)
            Button(n.viewIdResourceName?.substringAfter(":id/") ?: "",n.contentDescription?.toString() ?: "",s/length,e/length)
        // A button Kinn has no icon for (One UI's voice input, from the keyboard app) is left out: black, not an invisible key.
        }.filter { navIcon(it.id)!=null }.sortedBy { it.start }
        if(list.isEmpty() || list.zipWithNext().any { (a,b) -> a.end>b.start }) return
        val side=if(!vertical) Gravity.BOTTOM else if(r.left>0) Gravity.RIGHT else Gravity.LEFT
        if(list!=buttons(side)) save(side,list)
    }
    // Android can swap its bar for a transient one within a few frames (51 ms after unlock); hides wait briefly so
    // Kinn doesn't start sliding out and back in.
    private var hideAt=0L
    private val settle=Runnable { drawBar() }
    // Each frame only asks whether Android's bar or the keyboard changed; the full redraw (settings, windows, layout) runs
    // only when one did. Redrawing every frame after each touch cost ~14 % of a core while tapping.
    private val watch:Choreographer.FrameCallback = Choreographer.FrameCallback {
        if(changed()) drawBar() else if(SystemClock.uptimeMillis()<watchUntil) Choreographer.getInstance().postFrameCallback(watch)
    }
    override fun onServiceConnected() {
        if(live===this) return
        live=this
        prefs.registerOnSharedPreferenceChangeListener(this)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
        getSystemService(DisplayManager::class.java).run { rotation=getDisplay(Display.DEFAULT_DISPLAY).rotation; registerDisplayListener(display,handler) }
        contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),false,light)
        getSystemService(WallpaperManager::class.java).addOnColorsChangedListener(wallpaper,handler)
        attachSensor()
        report()
    }
    // Opt-in ("Display over other apps"): an app overlay sits below Android's bar, so Android pushes it the bar's
    // visibility the moment it changes. Without it, touches and accessibility events trigger the checks.
    private val appWm by lazy { applicationContext.getSystemService(WindowManager::class.java) }
    private val sensor by lazy { View(this).apply { setOnApplyWindowInsetsListener { _,i -> drawBar(); i } } }
    fun attachSensor() {
        if(sensor.parent==null && Settings.canDrawOverlays(this))
            appWm.addView(sensor,LP(1,1,LP.TYPE_APPLICATION_OVERLAY,LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT).apply {alpha=0f})
    }
    // Layout of the current windows: redrawing an unchanged bar (e.g. unlock fires several triggers) would blank it for a frame.
    // dock: the App bar's apps, null while no gesture that is on opens it, and with Pass through taps.
    private data class Layout(val side:Int, val inset:Int, val radius:Int, val direct:Boolean, val buttons:List<Button>, val brightness:Int, val look:Pair<Int,Int>,
        val dock:List<String>?, val recent:Boolean, val above:Boolean)
    private var drawn:Layout?=null
    // Kinn's keys, and its Back, which turns while the keyboard is open.
    private var keys=listOf<Key>()
    private val back get()=keys.firstOrNull { it.button.id=="back" }
    private fun clear() {
        runCatching {wm.removeViewImmediate(root)}
        root.removeAllViews()
        panel=null
        sheet=null
        drawn=null
        keys=listOf()
        strip=null
        corners=null
        touch=null
        dock=null
        remove=null
        rest()
        reached=false
        out=true
        showing=false
    }
    // Touch areas over Kinn's keys, each reaching halfway to its neighbours and the outer ones to the bar's ends, pressing the
    // drawn key for its pill, or while Kinn is hidden its pill in pills. Presses are forwarded to Android's own buttons, so
    // holding Home starts Circle to Search with Android's own vibrations.
    private fun zones(side:Int,pills:List<View>) = LinearLayout(this).apply {
        val vertical=side!=Gravity.BOTTOM
        if(vertical) orientation=LinearLayout.VERTICAL
        keys.forEachIndexed { i,key ->
            val b=key.button
            val from=if(i==0) 0f else (keys[i-1].button.end+b.start)/2
            val to=if(i==keys.lastIndex) 1f else (b.end+keys[i+1].button.start)/2
            addView(View(context).apply {
                contentDescription=key.contentDescription
                // Haptics like Android's own buttons: a tick on touch down, and a long-press buzz only from whoever
                // handles the long press (Android's Home when forwarded), never both.
                isHapticFeedbackEnabled=false
                setOnTouchListener { v,e -> when(e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { (if(showing) key else pills[i]).isPressed=true; v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }
                    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> { key.isPressed=false; pills[i].isPressed=false } }; false }
                // Each also closes the App bar.
                setOnClickListener { snap(false); press(b) }
                setOnLongClickListener { v -> longPress(b,v) }
            }, if(vertical) LinearLayout.LayoutParams(-1,0,to-from) else LinearLayout.LayoutParams(0,-1,to-from))
        }
    }
    // Only the bar takes touches: while Kinn is shown (on) or reaches Android's bar while hidden, never when passing taps through.
    private fun touchable(on:Boolean) {
        val (side,inset)=drawn ?: return
        // Not attached yet: drawBar tries again once it is.
        val control=root.rootSurfaceControl ?: run { root.post(refresh); return }
        reached=reach
        val b=wm.currentWindowMetrics.bounds; val w=b.width(); val h=b.height()
        // An open App bar takes the whole screen, so a touch outside it only closes it (the shield in drawBar).
        control.setTouchableRegion(if(!(on || reach) || prefs.getBoolean("direct",false)) Region() else Region(when {
            opened -> Rect(0,0,w,h)
            side==Gravity.RIGHT -> Rect(w-inset,0,w,h)
            side==Gravity.LEFT -> Rect(0,0,inset,h)
            else -> Rect(0,h-inset,w,h)
        }))
        val p=root.layoutParams as LP
        if(p.flags and LP.FLAG_NOT_TOUCHABLE!=0) wm.updateViewLayout(root,p.apply { flags=flags and LP.FLAG_NOT_TOUCHABLE.inv() })
    }
    // The App bar: its row (null while off), how far it is open in px (0 to room), and whether it is open or snapping open.
    // While it shows, Kinn shows too, also where it would hide.
    private var dock:FrameLayout?=null
    private var lift=0f
    private var opened=false
    private var snap:ValueAnimator?=null
    // Remove, the drop target above Kinn's bar while an app is dragged (null while the App bar is off).
    private var remove:MaterialButton?=null
    private val room get()=if(dock==null) 0 else dp(Dock.size+Dock.pad)
    private val docked get()=swiping || opened || lift>0
    // Kinn's background (sheet) rises, the keys, their touch areas and the corners with it; the row below the keys, beyond
    // the screen's edge while closed, slides in with it, its apps fading in. Above, the keys and their touch areas stay and the
    // row comes out from behind them. At 0 the keys are back over Android's buttons (pin()).
    private fun raise(to:Float) {
        lift=to
        val layout=drawn ?: return
        val side=layout.side; val above=layout.above
        offset(side,room-to).let { (x,y) -> sheet?.run { translationX=x; translationY=y } }
        offset(side,if(above) to-room else 0f).let { (x,y) -> strip?.run { translationX=x; translationY=y } }
        offset(side,-to).let { (x,y) -> listOfNotNull(touch.takeUnless { above },corners).forEach { it.translationX=x; it.translationY=y } }
        dock?.alpha=to/room
    }
    // Opening ticks. The touchable region follows at the end, as after a slide; once closed, Kinn may hide again.
    private fun snap(open:Boolean) {
        val to=if(open) room.toFloat() else 0f
        if(open==opened && (snap?.isRunning==true || lift==to)) return
        if(open && !opened) root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        opened=open
        halt()
        snap=ValueAnimator.ofFloat(lift,to).apply {
            duration=Timing.snap
            interpolator=PathInterpolator(.2f,0f,0f,1f)
            addUpdateListener { raise(it.animatedValue as Float) }
            addListener(object:AnimatorListenerAdapter() { override fun onAnimationEnd(a:Animator) { touchable(showing); if(!open) handler.post(refresh) } })
            start()
        }
    }
    // Stops a snap without its end action.
    private fun halt() { snap?.run { removeAllListeners(); cancel() } }
    // Closed at once, for a new layout; the touchable region shrinks with it.
    private fun rest() {
        val was=opened
        halt()
        opened=false; swiping=false
        raise(0f)
        if(was) touchable(showing)
    }
    // A swipe on the bar, from the system's touch slop on, the dominant axis deciding: across it is up (towards the screen's
    // middle), along it left or right as on a bottom bar turned with the phone (on the right edge right is up, on the left edge
    // down). With Swipe off nothing is read, unless the App bar shows. An App bar that shows, or opens with swipe up, follows the
    // finger and on release snaps the way it was flung, else to the nearer end; while it shows only up and down count. Any other
    // action (flick) runs on release (Flick), and only from a swipe starting before a long press would.
    private var swiping=false
    private var flick:Gesture?=null
    private var mark=0f to 0f
    private var base=0f
    private val tracker by lazy { VelocityTracker.obtain() }
    private val config by lazy { ViewConfiguration.get(this) }
    private fun swipe(e:MotionEvent):Boolean {
        if(e.actionMasked==MotionEvent.ACTION_DOWN) { swiping=false; flick=null }
        val layout=drawn ?: return false
        if(layout.direct || (!docked && !prefs.getBoolean("swipeOn",false))) return false
        val side=layout.side
        val (across,along)=when(side) { Gravity.RIGHT -> -e.rawX to -e.rawY; Gravity.LEFT -> e.rawX to e.rawY; else -> -e.rawY to e.rawX }
        if(e.actionMasked==MotionEvent.ACTION_DOWN) { tracker.clear(); mark=across to along }
        tracker.addMovement(e)
        val d=across-mark.first
        val a=along-mark.second
        when(e.actionMasked) {
            MotionEvent.ACTION_MOVE -> if(swiping) raise((base+d).coerceIn(0f,room.toFloat())) else if(flick==null && max(abs(d),abs(a))>config.scaledTouchSlop) {
                val up=abs(d)>=abs(a)
                if(dock!=null && up && (if(d>0) lift<room && (lift>0 || action(Gesture.Up)==Action.AppBar) else lift>0)) {
                    swiping=true
                    if(lift==0f) recents()
                    halt()
                    mark=across to along
                    base=lift
                    // Kinn slides in if it was hidden.
                    drawBar()
                } else {
                    val g=if(up) Gesture.Up.takeIf { d>0 } else if(a>0) Gesture.Right else Gesture.Left
                    if(g!=null && lift==0f && action(g)!=Action.System && e.eventTime-e.downTime<ViewConfiguration.getLongPressTimeout()) flick=g
                }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                tracker.computeCurrentVelocity(1000)
                val (vAcross,vAlong)=when(side) { Gravity.RIGHT -> -tracker.xVelocity to -tracker.yVelocity; Gravity.LEFT -> tracker.xVelocity to tracker.yVelocity; else -> -tracker.yVelocity to tracker.xVelocity }
                if(swiping) {
                    swiping=false
                    snap(if(abs(vAcross)>=config.scaledMinimumFlingVelocity) vAcross>0 else lift>room/2f)
                }
                val g=flick ?: return false
                flick=null
                val (gone,speed)=when(g) { Gesture.Up -> d to vAcross; Gesture.Right -> a to vAlong; else -> -a to -vAlong }
                if(e.actionMasked==MotionEvent.ACTION_UP && (gone>=dp(Flick.reach) || speed>=dp(Flick.speed))) act(action(g),root,HapticFeedbackConstants.GESTURE_END)
                return true
            }
        }
        return swiping || flick!=null
    }
    // A tap on a free spot of the open App bar (along the bar, on screen) opens Kinn's app picker to add an app there.
    private fun add(along:Float) {
        val row=dock?.getChildAt(0) as? ViewGroup ?: return
        if(drawn?.recent!=false || dockApps().size>=Dock.most) return
        val vertical=drawn?.side!=Gravity.BOTTOM
        val at=IntArray(2)
        val i=(0 until row.childCount).map(row::getChildAt).filter { it !is Space }.count { v ->
            v.getLocationOnScreen(at)
            (if(vertical) at[1]+v.height/2 else at[0]+v.width/2)<along
        }
        snap(false)
        startActivity(Intent(this,Main::class.java).putExtra("at",i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }
    // The recent apps, read as the App bar starts to open and when the app in front changes while it is open; off the main
    // thread, as a week of usage events takes a while to read. Nothing is kept.
    private fun recents() {
        if(drawn?.recent!=true) return
        val skip=setOf(app,launcher(),packageName)
        thread { val apps=recentApps(skip); handler.post { fill(apps) } }
    }
    private fun fill(apps:List<String>) {
        val list=dock?.getChildAt(0) as? RecyclerView ?: return
        if(drawn?.recent!=true) return
        items=apps.mapNotNull { pkg -> entry(pkg)?.let { pkg to it } }.toMutableList()
        list.adapter!!.notifyDataSetChanged()
        list.invalidateItemDecorations()
    }
    // Opens an app from the App bar, which closes.
    private fun launch(pkg:String) {
        snap(false)
        packageManager.getLaunchIntentForPackage(pkg)?.let { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }
    // The App bar's row: its apps evenly spaced (a column on a side bar), each its round icon, its ripple in the button colour
    // (ink). Apps without a launcher entry are left out. Picked apps are edited in place like Pixel's dock: a long press lifts an
    // app and drags it (ItemTouchHelper) to a new place, the others making room, or onto Remove above Kinn's bar. items: its apps
    // with their launcher entries; the recent ones are filled in as it opens (fill()).
    private var items=mutableListOf<Pair<String,ActivityInfo>>()
    private fun dockRow(side:Int,apps:List<String>,recent:Boolean,ink:Int) = FrameLayout(this).apply {
        // A dragged app may leave the row.
        clipChildren=false
        clipToPadding=false
        val p=dp(Dock.pad)
        when(side) { Gravity.RIGHT -> setPadding(0,0,p,0); Gravity.LEFT -> setPadding(p,0,0,0); else -> setPadding(0,0,0,p) }
        val vertical=side!=Gravity.BOTTOM
        items=apps.mapNotNull { pkg -> entry(pkg)?.let { pkg to it } }.toMutableList()
        val list=object:RecyclerView(context) {
            // Touches between the apps are free spots (add()).
            override fun onTouchEvent(e:MotionEvent) = (e.actionMasked!=MotionEvent.ACTION_DOWN || findChildViewUnder(e.x,e.y)!=null) && super.onTouchEvent(e)
        }
        list.clipChildren=false
        // Six apps always fit, and a swipe across the row is the App bar's own.
        list.layoutManager=object:LinearLayoutManager(context,if(vertical) RecyclerView.VERTICAL else RecyclerView.HORIZONTAL,false) {
            override fun canScrollHorizontally()=false
            override fun canScrollVertically()=false
        }
        // Equal gaps between the apps and at both ends.
        list.addItemDecoration(object:RecyclerView.ItemDecoration() {
            override fun getItemOffsets(out:Rect,v:View,rv:RecyclerView,state:RecyclerView.State) {
                val n=state.itemCount
                val gap=(rv.layoutManager!!.run { if(vertical) height else width }-n*dp(Dock.slot))/(n+1)
                val end=if(rv.getChildAdapterPosition(v)==n-1) gap else 0
                when {
                    vertical -> out.set(0,gap,0,end)
                    rv.layoutDirection==View.LAYOUT_DIRECTION_RTL -> out.set(end,0,gap,0)
                    else -> out.set(gap,0,end,0)
                }
            }
        })
        // Saved as drawn too, so the preference change doesn't rebuild (and close) the App bar.
        fun save() = items.map { it.first }.let { drawn=drawn?.copy(dock=it); saveDock(it) }
        fun drop(i:Int) {
            if(i<0) return
            items.removeAt(i)
            list.adapter!!.notifyItemRemoved(i)
            list.invalidateItemDecorations()
            save()
        }
        // Remove's colours: tonal, or the error colours while a dragged app is over it.
        fun hover(target:MaterialButton,over:Boolean) {
            val c=material()
            val (fill,ink)=(if(over) M.attr.colorErrorContainer to M.attr.colorOnErrorContainer else M.attr.colorSecondaryContainer to M.attr.colorOnSecondaryContainer)
                .let { (f,i) -> MaterialColors.getColor(c,f,0) to MaterialColors.getColor(c,i,0) }
            target.backgroundTintList=ColorStateList.valueOf(fill)
            target.setTextColor(ink)
            target.iconTint=ColorStateList.valueOf(ink)
        }
        var over=false
        val drag=ItemTouchHelper(object:ItemTouchHelper.Callback() {
            // Any direction, so the app follows the finger.
            override fun getMovementFlags(rv:RecyclerView,h:RecyclerView.ViewHolder) =
                makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT,0)
            // Started by the app's own long press, so a long press never ends as a tap.
            override fun isLongPressDragEnabled()=false
            override fun onSwiped(h:RecyclerView.ViewHolder,direction:Int) {}
            override fun onMove(rv:RecyclerView,from:RecyclerView.ViewHolder,to:RecyclerView.ViewHolder):Boolean {
                val a=from.bindingAdapterPosition; val b=to.bindingAdapterPosition
                items.add(b,items.removeAt(a))
                rv.adapter!!.notifyItemMoved(a,b)
                rv.invalidateItemDecorations()
                rv.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
                return true
            }
            override fun onSelectedChanged(h:RecyclerView.ViewHolder?,state:Int) {
                super.onSelectedChanged(h,state)
                h?.itemView?.animate()?.scaleX(Dock.lift)?.scaleY(Dock.lift)
                // A dragged app passes over the bar too.
                if(h!=null) this@apply.translationZ=1f
            }
            override fun onChildDraw(c:Canvas,rv:RecyclerView,h:RecyclerView.ViewHolder,dx:Float,dy:Float,state:Int,active:Boolean) {
                super.onChildDraw(c,rv,h,dx,dy,state,active)
                val target=remove ?: return
                if(!active) return
                // Moving on from the long press shows Remove.
                if(target.visibility!=View.VISIBLE) {
                    if(hypot(dx,dy)<=config.scaledTouchSlop) return
                    hover(target,false)
                    target.visibility=View.VISIBLE
                }
                // Over Remove once the app's centre is past Remove's near edge, above the open App bar, towards the screen's middle.
                val toward=when(side) { Gravity.RIGHT -> -dx; Gravity.LEFT -> dx; else -> -dy }
                val now=toward>dp(Dock.size)/2f+dp(Dock.gap)+(drawn?.takeUnless { it.above }?.inset ?: 0)
                if(now==over) return
                over=now
                hover(target,over)
                target.performHapticFeedback(if(over) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE else HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)
            }
            // Dropped on Remove, the app goes without flying back to its place first.
            override fun getAnimationDuration(rv:RecyclerView,type:Int,dx:Float,dy:Float) = if(over) 0L else super.getAnimationDuration(rv,type,dx,dy)
            override fun clearView(rv:RecyclerView,h:RecyclerView.ViewHolder) {
                super.clearView(rv,h)
                h.itemView.animate().scaleX(1f).scaleY(1f)
                this@apply.translationZ=0f
                remove?.visibility=View.INVISIBLE
                if(over) { h.itemView.alpha=0f; drop(h.bindingAdapterPosition) } else save()
                over=false
            }
        })
        list.adapter=object:RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount()=items.size
            override fun onCreateViewHolder(parent:ViewGroup,type:Int) = object:RecyclerView.ViewHolder(LinearLayout(context).apply {
                orientation=LinearLayout.VERTICAL
                gravity=Gravity.CENTER_HORIZONTAL
                layoutParams=RecyclerView.LayoutParams(dp(Dock.slot),-2)
                // Unbounded, so it draws on Kinn's background; one slot wide, it stays inside the row and on the screen.
                background=RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(ink,0x33)),null,null).apply { radius=dp(Dock.slot)/2 }
                addView(ImageView(context))
            }) {}
            // Moves and removals don't rebind, so each view keeps its app.
            override fun onBindViewHolder(h:RecyclerView.ViewHolder,i:Int) {
                val (pkg,info)=items[i]
                val name=info.loadLabel(packageManager)
                (h.itemView as ViewGroup).run {
                    contentDescription=name
                    (getChildAt(0) as ImageView).setImageBitmap(roundIcon(info,dockIcon()))
                    setOnClickListener { launch(pkg) }
                    // Lifted for dragging while the finger stays down (not TalkBack's long press), with Android's long-press haptic.
                    if(!recent) setOnLongClickListener { if(isPressed) drag.startDrag(h); isPressed }
                }
            }
        }
        drag.attachToRecyclerView(list)
        addView(list,if(vertical) FrameLayout.LayoutParams(-2,-1,Gravity.CENTER) else FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
    }
    // Material 3 in the system's dynamic colours, for Remove.
    private fun material() = DynamicColors.wrapContextIfAvailable(ContextThemeWrapper(this,M.style.Theme_Material3_DayNight))
    private fun assist() = runCatching { startActivity(Intent(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    // Clicks Android's own button, so long presses and anything Android attaches to them work as usual.
    private fun forward(b:Button,long:Boolean):Boolean {
        val root=navBar(getWindows())?.root ?: return false
        val node=root.buttons().firstOrNull { it.viewIdResourceName?.substringAfter(":id/")==b.id }
        return node?.performAction(if(long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK)==true
    }
    // A hold closes the App bar and does what was picked for its button with Kinn's long-press buzz; one set to the App bar opens
    // it, or leaves it closed. By default (and with Long press off) it is Android's own long press: forwarded, else Home opens the
    // assistant (no app can start Circle to Search) and the rest end as a plain tap.
    private fun longPress(b:Button,v:View):Boolean {
        val action=hold(b.id)
        val shown=opened || lift>0
        snap(false)
        if(action==Action.AppBar && shown) return true
        if(action!=Action.System) return act(action,v,HapticFeedbackConstants.LONG_PRESS)
        if(forward(b,true)) return true
        if(b.id!="home") return false
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        return assist()
    }
    // Kinn's own Action (not System) with the given buzz, or the App bar snapping open (with its tick), Kinn sliding in if hidden.
    // A failed action does nothing; false when the assistant didn't start, so a hold ends as a tap.
    private fun act(action:Action,v:View,haptic:Int):Boolean {
        if(action==Action.AppBar) {
            if(dock==null) return false
            recents()
            snap(true)
            drawBar()
            return true
        }
        v.performHapticFeedback(haptic,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        if(action==Action.Assistant) return assist()
        performGlobalAction(action.global)
        // Experimental: Recents again while the first is still opening switches to the previous app on Pixels (quick switch).
        if(action==Action.Previous) handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_RECENTS) },Timing.quick)
        return true
    }
    // Android's own button when found, so it behaves exactly as Android's; else the global action for Back, Home and Recents.
    private fun press(b:Button) {
        if(forward(b,false)) return
        val action=mapOf("back" to GLOBAL_ACTION_BACK,"home" to GLOBAL_ACTION_HOME,"recent_apps" to GLOBAL_ACTION_RECENTS)[b.id] ?: return
        performGlobalAction(action)
    }
    // One full-screen, untouchable window holds Kinn's panel and touch areas. It never moves: a bar-sized window had to move to
    // the new edge on rotation, and Android animated that move across the screen.
    // Touchable only over the bar (setTouchableRegion), or the whole screen while the App bar is open; touches elsewhere
    // reach apps, and arrive here as ACTION_OUTSIDE, which starts per-frame checks for 1 s, since a tap often makes an app
    // show or hide Android's bar.
    private val root by lazy { object:FrameLayout(this) {
        override fun dispatchTouchEvent(e:MotionEvent):Boolean {
            if(e.actionMasked==MotionEvent.ACTION_OUTSIDE || e.actionMasked==MotionEvent.ACTION_DOWN) { watchUntil=SystemClock.uptimeMillis()+Timing.watch; drawBar() }
            // A tap on Kinn's Back is followed ~15 ms later by an ACTION_OUTSIDE of its own (no finger in an app): not a drag.
            val now=SystemClock.uptimeMillis()
            if(e.actionMasked==MotionEvent.ACTION_OUTSIDE && now-touchedAt>Timing.echo) outsideUntil=watchUntil
            // A touch on Kinn also ends one in an app (typing, then Kinn's Back): only a drag keeps the keyboard counted.
            if(e.actionMasked!=MotionEvent.ACTION_OUTSIDE) { touchedAt=now; outsideUntil=0L }
            return e.actionMasked!=MotionEvent.ACTION_OUTSIDE && super.dispatchTouchEvent(e)
        }
        // A swipe takes over from the keys and apps it started on (they get a cancel). Touches nothing else takes are free
        // spots of the open App bar.
        override fun onInterceptTouchEvent(e:MotionEvent) = swipe(e)
        override fun onTouchEvent(e:MotionEvent):Boolean {
            if(e.actionMasked==MotionEvent.ACTION_DOWN) return dock!=null
            val tap=!swiping && flick==null && e.actionMasked==MotionEvent.ACTION_UP && opened
            swipe(e)
            if(tap) add(if(drawn?.side==Gravity.BOTTOM) e.rawX else e.rawY)
            return true
        }
    } }
    // The panel that slides Kinn in and out (visible()): its background (sheet), the corners and, with the App bar, Remove.
    private var panel:FrameLayout?=null
    // Kinn's background: one rectangle, the bar and beyond the screen's edge the App bar's row, which it rises to show (raise()).
    private var sheet:FrameLayout?=null
    // The keys' row in it.
    private var strip:View?=null
    private fun panel() = panel ?: FrameLayout(this).also {
        // Starts untouchable: the touchable region only applies once the window is attached (see touchable()).
        if(root.parent==null) wm.addView(root,LP(-1,-1,LP.TYPE_ACCESSIBILITY_OVERLAY,LP.FLAG_NOT_FOCUSABLE or LP.FLAG_LAYOUT_IN_SCREEN or
            LP.FLAG_NOT_TOUCH_MODAL or LP.FLAG_WATCH_OUTSIDE_TOUCH or LP.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT).apply {
            setFitInsetsTypes(0)
            softInputMode=LP.SOFT_INPUT_ADJUST_NOTHING
            layoutInDisplayCutoutMode=LP.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        })
        // Slides are only a few frames long; ask for the high refresh rate instead of Android's 60 Hz default for views.
        if(Build.VERSION.SDK_INT>=35) it.requestedFrameRate=View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
        // A dragged app may leave the sheet.
        it.clipChildren=false
        root.addView(it)
        panel=it
    }
    // A view along the bar's edge, size thick; from() moves it m px off the edge.
    private fun edge(side:Int,size:Int) = (side!=Gravity.BOTTOM).let { vertical -> FrameLayout.LayoutParams(if(vertical) size else -1,if(vertical) -1 else size,side) }
    private fun FrameLayout.LayoutParams.from(side:Int,m:Int) = apply { when(side) { Gravity.RIGHT -> rightMargin=m; Gravity.LEFT -> leftMargin=m; else -> bottomMargin=m } }
    // The touch areas, and the pills for presses while Kinn is hidden; they don't slide, so with Forward they can stay over
    // Android's bar while Kinn is out of view (reach).
    private var touch:View?=null
    // Wherever Android's bar shows (not a transient one, which it reports as hidden, so swipe-to-peek stays Android's), with
    // Forward Kinn's touch areas cover it even while Kinn is hidden, so taps are forwarded and holds do their action there too.
    private var reach=false
    // The reach the touchable region was last set for.
    private var reached=false
    // Windows stay on screen and only their content slides: re-adding or hiding a window makes it wait for Android's transition.
    // Showing starts a frame or two after Android's bar, so it slides in from 35 % shown in 80 ms, decelerating, to stay
    // ahead of it (slower lets Android's bar show near the end: 125 ms leaked up to 12 % of the bar). Hiding starts after
    // Android's bar is gone, so it leaves at the calm pace on Material's accelerating curve. All follow the animator scale.
    private var showing=false
    // Kinn's panel is fully out of view: hidden and done sliding.
    private var out=true
    // A panel's translation for being d px towards (positive) or off its edge.
    private fun offset(side:Int,d:Float) = when(side) { Gravity.BOTTOM -> 0f to d; Gravity.RIGHT -> d to 0f; else -> -d to 0f }
    private fun visible(on:Boolean,side:Int,inset:Int,distance:Int) {
        if(on==showing) return
        showing=on
        out=false
        val (x,y)=offset(side,(if(on) 0 else distance).toFloat())
        // Android's bar already showing for a while (leaving the Home screen or an excluded app, the keyboard closing):
        // nothing to catch up with, so Kinn slides in calmly from fully hidden (Material's standard curve).
        val calm=on && shown && SystemClock.uptimeMillis()-shownAt>=Timing.steady
        val v=panel ?: return
        v.animate().cancel()
        if(on && !calm) { if(side==Gravity.BOTTOM) v.translationY=min(v.translationY,inset*.65f) else v.translationX=v.translationX.coerceIn(-inset*.65f,inset*.65f) }
        v.animate().setDuration(if(on && !calm) Timing.catchup else Timing.calm).setUpdateListener { pin() }
            .setInterpolator(when { calm -> PathInterpolator(.2f,0f,0f,1f); on -> DecelerateInterpolator(2.5f); else -> PathInterpolator(.3f,0f,1f,1f) })
            .translationX(x).translationY(y)
            // Touchability waits for the slide's end: a relayout mid-slide stalls it.
            .withEndAction { if(showing==on) touchable(on); if(!on && !showing) { out=true; handler.post(refresh) } }
        pin()
    }
    // After onboarding: Kinn slides in slowly, then two small poppers fire from the bar's corners.
    // Skipped while Kinn is hidden or Android's animations are off.
    fun celebrate() {
        held=false
        drawBar()
        val (side,inset)=drawn ?: return
        if(!showing || !ValueAnimator.areAnimatorsEnabled()) return
        val (x,y)=offset(side,travel().toFloat())
        val v=panel ?: return
        v.animate().cancel()
        v.translationX=x; v.translationY=y
        v.animate().setDuration(Timing.arrival).setInterpolator(PathInterpolator(.2f,0f,0f,1f)).translationX(0f).translationY(0f)
            .setUpdateListener { pin() }.withEndAction { if(showing) touchable(true); root.addView(Poppers(this,side,inset),-1,-1) }
        pin()
    }
    // Only the black slides: Kinn's icons stay where Android's are, and the bar's moving edge (its clip) uncovers them. The
    // corners blend from the screen's radius, while Kinn is out of view, to the chosen one, once in place, so a smaller
    // radius isn't cut off by the screen's own rounded corners mid-slide.
    private fun pin() {
        val bar=panel ?: return
        keys.forEach { it.translationX=-bar.translationX; it.translationY=-bar.translationY }
        // Eased in: the radius changes little while mostly out of view and settles fast as the bar arrives.
        val shown=(1-(abs(bar.translationX)+abs(bar.translationY))/travel()).coerceIn(0f,1f)
        corners?.radius=screenRadius()+(radius()-screenRadius())*shown*shown
    }
    // How far the panel moves to hide: the bar plus the corners' height.
    private fun travel()=(drawn?.inset ?: 0)+max(radius(),screenRadius())
    private var corners:Corners?=null
    // When an app hides Android's bar, its window stays in the window list for ~200 ms more, which would keep Kinn up
    // for that long. Bounded, so a transient bar that replaces it at once still shows Kinn.
    private var staleUntil=0L
    private fun drawBar() {
        val ins=wm.currentWindowMetrics.windowInsets
        val now=SystemClock.uptimeMillis()
        val was=shown
        shown=ins.isVisible(WindowInsets.Type.navigationBars())
        if(shown && !was) shownAt=now
        if(was && !shown && navWindow) { staleUntil=now+Timing.stale; handler.postAtTime(refresh,staleUntil) }
        Choreographer.getInstance().removeFrameCallback(watch)
        // Only a hidden bar is raced (swipe-to-peek); hides wait out Timing.grace anyway.
        if(live===this && !shown && now<watchUntil) Choreographer.getInstance().postFrameCallback(watch)
        // Switched off: Kinn slides out like any hide, and its window goes once it is out of view.
        val off=!prefs.getBoolean("on",true)
        if(live!==this || (off && out)) { clear(); return }
        val locked=getSystemService(KeyguardManager::class.java).isKeyguardLocked
        // Windows stay for lock and screen-off too: re-adding them on unlock waited for the whole unlock transition.
        // While typing only "Hide while typing" counts: the keyboard brings Kinn back even on the Home screen, in a hidden app or
        // in the theme it hides in.
        // The keyboard counts from its insets (they report it first when it opens). Its window outlives them by 100-250 ms
        // when it closes, but during a drag that closes it (pulling the app drawer down) the insets drop while it is still
        // on screen: if they drop right after a touch in an app, the window keeps it counted until it goes, however long the
        // drag. A tap on Kinn (its Back closing the keyboard) is no drag, so Kinn leaves with the insets.
        val open=ime
        ime=ins.isVisible(WindowInsets.Type.ime())
        if(open && !ime) dragged=now<outsideUntil
        if(!keyboard) dragged=false
        val typing=ime || keyboard && dragged
        val dark=resources.configuration.isNightModeActive
        val away=if(typing) prefs.getBoolean("typing",false)
            else (atHome && prefs.getBoolean("home",true)) || app in prefs.getStringSet("except",emptySet())!! ||
                prefs.getInt("theme",0).let { (it==1 && dark) || (it==2 && !dark) }
        val nav=ins.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        val fresh=when {
            nav.right>0 -> Gravity.RIGHT to nav.right
            nav.left>0 -> Gravity.LEFT to nav.left
            else -> Gravity.BOTTOM to nav.bottom
        }
        // Mid-rotation (unlocking into a landscape game) Android briefly reports no bar. Removing the windows then made
        // Kinn late once the bar was back, so they stay in the last layout and only hide.
        val usable=fresh.second>0 && !ins.gestures()
        val (side,inset)=drawn?.takeIf { !usable }?.let { it.side to it.inset } ?: fresh
        val ready=!off && usable && !held && !locked && getSystemService(PowerManager::class.java).isInteractive
        val want=ready && (shown || (navWindow && now>=staleUntil) || now<hintUntil) && (!away || docked)
        // Kinn leaving takes the App bar with it.
        if(!want) snap(false)
        val direct=prefs.getBoolean("direct",false)
        reach=ready && shown && !direct
        // Only a hide because Android's bar went waits out the grace time; hiding on the Home screen, in a hidden app or
        // when switched off starts at once.
        val hold=!want && showing && !away && !held && !off && (hideAt==0L || now<hideAt)
        if(hold && hideAt==0L) { hideAt=now+Timing.grace; handler.postAtTime(settle,hideAt) }
        if(!hold) hideAt=0L
        val show=want || hold
        try {
            if(!usable && drawn==null) { clear(); return }
            val r=radius()
            val layout=Layout(side,inset,r,direct,buttons(side),brightness(),colours(),
                (if(recentDock()) listOf() else dockApps()).takeIf { dockUsed() && !direct },
                recentDock(),prefs.getBoolean("appBarAbove",false))
            val rebuilt=layout!=drawn
            if(rebuilt) {
                // Only the look changed on the same edge (a settings slider, the keyboard switcher going as Kinn slides out):
                // stay in place instead of sliding in again, and let a slide under way carry on.
                val keep=(showing || !out) && drawn?.side==side && drawn?.inset==inset
                // Back is reused, so a rebuild (the keyboard switcher appearing) doesn't restart its turn.
                val bar=row(side) { b -> (back?.takeIf { it.button==b }?.also { (it.parent as? ViewGroup)?.removeView(it) } ?: Key(this,b)).also { it.tint=layout.look.second } }
                keys=(0 until bar.childCount).map { bar.getChildAt(it) }.filterIsInstance<Key>()
                dock=layout.dock?.let { dockRow(side,it,layout.recent,layout.look.second) }
                remove=dock?.takeUnless { layout.recent }?.let { MaterialButton(material()).apply {
                    setText(R.string.remove_item); setIconResource(R.drawable.ic_close); isClickable=false; isFocusable=false; visibility=View.INVISIBLE } }
                sheet=FrameLayout(this).apply {
                    setBackgroundColor(layout.look.first)
                    // A dragged app may leave it (see panel()).
                    clipChildren=false
                    dock?.let { addView(it,edge(side,room).from(side,if(layout.above) inset else 0)) }
                    // Last and filled, so above it covers the row coming out from behind it.
                    addView(bar.apply { setBackgroundColor(layout.look.first) },edge(side,inset).from(side,if(layout.above) 0 else room))
                }
                strip=bar
                corners=Corners(this,side,layout.look.first)
                // The panel is tall enough for the corners at the screen's radius too, which they start from while sliding (see pin());
                // with the App bar it is full-screen, so a dragged app is never cut off.
                val tall=max(r,screenRadius())
                panel().run {
                    removeAllViews()
                    layoutParams=edge(side,if(dock==null) tall+inset else -1)
                    addView(corners,edge(side,tall+Corners.overlap).from(side,inset-Corners.overlap))
                    remove?.let { addView(it,FrameLayout.LayoutParams(-2,-2,side or if(side==Gravity.BOTTOM) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL).from(side,inset+room+dp(Dock.gap))) }
                    // While the App bar is open the whole screen takes touches (touchable()): one beyond Kinn only closes it, like
                    // Android's menus, and never turns into a swipe.
                    if(dock!=null) addView(View(context).apply { setOnTouchListener { v,e -> if(e.actionMasked==MotionEvent.ACTION_DOWN) {
                        v.parent.requestDisallowInterceptTouchEvent(true); snap(false) }; true } },FrameLayout.LayoutParams(-1,-1).from(side,inset+room))
                    // Last, so a dragged app passes over the rest.
                    addView(sheet,edge(side,inset+room))
                }
                val pills=mutableListOf<View>()
                val ghost=row(side) { View(this).apply { background=pill(Ghost.peak).also { it.color=Ghost.colour } }.also(pills::add) }
                touch?.let(root::removeView)
                touch=FrameLayout(this).apply { addView(ghost,-1,-1); addView(zones(side,pills),-1,-1) }.also { root.addView(it,edge(side,inset)) }
                drawn=layout
                rest()
                // A new layout (a rotation) starts hidden, so Kinn slides in along the new edge instead of moving with the rotation.
                // In place the panel keeps its position, and a slide under way (the keyboard switcher appearing as Kinn slides
                // in) carries on; the touch region must follow a switch of the tap mode now, else the slide's end sets it.
                val v=panel()
                if(!keep) offset(side,travel().toFloat()).let { (x,y) -> v.translationX=x; v.translationY=y }
                pin()
                if(!keep) { showing=false; out=true } else if(v.translationX==0f && v.translationY==0f) touchable(true)
            }
            // Android's Back turns back only once the keyboard's window is gone.
            back?.point(ime || keyboard)
            visible(show,side,inset,travel())
            // Out of view nothing slides, so the touchable region follows reach (and a new layout) at once; else the slide's end sets it.
            if(out && !showing && (rebuilt || reach!=reached)) touchable(false)
        } catch(e:RuntimeException) {
            clear()
            Log.w("Kinn","Could not attach bar",e)
            Toast.makeText(this,getString(R.string.attach_failed,getString(R.string.app_name)),Toast.LENGTH_LONG).show()
        }
    }
    override fun onSharedPreferenceChanged(p:SharedPreferences?,key:String?) {
        // Slider drags write these on every step; redraw at once rather than after the debounce, or the bar lags in steps.
        if(key in listOf("radius","colours","seed","swatchMode") || listOf("brightness","buttons","bar","key").any { key?.startsWith(it)==true }) { handler.removeCallbacks(refresh); drawBar(); return }
        if(key?.startsWith("shift")==true) { keys.forEach { it.invalidate() }; return }
        schedule()
    }
    private fun schedule() {
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh,Timing.debounce)
    }
    override fun onConfigurationChanged(c:Configuration) {
        super.onConfigurationChanged(c)
        clearCache()
        schedule()
    }
    // See foreground().
    private var app:String?=null
    private var atHome=false
    private var ime=false
    private var dragged=false
    private var keyboard=false
    // Apps relayout, and report it, whenever the nav bar or the keyboard shows or hides.
    override fun onAccessibilityEvent(e:AccessibilityEvent?) {
        if(e!=null && (overview || e.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) closed(e)
        // Clicks only matter in Recents.
        if(e?.eventType==AccessibilityEvent.TYPE_VIEW_CLICKED) return
        // Window changes and app switches re-read the window list, which decides the foreground app.
        if(e?.eventType==AccessibilityEvent.TYPE_WINDOWS_CHANGED || e?.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return report()
        // Changes inside Android's bar: its keyboard switcher, accessibility or rotate button coming and going.
        if(e?.eventType==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && e.windowId==navId) { handler.removeCallbacks(reread); handler.postDelayed(reread,Timing.throttle); return }
        if(!checking) { checking=true; handler.postDelayed(check,Timing.throttle) }
    }
    // Android's own event throttle keeps only the last event of each type, which can drop an app switch, so content
    // changes (scrolling, animations) are throttled here instead.
    private var checking=false
    private val check=Runnable {
        checking=false
        if(changed()) drawBar()
    }
    // Apps closed in Recents, while the App bar shows recent apps: usage stats can't tell closing an app there from switching
    // away, so Kinn reads the launcher's cards. Pixel's launcher (Launcher3) names its state in a window state change ("Recent
    // apps"); every card (task_view) is listed, scrolled off or not, but only cards near the screen carry their app's name on
    // their snapshot. Scrolling keeps the number of cards; one card fewer is a swipe (dismiss()), its app the one name gone.
    // Clear all dismisses every app; any other click (a card, Android's buttons) leaves Recents.
    private var overview=false
    private var cardsWindow=-1
    private var seen=setOf<String>()
    private var count=0
    private var reading=false
    // Launcher apps by name, read when Recents opens (reading every label takes a while). Cards also hold frames named for
    // other things ("Selectable image"), which only this tells apart from apps.
    private var names:Map<String,String>?=null
    private fun closed(e:AccessibilityEvent) {
        if(drawn?.dock==null || drawn?.recent!=true) { overview=false; return }
        when(e.eventType) {
            // Only Recents' own window ends it (on Pixels the launcher draws Android's bar too).
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> if(e.packageName?.toString()==launcher() && (!overview || e.windowId==cardsWindow)) {
                val shown=e.text.joinToString()==launcherText("accessibility_recent_apps")
                if(shown && !overview) { cardsWindow=e.windowId; seen=setOf(); count=0; names=null; thread { labels().let { handler.post { names=it } } }; read() }
                overview=shown
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                if(e.windowId==cardsWindow && e.text.joinToString()==launcherText("recents_clear_all")) dismiss("*")
                overview=false
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if(e.windowId==cardsWindow) read()
        }
    }
    private fun read() { if(!reading) { reading=true; handler.postDelayed(scan,Timing.throttle) } }
    private val scan=Runnable {
        reading=false
        val root=getWindows().firstOrNull { it.id==cardsWindow }?.root
        if(!overview || root==null) return@Runnable
        val apps=names ?: return@Runnable read()
        val tasks=root.tasks()
        val now=tasks.flatMap { it.names() }.mapNotNull(apps::get).toSet()
        val gone=seen-now
        if(tasks.size==count-1 && gone.size==1) dismiss(gone.first())
        seen=now
        count=tasks.size
    }
    // Recents' cards (task_view_single, task_view_grouped for a split pair), and the app names on their snapshots.
    private fun AccessibilityNodeInfo.tasks():List<AccessibilityNodeInfo> =
        children().flatMap { c -> if(c.viewIdResourceName?.contains(":id/task_view")==true) listOf(c) else c.tasks() }
    private fun AccessibilityNodeInfo.names():List<String> =
        children().flatMap { c -> if(c.viewIdResourceName?.endsWith(":id/snapshot")==true) listOfNotNull(c.contentDescription?.toString()) else c.names() }
    private fun changed()=wm.currentWindowMetrics.windowInsets.let { it.isVisible(WindowInsets.Type.navigationBars())!=shown || it.isVisible(WindowInsets.Type.ime())!=ime }
    override fun onInterrupt() {}
    private fun stop() {
        if(live!==this) return
        live=null
        handler.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(watch)
        clear()
        if(sensor.parent!=null) appWm.removeViewImmediate(sensor)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        unregisterReceiver(receiver)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(display)
        contentResolver.unregisterContentObserver(light)
        getSystemService(WallpaperManager::class.java).removeOnColorsChangedListener(wallpaper)
    }
    override fun onUnbind(i:Intent?):Boolean { stop(); return super.onUnbind(i) }
    override fun onDestroy() {stop(); super.onDestroy()}
}

// Two small party poppers firing from the bar's two ends: rounded streamers arc away from the bar and inward, then drift
// down the screen and fade, and the view removes itself.
class Poppers(c:Context,private val side:Int,inset:Int): View(c) {
    private class Bit(val left:Boolean,val x:Float,val y:Float,val spin:Float,val w:Float,val h:Float,val color:Int)
    private val colors=listOf(0xFFF5532E,0xFF415F91,0xFFE8B400,0xFF8E4A63,0xFFFFFFFF).map { it.toInt() }
    private val bits=Random(7).let { r -> List(40) { i ->
        fun f(a:Float,b:Float)=a+(b-a)*r.nextFloat()
        Bit(i%2==0,c.dp(30)+f(0f,1f)*c.dp(170),c.dp(120)+f(0f,1f)*c.dp(200),f(180f,900f),f(6f,9f)*c.resources.displayMetrics.density,
            f(12f,18f)*c.resources.displayMetrics.density,colors[i%colors.size]) } }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge=c.dp(14).toFloat(); private val bottom=inset.toFloat(); private val drop=c.dp(160).toFloat(); private val flutter=c.dp(10).toFloat()
    private var t=0f
    init {
        ValueAnimator.ofFloat(0f,1f).apply {
            duration=Timing.poppers
            addUpdateListener { t=it.animatedValue as Float; invalidate() }
            addListener(object:AnimatorListenerAdapter() {
                override fun onAnimationEnd(a:Animator) { (parent as? ViewGroup)?.removeView(this@Poppers) }
            })
            start()
        }
    }
    override fun onDraw(canvas:Canvas) {
        // Up to the peak in the first 30 %, decelerating; then drifting down while fluttering, fading out towards the end.
        val rise=min(t/.3f,1f).let { 1-(1-it)*(1-it) }
        val fall=((t-.3f)/.7f).coerceIn(0f,1f)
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

package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import kotlin.math.*

// What Kinn's bar draws: Android's buttons as keys with Android's icons and press pill, laid out in a row, and the corners.

// One of the buttons on Android's navigation bar: its view id ("back", "home", "recent_apps", "ime_switcher", …), its
// spoken name, and where it sits along the bar, as fractions of the bar's length from its left or top end.
data class Button(val id:String, val name:String, val start:Float, val end:Float)

// Android's buttons as last read from its bar on this edge, kept for the next start; until then Back, Home and Recents
// at 11 % margins, as on a Pixel 11 Pro. Side bars stack keys like the native bar: Back at the bottom on the right edge.
fun Context.buttons(side:Int):List<Button> = local.getString("buttons$side",null)?.lines()?.map { it.split('\t').let { (id,name,s,e) -> Button(id,name,s.toFloat(),e.toFloat()) } }
    ?: listOf("back" to R.string.back,"home" to R.string.home,"recent_apps" to R.string.recents).let { if(side==Gravity.RIGHT) it.reversed() else it }
        .mapIndexed { pos,(id,name) -> Button(id,getString(name),.11f+pos*.26f,.11f+(pos+1)*.26f) }
fun Context.save(side:Int,list:List<Button>) =
    local.edit().putString("buttons$side",list.joinToString("\n") { listOf(it.id,it.name,it.start,it.end).joinToString("\t") }).apply()

// Android's navigation bar: the system window overlapping the bar's strip and no larger than it (the status bar and
// shade are system windows too), give or take a px: window and inset are rounded apart (at 1080 × 2410 on a 1280 px
// screen, 123 px over 122), and a window held to the strip went unseen, so the buttons were never read again.
fun Context.navBar(list:List<AccessibilityWindowInfo>):AccessibilityWindowInfo? {
    val m=getSystemService(WindowManager::class.java).currentWindowMetrics
    val ins=m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
    val b=m.bounds
    val strip=when { ins.right>0 -> Rect(b.right-ins.right,b.top,b.right,b.bottom); ins.left>0 -> Rect(b.left,b.top,b.left+ins.left,b.bottom)
        else -> Rect(b.left,b.bottom-ins.bottom,b.right,b.bottom) }
    val r=Rect()
    return list.firstOrNull { w -> w.type==AccessibilityWindowInfo.TYPE_SYSTEM &&
        w.getBoundsInScreen(r).let { Rect.intersects(r,strip) && r.width()<=strip.width()+1 && r.height()<=strip.height()+1 } }
}
fun AccessibilityNodeInfo.children()=(0 until childCount).mapNotNull { getChild(it) }
// Android's buttons: the clickable nodes in its bar, at any depth (One UI groups them in layouts accessibility reports).
fun AccessibilityNodeInfo.buttons():List<AccessibilityNodeInfo> = children().flatMap { if(it.isClickable) listOf(it) else it.buttons() }
// Android 14's own bar wraps Home in a clickable frame that has no name and does nothing; the button is inside.
val AccessibilityNodeInfo.inner get() = buttons().firstOrNull() ?: this

// Android's buttons: its bar's clickable children, saved per edge when they change (which redraws Kinn). Mid-transition
// (rotation, a new display size) they can be listed outside the bar or laid out for the other edge; only settled layouts
// count: every button inside the bar, none overlapping. False for an unsettled one, whose nodes leave the cache: the bar
// relays them out after its window changed without an event, so a cached reading stayed unsettled and the old layout stuck.
fun AccessibilityService.read(bar:AccessibilityWindowInfo):Boolean {
    // Gesture navigation's bar has at most the keyboard's buttons, which would replace the 3-button layout.
    if(gestures()) return true
    val root=bar.root ?: return false
    val r=Rect().also { bar.getBoundsInScreen(it) }
    val vertical=r.height()>r.width()
    val length=(if(vertical) r.height() else r.width()).toFloat()
    navPackage=root.packageName?.toString()
    val nodes=root.buttons()
    val list=nodes.map { n ->
        val b=Rect().also { n.getBoundsInScreen(it) }
        val (s,e)=if(vertical) (b.top-r.top) to (b.bottom-r.top) else (b.left-r.left) to (b.right-r.left)
        Button(n.viewIdResourceName?.substringAfter(":id/") ?: "",n.inner.contentDescription?.toString() ?: "",s/length,e/length)
    // A button Kinn has no icon for (One UI's voice input, from the keyboard app) stays a key without an icon, so its touch area
    // forwards to it instead of a neighbour's covering it.
    }.sortedBy { it.start }
    if(nodes.isEmpty() || nodes.any { !r.contains(Rect().also { b -> it.getBoundsInScreen(b) }) } || list.zipWithNext().any { (a,b) -> a.end>b.start }) {
        clearCachedSubtree(root)
        return false
    }
    val side=if(!vertical) Gravity.BOTTOM else if(r.left>0) Gravity.RIGHT else Gravity.LEFT
    if(list!=buttons(side)) save(side,list)
    return true
}

// Each button's icon is Android's own, from the package that draws the bar (the launcher on Pixels, SystemUI on One UI;
// Android itself for the keyboard switcher), so it follows system updates; else, for Back, Home and Recents, copies
// bundled from a Pixel. Buttons without one draw none (see read()).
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

// Kinn's handle in gesture navigation, in dp: Pixel's (SystemUI's navigation_home_handle_width and twice navigation_handle_radius),
// centred on the bar, which matched Android's on a Pixel 11 Pro to the pixel.
object Handle {
    const val id="handle"
    const val length=108
    const val thick=4
}

class Key(c:Context,val button:Button): View(c) {
    private val handle = button.id==Handle.id
    private val icon = if(handle) GradientDrawable().apply { setColor(Color.WHITE); cornerRadius=c.dp(Handle.thick)/2f } else c.navIcon(button.id)?.mutate()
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
        isFocusable = !handle
        // Like Android's, the handle is no control.
        if(handle) importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        // Pressed by the touch areas above it.
        background = c.pill()
    }
    override fun onDraw(canvas:Canvas) {
        (background as Pill).color=tint
        val icon=icon ?: return
        icon.setTint(tint)
        // Read at each draw: a brightness change only redraws the keys (BarService), it doesn't rebuild them.
        icon.alpha=255*context.brightness()/100
        // The handle fills its key along the bar.
        val thick=context.dp(Handle.thick)
        val (w,h)=when { !handle -> icon.intrinsicWidth to icon.intrinsicHeight; width>=height -> width to thick; else -> thick to height }
        // Centred as Android's ImageView does, halves up.
        val l=((width-w)/2f).roundToInt(); val t=((height-h)/2f).roundToInt()
        icon.setBounds(l,t,l+w,t+h)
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
object Ghost {
    const val colour=Color.GRAY
    const val peak=.35f
}

// A view (key) for each of Android's buttons where Android has it: Kinn's keys, or the pills for presses while it is hidden.
// zones() lays the touch areas over it.
fun Context.row(side:Int,buttons:List<Button>,key:(Button)->View):LinearLayout = object:LinearLayout(this) {
    // Placed to the pixel: weights round each part down, which added up to 2 px along the bar.
    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) = buttons.forEachIndexed { i,(_,_,start,end) ->
        val vertical=orientation==VERTICAL
        val length=if(vertical) height else width
        val from=(start*length).roundToInt(); val to=(end*length).roundToInt()
        if(vertical) getChildAt(i).layout(0,from,width,to) else getChildAt(i).layout(from,0,to,height)
    }
}.apply {
    // Android's press pill can be wider than its button; the row's own bounds still clip it, and the keys a slide uncovers (pin()).
    clipChildren=false
    outlineProvider=ViewOutlineProvider.BOUNDS
    clipToOutline=true
    if(side!=Gravity.BOTTOM) orientation = LinearLayout.VERTICAL
    buttons.forEach { addView(key(it),-1,-1) }
}

// Of Kinn's icons, in %; dimmer icons for a bar that blends in. Pref -1 follows the screen's brightness: its setting is
// linear in light, so the square root gives roughly what the brightness slider shows.
fun Context.brightness():Int {
    val b = prefs.getInt("brightness",80)
    if (b >= 0) return b
    val screen = Settings.System.getInt(contentResolver,Settings.System.SCREEN_BRIGHTNESS,255)/255f
    val span = span()
    return (span.first+(span.last-span.first)*sqrt(screen)).roundToInt()
}
// Following the screen: the icons' brightness at its lowest and at its highest.
fun Context.span() = prefs.getInt("brightnessMin",50)..prefs.getInt("brightnessMax",80)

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

// One bar corner of radius r above the bar's edge (0,0), the bar's edge inset px from the screen's edge: a cubic from
// (0,high) down the side to (wide,0) along it, with handles a and b; [high,a,b,wide], y up. A quarter circle while it reaches
// the screen's own corner (radius screen); shorter, the screen's corner would cut into it, so it starts where that corner
// starts instead and ends with radius r, at x r, or where it first fits inside that corner, about where the corner crosses
// the bar's edge plus r (Dennis, 2026-12-22). Every input moves it smoothly, so a slide or the slider never jumps.
fun corner(r:Float, inset:Float, screen:Float):FloatArray {
    if(inset+r>=screen) return floatArrayOf(r,circle*r,circle*r,r)
    // Square, or the bar still below the screen's edge: the screen's corner alone.
    if(inset<=0 || r<=0) return FloatArray(4)
    val high=screen-inset
    // The end bends with radius r wherever it ends; both are the quarter circle's at r = high.
    val a=circle*high
    val b=circle*sqrt(high*r)
    // Inside the screen's corner (to a quarter px) when it ends at x wide.
    fun fits(wide:Float) = wide>b && (1 until 24).all { i ->
        val t=i/24f; val u=1-t
        val x=3*u*t*t*(wide-b)+t*t*t*wide
        val y=inset+u*u*u*high+3*u*u*t*(high-a)
        x>=screen || y>=screen || hypot(screen-x,screen-y)<=screen+.25f
    }
    if(fits(r)) return floatArrayOf(high,a,b,r)
    var lo=r; var hi=2*screen
    repeat(30) { val m=(lo+hi)/2; if(fits(m)) hi=m else lo=m }
    return floatArrayOf(high,a,b,hi)
}
// A cubic's handle for a quarter circle, as a share of the radius.
private const val circle=.5523f

// Drawn for a bottom bar; side bars rotate the canvas so the bar edge stays at the bottom.
// radius: the corners' radius in px; inset: how far the bar's edge is from the screen's edge (BarService.pin()); screen: the
// screen's corner radius (corner()). The view reaches Corners.overlap px into the bar and fills it:
// at a fractional offset (the Dock mid-drag) both soft edges would otherwise leave a faint line between them.
// shortcut: needs an opaque bar colour (the overlap would show darker with alpha); round the offsets instead if colours get alpha.
class Corners(c:Context,val side:Int,color:Int,val screen:Float): View(c) {
    companion object { const val overlap=1 }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color=color }
    var radius = 0f
        set(v) { if(field!=v) { field=v; invalidate() } }
    var inset = 0f
        set(v) { if(field!=v) { field=v; invalidate() } }
    override fun onDraw(canvas:Canvas) {
        when(side) {
            Gravity.RIGHT -> { canvas.translate(0f,height.toFloat()); canvas.rotate(-90f) }
            Gravity.LEFT -> { canvas.translate(width.toFloat(),0f); canvas.rotate(90f) }
        }
        val vertical = side!=Gravity.BOTTOM
        val length = (if(vertical) height else width).toFloat()
        val thickness = if(vertical) width.toFloat() else height.toFloat()
        canvas.translate(0f,thickness-overlap)
        canvas.drawRect(0f,0f,length,overlap.toFloat(),paint)
        val (high,a,b,wide) = corner(min(radius,length/2),inset,screen)
        val path = Path().apply {
            moveTo(0f,0f)
            lineTo(0f,-high)
            cubicTo(0f,a-high,wide-b,0f,wide,0f)
            close()
        }
        canvas.drawPath(path,paint)
        canvas.translate(length,0f)
        canvas.scale(-1f,1f)
        canvas.drawPath(path,paint)
    }
}

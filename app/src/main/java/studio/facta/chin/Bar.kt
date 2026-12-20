package studio.facta.chin

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.graphics.*
import android.os.*
import android.provider.Settings
import android.view.*
import android.view.WindowManager.LayoutParams as LP
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.*
import kotlin.math.*

val Context.prefs get() = getSharedPreferences("chin", 0)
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
// radius: the corners' radius in px, drawn against the bar edge; negative fills the view's thickness.
class Corners(c:Context,val side:Int=Gravity.BOTTOM): View(c) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var radius = -1f
        set(v) { if(field!=v) { field=v; invalidate() } }
    override fun onDraw(canvas:Canvas) {
        when(side) {
            Gravity.RIGHT -> { canvas.translate(0f,height.toFloat()); canvas.rotate(-90f) }
            Gravity.LEFT -> { canvas.translate(width.toFloat(),0f); canvas.rotate(90f) }
        }
        val vertical = side!=Gravity.BOTTOM
        val length = (if(vertical) height else width).toFloat()
        val thickness = if(vertical) width.toFloat() else height.toFloat()
        val r = min(if(radius<0) thickness else radius, length/2)
        canvas.translate(0f,thickness-r)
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
// at 11 % margins, as on a Pixel 11 Pro.
fun Context.buttons(side:Int):List<Button> = prefs.getString("buttons$side",null)?.lines()?.map { it.split('\t').let { (id,name,s,e) -> Button(id,name,s.toFloat(),e.toFloat()) } }
    ?: order(side).mapIndexed { pos,i -> Button(listOf("back","home","recent_apps")[i],getString(listOf(R.string.back,R.string.home,R.string.recents)[i]),.11f+pos*.26f,.11f+(pos+1)*.26f) }
fun Context.save(side:Int,list:List<Button>) =
    prefs.edit().putString("buttons$side",list.joinToString("\n") { listOf(it.id,it.name,it.start,it.end).joinToString("\t") }).apply()

// Key order of the default buttons along the bar, from its top or left end: side bars stack keys like the native bar, Back
// at the bottom on the right edge and at the top on the left.
fun order(side:Int) = if(side==Gravity.RIGHT) listOf(2,1,0) else listOf(0,1,2)

// Each button's icon is Android's own, from the launcher (Android itself for the keyboard switcher), so it follows system
// updates; else, for Back, Home and Recents, copies bundled from a Pixel. Buttons Chin doesn't know get no icon.
private val icons=mapOf("back" to "ic_sysbar_back","home" to "ic_sysbar_home","recent_apps" to "ic_sysbar_recent",
    "accessibility_button" to "ic_sysbar_accessibility_button","rotate_suggestion" to "ic_sysbar_rotate_button_ccw_start_0")
private val bundled=mapOf("back" to R.drawable.nav_back,"home" to R.drawable.nav_home,"recent_apps" to R.drawable.nav_recent)
fun Context.navIcon(id:String):android.graphics.drawable.Drawable? {
    val (res,pkg)=if(id=="ime_switcher") android.content.res.Resources.getSystem() to "android"
        else packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            .let { runCatching { packageManager.getResourcesForApplication(it!!) }.getOrNull() to it }
    val name=if(id=="ime_switcher") "ic_ime_switcher" else icons[id]
    return runCatching { res!!.getDrawable(res.getIdentifier(name,"drawable",pkg).also { require(it!=0) },null) }.getOrNull()
        ?: bundled[id]?.let { getDrawable(it) }
}

class Key(c:Context,val button:Button): View(c) {
    private val icon = c.navIcon(button.id)?.mutate()?.apply { setTint(Color.WHITE); alpha=255*c.brightness()/100 }
    // While the keyboard is open Android turns Back into "hide keyboard": three quarters clockwise, so it points down, in
    // ~450 ms, and back in ~210 ms (measured on a Pixel 11 Pro; Android's animator scale applies to both).
    private var turn = 0f
    private var target = 0f
    private var spin:android.animation.ValueAnimator?=null
    fun point(down:Boolean) {
        val to=if(down) 270f else 0f
        if(to==target) return
        target=to
        spin?.cancel()
        spin=android.animation.ValueAnimator.ofFloat(turn,to).apply {
            duration=if(down) 450 else 210
            interpolator=android.view.animation.PathInterpolator(.4f,0f,.2f,1f)
            addUpdateListener { turn=it.animatedValue as Float; invalidate() }
            start()
        }
    }
    init {
        contentDescription = button.name
        isFocusable = true
        // Pressed by the touch areas above it.
        background = Pill(c.launcherDimen("key_button_ripple_max_width") ?: c.dp(95),c.dp(2))
    }
    override fun onDraw(canvas:Canvas) {
        val icon=icon ?: return
        val l=(width-icon.intrinsicWidth)/2; val t=(height-icon.intrinsicHeight)/2
        icon.setBounds(l,t,l+icon.intrinsicWidth,t+icon.intrinsicHeight)
        canvas.rotate(turn,width/2f,height/2f)
        icon.draw(canvas)
    }
}

// A dimension from the current launcher's resources, in px, or null when it has none.
fun Context.launcherDimen(name:String):Int? {
    val home=packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    return runCatching { packageManager.getResourcesForApplication(home!!).let { r ->
        r.getDimensionPixelSize(r.getIdentifier(name,"dimen",home).also { require(it!=0) }) } }.getOrNull()
}

// Android's own nav-button press (SystemUI's KeyButtonRipple): a faint white pill at the button's centre, as tall as the
// button (the bar less inset each side), growing to 1.35 times the button's length (at most max), fading out on release.
// Sizes, timings and alpha from AOSP, checked against a recording on a Pixel 11 Pro.
class Pill(private val max:Int, private val inset:Int): android.graphics.drawable.Drawable() {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE }
    private var grow=0f
    private var glow=0f
    private var pressed=false
    private var anim:android.animation.ValueAnimator?=null
    private var fade:android.animation.ValueAnimator?=null
    override fun isStateful()=true
    override fun onStateChange(state:IntArray):Boolean {
        val p=android.R.attr.state_pressed in state
        if(p==pressed) return false
        pressed=p
        if(p) {
            fade?.cancel(); anim?.cancel()
            glow=.2f
            anim=android.animation.ValueAnimator.ofFloat(0f,1.35f).apply { duration=350; interpolator=android.view.animation.PathInterpolator(0f,0f,.2f,1f)
                addUpdateListener { grow=it.animatedValue as Float; invalidateSelf() }; start() }
        } else fade=android.animation.ValueAnimator.ofFloat(glow,0f).apply { duration=450; interpolator=android.view.animation.PathInterpolator(0f,0f,.8f,1f)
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
        paint.alpha=(255*glow).toInt()
        canvas.drawRoundRect(b.exactCenterX()-w/2,b.exactCenterY()-h/2,b.exactCenterX()+w/2,b.exactCenterY()+h/2,thick/2,thick/2,paint)
    }
    override fun setAlpha(a:Int) {}
    override fun setColorFilter(f:ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

// Of Chin's icons, in %; dimmer icons for a bar that blends in. Pref -1 follows the screen's brightness: its setting is
// linear in light, so the square root gives roughly what the brightness slider shows; 20 % at the dimmest.
fun Context.brightness():Int {
    val b = prefs.getInt("brightness",100)
    if (b >= 0) return b
    val screen = Settings.System.getInt(contentResolver,Settings.System.SCREEN_BRIGHTNESS,255)/255f
    return (20+80*sqrt(screen)).roundToInt()
}

// What Chin draws: Android's buttons where Android has them. BarService.zones lays the touch areas over it.
// keep: a key to reuse for its button, so a rebuild (the keyboard switcher appearing) doesn't restart its animation.
fun Context.row(side:Int=Gravity.BOTTOM,keep:Key?=null) = LinearLayout(this).apply {
    setBackgroundColor(Color.BLACK)
    // Android's press pill can be wider than its button; the bar's own bounds still clip it.
    clipChildren=false
    if(side!=Gravity.BOTTOM) orientation = LinearLayout.VERTICAL
    fun weight(w:Float) = if(side==Gravity.BOTTOM) LinearLayout.LayoutParams(0,-1,w) else LinearLayout.LayoutParams(-1,0,w)
    var at=0f
    for(b in buttons(side)) {
        addView(Space(context),weight(b.start-at))
        addView(keep?.takeIf { it.button==b }?.also { (it.parent as? ViewGroup)?.removeView(it) } ?: Key(context,b),weight(b.end-b.start))
        at=b.end
    }
    addView(Space(context),weight(1-at))
}

class BarService: AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        var live:BarService?=null; private set
    }
    private val windows = mutableListOf<View>()
    private val handler = Handler(Looper.getMainLooper())
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private var until = 0L
    private val refresh = Runnable { drawBar() }
    private val receiver = object: BroadcastReceiver() {
        override fun onReceive(c:Context,intent:Intent) {
            drawBar()
        }
    }
    // A 90°→270° flip changes no Configuration field, so watch the display rotation too.
    // Only rotation: onDisplayChanged also fires on refresh-rate switches, which redrawing would retrigger.
    private var rotation = -1
    private val display = object: DisplayManager.DisplayListener {
        override fun onDisplayChanged(id:Int) {
            val r = getSystemService(DisplayManager::class.java).getDisplay(id)?.rotation ?: return
            if(id==Display.DEFAULT_DISPLAY && r!=rotation) { rotation=r; schedule() }
        }
        override fun onDisplayAdded(id:Int) {}
        override fun onDisplayRemoved(id:Int) {}
    }
    private var shown = true
    // The screen's brightness, for icons that follow it.
    private val light = object: android.database.ContentObserver(handler) {
        override fun onChange(self:Boolean) { if(prefs.getInt("brightness",100)<0) drawBar() }
    }
    // When Android last reported its bar shown.
    private var shownAt = 0L
    // Apps mostly show Android's bar in response to a tap and only report it ~100 ms after it slid in,
    // so for a second after each touch (seen through a 1 px window in the screen's rounded corner) check every frame.
    private var watchUntil = 0L
    private var locked = false
    // Whether Android's nav bar window is in the window list. Android reports transient bars (swipe to peek, after
    // unlock) as hidden to every app, but their window is still listed.
    private var navWindow = false
    // Pixel's Game Dashboard button reaches the window list 20–60 ms (once 200 ms) before Android's bar on the same edge
    // swipe in games, so its appearance right after a touch shows Chin early; without the bar it lapses after 500 ms.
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
    private var navId=-1
    private var navBounds:Rect?=null
    // Opening the keyboard sends a burst of changes from Android's bar, and each read takes several calls to Android
    // (up to 30 ms), which stalled Chin's animations; the buttons are read once the burst is over.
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
        if(dashboard && !hinted && now<watchUntil) { hintUntil=now+500; handler.postAtTime(refresh,hintUntil) }
        hinted=dashboard
        foreground(list)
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
        atHome=p==packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }
    // Android's buttons: its bar's clickable children, saved per edge when they change (which redraws Chin). Mid-transition
    // (rotation) they can be listed outside the bar or laid out for the other edge; only settled layouts count: every button
    // inside the bar, none overlapping.
    private fun read(bar:AccessibilityWindowInfo) {
        val root=bar.root ?: return
        val r=Rect().also { bar.getBoundsInScreen(it) }
        val vertical=r.height()>r.width()
        val length=(if(vertical) r.height() else r.width()).toFloat()
        val nodes=(0 until root.childCount).mapNotNull { root.getChild(it) }.filter { it.isClickable }
        if(nodes.isEmpty() || nodes.any { !r.contains(Rect().also { b -> it.getBoundsInScreen(b) }) }) return
        val list=nodes.map { n ->
            val b=Rect().also { n.getBoundsInScreen(it) }
            val (s,e)=if(vertical) (b.top-r.top) to (b.bottom-r.top) else (b.left-r.left) to (b.right-r.left)
            Button(n.viewIdResourceName?.substringAfter(":id/") ?: "",n.contentDescription?.toString() ?: "",s/length,e/length)
        }.sortedBy { it.start }
        if(list.zipWithNext().any { (a,b) -> a.end>b.start }) return
        val side=if(!vertical) Gravity.BOTTOM else if(r.left>0) Gravity.RIGHT else Gravity.LEFT
        if(list!=buttons(side)) save(side,list)
    }
    // Android can swap its bar for a transient one within a few frames (51 ms after unlock); hides wait briefly so
    // Chin doesn't start sliding out and back in.
    private var hideAt=0L
    private val settle=Runnable { drawBar() }
    private val watch:Choreographer.FrameCallback = Choreographer.FrameCallback { drawBar() }
    override fun onServiceConnected() {
        if(live===this) return
        live=this
        prefs.registerOnSharedPreferenceChangeListener(this)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
        getSystemService(DisplayManager::class.java).registerDisplayListener(display,handler)
        contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),false,light)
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
    fun pauseBar() {
        until=SystemClock.uptimeMillis()+15000
        drawBar()
        handler.removeCallbacks(refresh)
        handler.postAtTime(refresh,until)
    }
    // Layout of the current windows: redrawing an unchanged bar (e.g. unlock fires several triggers) would blank it for a frame.
    private var drawn:List<Any>?=null
    // Chin's keys, and its Back, which turns while the keyboard is open.
    private var keys=listOf<Key>()
    private val back get()=keys.firstOrNull { it.button.id=="back" }
    private fun clear() {
        runCatching {wm.removeViewImmediate(root)}
        root.removeAllViews()
        windows.clear()
        drawn=null
        keys=listOf()
        corners=null
        out=true
        showing=null
    }
    // Touch areas over Chin's keys, each reaching halfway to its neighbours and the outer ones to the bar's ends, pressing the
    // drawn key for its ripple. Presses are forwarded to Android's own buttons, so holding Home starts Circle to Search with
    // Android's own vibrations.
    private fun zones(bar:LinearLayout,side:Int) = LinearLayout(this).apply {
        val vertical=side!=Gravity.BOTTOM
        if(vertical) orientation=LinearLayout.VERTICAL
        val keys=(0 until bar.childCount).map { bar.getChildAt(it) }.filterIsInstance<Key>()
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
                    MotionEvent.ACTION_DOWN -> { key.isPressed=true; v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }
                    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> key.isPressed=false }; false }
                setOnClickListener { press(b) }
                // A hold that can't be forwarded ends as a plain tap, except Home, which opens the assistant.
                setOnLongClickListener { v -> forward(b,true) || (b.id=="home" && assist(v)) }
            }, if(vertical) LinearLayout.LayoutParams(-1,0,to-from) else LinearLayout.LayoutParams(0,-1,to-from))
        }
    }
    // Only the bar takes touches, and only while shown and not in "straight to Android" mode.
    private fun touchable(on:Boolean) {
        val (side,inset)=drawn?.let { (it[0] as Int) to (it[1] as Int) } ?: return
        val control=root.rootSurfaceControl ?: return
        val b=wm.currentWindowMetrics.bounds; val w=b.width(); val h=b.height()
        control.setTouchableRegion(if(!on || prefs.getBoolean("direct",false)) Region() else Region(when(side) {
            Gravity.RIGHT -> Rect(w-inset,0,w,h)
            Gravity.LEFT -> Rect(0,0,inset,h)
            else -> Rect(0,h-inset,w,h)
        }))
        val p=root.layoutParams as LP
        if(p.flags and LP.FLAG_NOT_TOUCHABLE!=0) wm.updateViewLayout(root,p.apply { flags=flags and LP.FLAG_NOT_TOUCHABLE.inv() })
    }
    // When forwarding fails a held Home can't reach Circle to Search (no app can start it), so it opens the default
    // assistant instead.
    private fun assist(v:View):Boolean {
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        return runCatching { startActivity(Intent(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }
    // Clicks Android's own button, so long presses and anything Android attaches to them work as usual.
    private fun forward(b:Button,long:Boolean):Boolean {
        val root=navBar(getWindows())?.root ?: return false
        val node=(0 until root.childCount).mapNotNull { root.getChild(it) }.firstOrNull { it.viewIdResourceName?.substringAfter(":id/")==b.id }
        return node?.performAction(if(long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK)==true
    }
    // Android's own button when found, so it behaves exactly as Android's; else the global action for Back, Home and Recents.
    private fun press(b:Button) {
        if(forward(b,false)) return
        val action=mapOf("back" to GLOBAL_ACTION_BACK,"home" to GLOBAL_ACTION_HOME,"recent_apps" to GLOBAL_ACTION_RECENTS)[b.id] ?: return
        if(!performGlobalAction(action)) pauseBar()
    }
    // One full-screen, untouchable window holds Chin's panels. It never moves: a bar-sized window had to move to the new edge
    // on rotation, and Android animated that move across the screen.
    // Touchable only over the bar (setTouchableRegion); touches elsewhere reach apps, and arrive here as ACTION_OUTSIDE,
    // which starts per-frame checks for 1 s, since a tap often makes an app show or hide Android's bar.
    private val root by lazy { object:FrameLayout(this) {
        override fun dispatchTouchEvent(e:MotionEvent):Boolean {
                if(e.actionMasked==MotionEvent.ACTION_OUTSIDE || e.actionMasked==MotionEvent.ACTION_DOWN) { watchUntil=SystemClock.uptimeMillis()+1000; drawBar() }
            return e.actionMasked!=MotionEvent.ACTION_OUTSIDE && super.dispatchTouchEvent(e)
        }
    } }
    private fun layer(i:Int,v:View,side:Int,size:Int) {
        // Starts untouchable: the touchable region only applies once the window is attached (see touchable()).
        if(root.parent==null) wm.addView(root,LP(-1,-1,LP.TYPE_ACCESSIBILITY_OVERLAY,LP.FLAG_NOT_FOCUSABLE or LP.FLAG_LAYOUT_IN_SCREEN or
            LP.FLAG_NOT_TOUCH_MODAL or LP.FLAG_WATCH_OUTSIDE_TOUCH or LP.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT).apply {
            setFitInsetsTypes(0)
            softInputMode=LP.SOFT_INPUT_ADJUST_NOTHING
            layoutInDisplayCutoutMode=LP.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        })
        val panel=windows.getOrNull(i) as FrameLayout? ?: FrameLayout(this).also {
            // Slides are only a few frames long; ask for the high refresh rate instead of Android's 60 Hz default for views.
            if(Build.VERSION.SDK_INT>=35) it.requestedFrameRate=View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            windows.add(it)
            root.addView(it)
        }
        panel.animate().cancel()
        panel.removeAllViews()
        panel.addView(v,-1,-1)
        val vertical=side!=Gravity.BOTTOM
        panel.layoutParams=FrameLayout.LayoutParams(if(vertical) size else -1,if(vertical) -1 else size,side)
    }
    // Windows stay on screen and only their content slides: re-adding or hiding a window makes it wait for Android's transition.
    // Showing starts a frame or two after Android's bar, so it slides in from 35 % shown in 80 ms, decelerating, to stay
    // ahead of it (slower lets Android's bar show near the end: 125 ms leaked up to 12 % of the bar). Hiding starts after
    // Android's bar is gone, so it leaves at the calm pace on Material's accelerating curve. All follow the animator scale.
    private var showing:Boolean?=null
    // Chin's panels are fully out of view: hidden and done sliding.
    private var out=true
    private fun visible(on:Boolean,side:Int,inset:Int,distance:Int) {
        if(on==showing) return
        val first=showing==null
        showing=on
        out=!on && first
        val d=(if(on) 0 else distance).toFloat()
        // Android's bar already showing for a while (leaving the Home screen or an excluded app, the keyboard closing):
        // nothing to catch up with, so Chin slides in calmly from fully hidden (Material's standard curve).
        val calm=on && shown && SystemClock.uptimeMillis()-shownAt>=250
        // Touchability waits for the slide's end: a relayout mid-slide stalls it.
        val touch={ if(showing==on) touchable(on) }
        windows.forEachIndexed { i,v ->
            v.animate().cancel()
            if(on && !first && !calm) { if(side==Gravity.BOTTOM) v.translationY=min(v.translationY,inset*.65f) else v.translationX=v.translationX.coerceIn(-inset*.65f,inset*.65f) }
            if(first) { if(side==Gravity.BOTTOM) v.translationY=d else v.translationX=if(side==Gravity.RIGHT) d else -d }
            else v.animate().setDuration(when { calm -> 250; on -> 80; else -> 250 }).setUpdateListener(if(i==0) { _ -> pin() } else null)
                .setInterpolator(when { calm -> android.view.animation.PathInterpolator(.2f,0f,0f,1f); on -> android.view.animation.DecelerateInterpolator(2.5f)
                    else -> android.view.animation.PathInterpolator(.3f,0f,1f,1f) })
                .apply { if(side==Gravity.BOTTOM) translationY(d) else translationX(if(side==Gravity.RIGHT) d else -d) }
                .withEndAction { if(i==0) { touch(); if(!on && showing==false) { out=true; handler.post(refresh) } } }
            if(first && i==0) touch()
        }
        pin()
    }
    // After onboarding: Chin slides in slowly, then Home beats twice and two small poppers fire from the bar's corners.
    // Skipped while Chin is hidden or Android's animations are off.
    fun celebrate() {
        val (side,inset)=drawn?.let { (it[0] as Int) to (it[1] as Int) } ?: return
        if(showing!=true || !android.animation.ValueAnimator.areAnimatorsEnabled()) return
        val d=travel().toFloat()
        windows.forEachIndexed { i,v ->
            v.animate().cancel()
            if(side==Gravity.BOTTOM) v.translationY=d else v.translationX=if(side==Gravity.RIGHT) d else -d
            v.animate().setDuration(1250).setInterpolator(android.view.animation.PathInterpolator(.2f,0f,0f,1f)).translationX(0f).translationY(0f)
                .setUpdateListener(if(i==0) { _ -> pin() } else null).withEndAction { if(i==0) { beat(); if(side==Gravity.BOTTOM) root.addView(Poppers(this,inset),-1,-1) } }
        }
        pin()
    }
    // Home's lub-dub.
    private fun beat() {
        val home=keys.firstOrNull { it.button.id=="home" } ?: return
        fun scale(p:android.util.Property<View,Float>) = android.animation.PropertyValuesHolder.ofKeyframe(p,
            *listOf(0f to 1f,.2f to 1.3f,.4f to 1f,.6f to 1.22f,1f to 1f).map { (t,v) -> android.animation.Keyframe.ofFloat(t,v) }.toTypedArray())
        android.animation.ObjectAnimator.ofPropertyValuesHolder(home,scale(View.SCALE_X),scale(View.SCALE_Y)).setDuration(700).start()
    }
    // Only the black slides: Chin's icons stay where Android's are, and the bar's moving edge (its clip) uncovers them. The
    // corners blend from the screen's radius, while Chin is out of view, to the chosen one, once in place, so a smaller
    // radius isn't cut off by the screen's own rounded corners mid-slide.
    private fun pin() {
        val bar=windows.getOrNull(0) ?: return
        keys.forEach { it.translationX=-bar.translationX; it.translationY=-bar.translationY }
        // Eased in: the radius changes little while mostly out of view and settles fast as the bar arrives.
        val shown=(1-(abs(bar.translationX)+abs(bar.translationY))/travel()).coerceIn(0f,1f)
        corners?.radius=screenRadius()+(radius()-screenRadius())*shown*shown
    }
    // How far the panels move to hide: the bar plus the corner panel's height.
    private fun travel()=(drawn?.get(1) as? Int ?: 0)+max(radius(),screenRadius())
    private var corners:Corners?=null
    // When an app hides Android's bar, its window stays in the window list for ~200 ms more, which would keep Chin up
    // for that long. Bounded, so a transient bar that replaces it at once still shows Chin.
    private var staleUntil=0L
    private fun drawBar() {
        val ins=wm.currentWindowMetrics.windowInsets
        val was=shown
        shown=ins.isVisible(WindowInsets.Type.navigationBars())
        if(shown && !was) shownAt=SystemClock.uptimeMillis()
        if(was && !shown && navWindow) { staleUntil=SystemClock.uptimeMillis()+500; handler.postAtTime(refresh,staleUntil) }
        Choreographer.getInstance().removeFrameCallback(watch)
        if(live===this && SystemClock.uptimeMillis()<watchUntil) Choreographer.getInstance().postFrameCallback(watch)
        // Switched off: Chin slides out like any hide, and its windows go once it is out of view.
        val off=!prefs.getBoolean("on",true)
        if(live!==this || (off && out)) { clear(); return }
        val now=SystemClock.uptimeMillis()
        locked=getSystemService(KeyguardManager::class.java).isKeyguardLocked
        // Windows stay for lock, screen-off and pauses too: re-adding them on unlock waited for the whole unlock transition.
        typing=ins.isVisible(WindowInsets.Type.ime())
        // While typing only "Hide while typing" counts: the keyboard brings Chin back even on the Home screen, in a hidden app or
        // in the theme it hides in.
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
        // Chin late once the bar was back, so they stay in the last layout and only hide.
        val usable=fresh.second>0 && !ins.gestures()
        val (side,inset)=drawn.takeIf { !usable && it!=null }?.let { (it[0] as Int) to (it[1] as Int) } ?: fresh
        val want=!off && usable && (shown || (navWindow && now>=staleUntil) || now<hintUntil) && !away && now>=until && !locked && getSystemService(PowerManager::class.java).isInteractive
        val hold=!want && showing==true && (hideAt==0L || now<hideAt)
        if(hold && hideAt==0L) { hideAt=now+120; handler.postAtTime(settle,hideAt) }
        if(!hold) hideAt=0L
        val show=want || hold
        try {
            if(!usable && drawn==null) { clear(); return }
            val r=radius()
            val layout=listOf(side,inset,r,prefs.getBoolean("direct",false),buttons(side),brightness())
            if(layout!=drawn) {
                // Only the look changed on the same edge (a settings slider): stay in place instead of sliding in again.
                val keep=showing==true && drawn?.take(2)==layout.take(2)
                val bar=row(side,back)
                keys=(0 until bar.childCount).map { bar.getChildAt(it) }.filterIsInstance<Key>()
                var n=0
                layer(n++,FrameLayout(this).apply { addView(bar,-1,-1); addView(zones(bar,side),-1,-1) },side,inset)
                // The corner panel also spans the bar (it ignores touches) so both slide out as one piece. It is tall enough for the
                // screen's radius too, which the corners start from while sliding (see pin()).
                val tall=max(r,screenRadius())
                corners=Corners(this,side).takeIf { tall>0 }?.also { c -> layer(n++,FrameLayout(this).apply { addView(c,
                    if(side==Gravity.BOTTOM) FrameLayout.LayoutParams(-1,tall,Gravity.TOP) else FrameLayout.LayoutParams(tall,-1,if(side==Gravity.RIGHT) Gravity.LEFT else Gravity.RIGHT)) },side,tall+inset) }
                while(windows.size>n) root.removeView(windows.removeAt(windows.size-1))
                drawn=layout
                // A new layout (a rotation) starts hidden, so Chin slides in along the new edge instead of moving with the rotation.
                val d=travel().toFloat()
                windows.forEach { if(keep) { it.translationX=0f; it.translationY=0f }
                    else if(side==Gravity.BOTTOM) { it.translationX=0f; it.translationY=d } else { it.translationY=0f; it.translationX=if(side==Gravity.RIGHT) d else -d } }
                pin()
                // In place, the touch region must follow a switch of the tap mode now; otherwise the slide-in sets it.
                if(keep) touchable(true) else showing=false
            }
            back?.point(typing)
            visible(show,side,inset,travel())
        } catch(e:RuntimeException) {
            clear()
            android.util.Log.w("Chin","Could not attach bar",e)
            Toast.makeText(this,getString(R.string.attach_failed,getString(R.string.app_name)),Toast.LENGTH_LONG).show()
        }
    }
    override fun onSharedPreferenceChanged(p:SharedPreferences?,key:String?) {
        if(key=="on") until=0L
        // Slider drags write these on every step; redraw at once rather than after the debounce, or the bar lags in steps.
        if(key=="radius" || key=="brightness" || key?.startsWith("buttons")==true) { handler.removeCallbacks(refresh); drawBar(); return }
        schedule()
    }
    private fun schedule() {
        handler.removeCallbacks(refresh)
        handler.postAtTime(refresh,max(until,SystemClock.uptimeMillis()+80))
    }
    override fun onConfigurationChanged(c:Configuration) {
        super.onConfigurationChanged(c)
        schedule()
    }
    // See foreground().
    private var app:String?=null
    private var atHome=false
    private var typing=false
    // Apps relayout, and report it, whenever the nav bar or the keyboard shows or hides.
    override fun onAccessibilityEvent(e:AccessibilityEvent?) {
        // Window changes and app switches re-read the window list, which decides the foreground app.
        if(e?.eventType==AccessibilityEvent.TYPE_WINDOWS_CHANGED || e?.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return report()
        // Changes inside Android's bar: its keyboard switcher, accessibility or rotate button coming and going.
        if(e?.eventType==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && e.windowId==navId) { handler.removeCallbacks(reread); handler.postDelayed(reread,50); return }
        if(!checking) { checking=true; handler.postDelayed(check,50) }
    }
    // Android's own event throttle keeps only the last event of each type, which can drop an app switch, so content
    // changes (scrolling, animations) are throttled here instead.
    private var checking=false
    private val check=Runnable {
        checking=false
        val ins=wm.currentWindowMetrics.windowInsets
        if(ins.isVisible(WindowInsets.Type.navigationBars())!=shown || ins.isVisible(WindowInsets.Type.ime())!=typing) drawBar()
    }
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
    }
    override fun onUnbind(i:Intent?):Boolean { stop(); return super.onUnbind(i) }
    override fun onDestroy() {stop(); super.onDestroy()}
}

// Two small party poppers firing from the bottom bar's corners: rounded streamers arc up and inward, then drift down and
// fade, and the view removes itself.
class Poppers(c:Context,inset:Int): View(c) {
    private class Bit(val left:Boolean,val x:Float,val y:Float,val spin:Float,val w:Float,val h:Float,val color:Int)
    private val colors=listOf(0xFFF5532E,0xFF415F91,0xFFE8B400,0xFF8E4A63,0xFFFFFFFF).map { it.toInt() }
    private val bits=java.util.Random(7).let { r -> List(40) { i ->
        fun f(a:Float,b:Float)=a+(b-a)*r.nextFloat()
        Bit(i%2==0,c.dp(30)+f(0f,1f)*c.dp(170),c.dp(120)+f(0f,1f)*c.dp(200),f(180f,900f),f(6f,9f)*c.resources.displayMetrics.density,
            f(12f,18f)*c.resources.displayMetrics.density,colors[i%colors.size]) } }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge=c.dp(14).toFloat(); private val bottom=inset.toFloat(); private val drop=c.dp(160).toFloat(); private val flutter=c.dp(10).toFloat()
    private var t=0f
    init {
        android.animation.ValueAnimator.ofFloat(0f,1f).apply {
            duration=3000
            addUpdateListener { t=it.animatedValue as Float; invalidate() }
            addListener(object:android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a:android.animation.Animator) { (parent as? ViewGroup)?.removeView(this@Poppers) }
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
            val x=(if(b.left) edge+b.x*rise*.8f+b.x*.2f*fall else width-edge-b.x*rise*.8f-b.x*.2f*fall)+wobble
            val y=height-bottom-b.y*rise+drop*fall*fall
            paint.color=b.color; paint.alpha=(255*(1-fall*fall*fall)).toInt()
            canvas.save(); canvas.rotate(b.spin*t,x,y)
            canvas.drawRoundRect(x-b.w/2,y-b.h/2,x+b.w/2,y+b.h/2,b.w/2,b.w/2,paint)
            canvas.restore()
        }
    }
}

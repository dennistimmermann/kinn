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
fun Context.radius():Int {
    val r = prefs.getInt("radius", -1)
    if (r >= 0) return dp(r)
    val ins = getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
    return ins.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: dp(32)
}

// Drawn for a bottom bar; side bars rotate the canvas so the bar edge stays at the bottom.
class Corners(c:Context,val side:Int=Gravity.BOTTOM): View(c) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas:Canvas) {
        when(side) {
            Gravity.RIGHT -> { canvas.translate(0f,height.toFloat()); canvas.rotate(-90f) }
            Gravity.LEFT -> { canvas.translate(width.toFloat(),0f); canvas.rotate(90f) }
        }
        val vertical = side!=Gravity.BOTTOM
        val length = (if(vertical) height else width).toFloat()
        val r = min(if(vertical) width.toFloat() else height.toFloat(), length/2)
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

// Android's own icons from the current launcher, so they follow system updates; else copies bundled from a Pixel.
fun Context.navIcon(i:Int):android.graphics.drawable.Drawable {
    val home=packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    val name=listOf("ic_sysbar_back","ic_sysbar_home","ic_sysbar_recent")[i]
    return runCatching { packageManager.getResourcesForApplication(home!!).let { r ->
        r.getDrawable(r.getIdentifier(name,"drawable",home).also { require(it!=0) },null) } }.getOrNull()
        ?: getDrawable(listOf(R.drawable.nav_back,R.drawable.nav_home,R.drawable.nav_recent)[i])!!
}

class Key(c:Context,val index:Int): View(c) {
    private val icon = c.navIcon(index).mutate().apply { setTint(Color.WHITE); alpha=255*c.brightness()/100 }
    init {
        contentDescription = listOf("Back","Home","Recents")[index]
        isFocusable = true
        // Android's buttons' look: a borderless white ripple from the key's centre (pressed by the touch areas above it).
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Color.argb(0x40,255,255,255)),null,null).apply { radius=c.dp(24) }
    }
    override fun onDraw(canvas:Canvas) {
        val l=(width-icon.intrinsicWidth)/2; val t=(height-icon.intrinsicHeight)/2
        icon.setBounds(l,t,l+icon.intrinsicWidth,t+icon.intrinsicHeight)
        icon.draw(canvas)
    }
}

// Android's own spacing, measured from its buttons and kept for the next start; until then 11 %, which matches the
// native buttons on a Pixel 11 Pro.
fun Context.margin() = prefs.getFloat("measured",11f)
// Of Chin's icons, in %; dimmer icons for a bar that blends in.
fun Context.brightness() = prefs.getInt("brightness",100)

// Key order along the bar, from its top or left end: side bars stack keys like the native bar, Back at the bottom on
// the right edge and at the top on the left.
fun order(side:Int) = if(side==Gravity.RIGHT) listOf(2,1,0) else listOf(0,1,2)

// What Chin draws; BarService.zones lays the touch areas over it.
fun Context.row(side:Int=Gravity.BOTTOM) = LinearLayout(this).apply {
    setBackgroundColor(Color.BLACK)
    if(side!=Gravity.BOTTOM) orientation = LinearLayout.VERTICAL
    val margin = margin()
    fun weight(w:Float) = if(side==Gravity.BOTTOM) LinearLayout.LayoutParams(0,-1,w) else LinearLayout.LayoutParams(-1,0,w)
    fun space() = addView(Space(context), weight(margin))
    space()
    for(i in order(side)) addView(Key(context,i), weight((100-2*margin)/3f))
    space()
}

class BarService: AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        var live:BarService?=null; private set
    }
    // Margin (%) that puts Chin's keys on Android's own; the preference change redraws the bar.
    private fun native(margin:Float) {
        if(abs(margin()-margin)>=0.2f) prefs.edit().putFloat("measured",margin).apply()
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
    // Reads the window list; never what windows contain.
    private fun report() {
        val m=wm.currentWindowMetrics
        val ins=m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        val b=m.bounds
        val strip=when { ins.right>0 -> Rect(b.right-ins.right,b.top,b.right,b.bottom); ins.left>0 -> Rect(b.left,b.top,b.left+ins.left,b.bottom)
            else -> Rect(b.left,b.bottom-ins.bottom,b.right,b.bottom) }
        val r=Rect()
        // The status bar and shade are system windows too: the nav bar is the one overlapping the strip and no larger than it.
        val list=getWindows()
        val bar=list.firstOrNull { w -> w.type==AccessibilityWindowInfo.TYPE_SYSTEM &&
            w.getBoundsInScreen(r).let { Rect.intersects(r,strip) && r.width()<=strip.width() && r.height()<=strip.height() } }
        // The Game Dashboard button: a window type accessibility has no mapping for (-1), button-sized.
        val limit=dp(64)
        val dashboard=list.any { w -> w.type==-1 && w.getBoundsInScreen(r).let { r.width()<=limit && r.height()<=limit } }
        val now=SystemClock.uptimeMillis()
        if(dashboard && !hinted && now<watchUntil) { hintUntil=now+500; handler.postAtTime(refresh,hintUntil) }
        hinted=dashboard
        foreground(list)
        navWindow=bar!=null
        if(bar==null) staleUntil=0L
        else { bar.getBoundsInScreen(r); if(r!=measured && measure(bar,r)) measured=Rect(r) }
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
    // Android's Back, Home and Recents: its bar's clickable children, in bar order. With the keyboard open Android adds its
    // keyboard switcher after Recents; the first three keep their order.
    private fun buttons(bar:AccessibilityWindowInfo,r:Rect):List<AccessibilityNodeInfo> {
        val root=bar.root ?: return emptyList()
        val vertical=r.height()>r.width()
        return (0 until root.childCount).mapNotNull { root.getChild(it) }.filter { it.isClickable }
            .sortedBy { n -> Rect().also { n.getBoundsInScreen(it) }.let { if(vertical) -it.centerY() else it.centerX() } }
    }
    private var measured:Rect?=null
    // The buttons' centres give the margin; true once measured.
    private fun measure(bar:AccessibilityWindowInfo,r:Rect):Boolean {
        val vertical=r.height()>r.width()
        val centres=buttons(bar,r).map { Rect().also { b -> it.getBoundsInScreen(b) }.let { b -> if(vertical) b.exactCenterY() else b.exactCenterX() } }.sorted()
        val length=(if(vertical) r.height() else r.width()).toFloat()
        val start=if(vertical) r.top else r.left
        // Mid-transition the window can be listed with its buttons still off screen; only settled layouts count.
        if(centres.size!=3 || centres.any { it<start || it>start+length }) return false
        val spacing=(centres[2]-centres[0])/2
        native((centres[0]-start-spacing/2)/length*100)
        return true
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
    private fun clear() {
        runCatching {wm.removeViewImmediate(root)}
        root.removeAllViews()
        windows.clear()
        drawn=null
        showing=null
    }
    // Touch areas over Chin's keys, spanning the margins too, pressing the drawn key for its ripple. Presses are forwarded
    // to Android's own buttons, so holding Home starts Circle to Search with Android's own vibrations.
    private fun zones(bar:LinearLayout,side:Int) = LinearLayout(this).apply {
        val vertical=side!=Gravity.BOTTOM
        if(vertical) orientation=LinearLayout.VERTICAL
        val m=margin(); val slot=(100-2*m)/3
        order(side).forEachIndexed { pos,i ->
            val key=bar.getChildAt(pos+1)
            val w=if(pos==1) slot else slot+m
            addView(View(context).apply {
                contentDescription=key.contentDescription
                // Haptics like Android's own buttons: a tick on touch down, and a long-press buzz only from whoever
                // handles the long press (Android's Home when forwarded), never both.
                isHapticFeedbackEnabled=false
                setOnTouchListener { v,e -> when(e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { key.isPressed=true; v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }
                    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> key.isPressed=false }; false }
                setOnClickListener { press(i) }
                // A hold that can't be forwarded ends as a plain tap, except Home, which opens the assistant.
                setOnLongClickListener { v -> forward(i,true) || (i==1 && assist(v)) }
            }, if(vertical) LinearLayout.LayoutParams(-1,0,w) else LinearLayout.LayoutParams(0,-1,w))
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
    // Clicks Android's own button (Back, Home, Recents by index), so long presses and anything Android attaches to them
    // work as usual.
    private fun forward(i:Int,long:Boolean):Boolean {
        val r=Rect()
        val bar=getWindows().firstOrNull { it.type==AccessibilityWindowInfo.TYPE_SYSTEM && it.root?.let { n -> n.childCount>=3 }==true } ?: return false
        bar.getBoundsInScreen(r)
        val keys=buttons(bar,r)
        return keys.size>=3 && keys[i].performAction(if(long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK)
    }
    // Android's own button when found, so it behaves exactly as Android's; else the global action.
    private fun press(i:Int) {
        if(forward(i,false)) return
        val action=intArrayOf(GLOBAL_ACTION_BACK,GLOBAL_ACTION_HOME,GLOBAL_ACTION_RECENTS)[i]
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
    // Showing starts a frame or two after Android's bar, so it slides in from 65 % in, decelerating, to stay ahead of it;
    // hiding slides out no faster than Android's (AOSP's 340 ms) so the bar stays covered. Both follow the animator scale.
    private var showing:Boolean?=null
    private fun visible(on:Boolean,side:Int,inset:Int,distance:Int) {
        if(on==showing) return
        val first=showing==null
        showing=on
        val d=(if(on) 0 else distance).toFloat()
        // Touchability waits for the slide's end: a relayout mid-slide stalls it.
        val touch={ if(showing==on) touchable(on) }
        windows.forEachIndexed { i,v ->
            v.animate().cancel()
            if(on && !first) { if(side==Gravity.BOTTOM) v.translationY=min(v.translationY,inset*.35f) else v.translationX=v.translationX.coerceIn(-inset*.35f,inset*.35f) }
            if(first) { if(side==Gravity.BOTTOM) v.translationY=d else v.translationX=if(side==Gravity.RIGHT) d else -d }
            else v.animate().setDuration(if(on) 80 else 340)
                .setInterpolator(if(on) android.view.animation.DecelerateInterpolator(2.5f) else android.view.animation.PathInterpolator(.4f,0f,.2f,1f))
                .apply { if(side==Gravity.BOTTOM) translationY(d) else translationX(if(side==Gravity.RIGHT) d else -d) }
                .withEndAction { if(i==0) touch() }
            if(first && i==0) touch()
        }
    }
    // When an app hides Android's bar, its window stays in the window list for ~200 ms more, which would keep Chin up
    // for that long. Bounded, so a transient bar that replaces it at once still shows Chin.
    private var staleUntil=0L
    private fun drawBar() {
        val ins=wm.currentWindowMetrics.windowInsets
        val was=shown
        shown=ins.isVisible(WindowInsets.Type.navigationBars())
        if(was && !shown && navWindow) { staleUntil=SystemClock.uptimeMillis()+500; handler.postAtTime(refresh,staleUntil) }
        Choreographer.getInstance().removeFrameCallback(watch)
        if(live===this && SystemClock.uptimeMillis()<watchUntil) Choreographer.getInstance().postFrameCallback(watch)
        if(live!==this || !prefs.getBoolean("on",true)) { clear(); return }
        val now=SystemClock.uptimeMillis()
        locked=getSystemService(KeyguardManager::class.java).isKeyguardLocked
        // Windows stay for lock, screen-off and pauses too: re-adding them on unlock waited for the whole unlock transition.
        typing=ins.isVisible(WindowInsets.Type.ime())
        // While typing only "Hide while typing" counts: the keyboard brings Chin back even on the Home screen or in a hidden app.
        val away=if(typing) prefs.getBoolean("typing",false)
            else (atHome && prefs.getBoolean("home",false)) || app in prefs.getStringSet("except",emptySet())!!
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
        val want=usable && (shown || (navWindow && now>=staleUntil) || now<hintUntil) && !away && now>=until && !locked && getSystemService(PowerManager::class.java).isInteractive
        val hold=!want && showing==true && (hideAt==0L || now<hideAt)
        if(hold && hideAt==0L) { hideAt=now+120; handler.postAtTime(settle,hideAt) }
        if(!hold) hideAt=0L
        val show=want || hold
        try {
            if(!usable && drawn==null) { clear(); return }
            val r=radius()
            val layout=listOf(side,inset,r,prefs.getBoolean("direct",false),margin(),brightness())
            if(layout!=drawn) {
                // Only the look changed on the same edge (a settings slider): stay in place instead of sliding in again.
                val keep=showing==true && drawn?.take(2)==layout.take(2)
                val bar=row(side)
                var n=0
                layer(n++,FrameLayout(this).apply { addView(bar,-1,-1); addView(zones(bar,side),-1,-1) },side,inset)
                // The corner panel also spans the bar (it ignores touches) so both slide out as one piece.
                if(r>0) layer(n++,FrameLayout(this).apply { addView(Corners(this@BarService,side),
                    if(side==Gravity.BOTTOM) FrameLayout.LayoutParams(-1,r,Gravity.TOP) else FrameLayout.LayoutParams(r,-1,if(side==Gravity.RIGHT) Gravity.LEFT else Gravity.RIGHT)) },side,r+inset)
                while(windows.size>n) root.removeView(windows.removeAt(windows.size-1))
                drawn=layout
                // A new layout (a rotation) starts hidden, so Chin slides in along the new edge instead of moving with the rotation.
                val d=(r+inset).toFloat()
                windows.forEach { if(keep) { it.translationX=0f; it.translationY=0f }
                    else if(side==Gravity.BOTTOM) { it.translationX=0f; it.translationY=d } else { it.translationY=0f; it.translationX=if(side==Gravity.RIGHT) d else -d } }
                // In place, the touch region must follow a switch of the tap mode now; otherwise the slide-in sets it.
                if(keep) touchable(true) else showing=false
            }
            visible(show,side,inset,r+inset)
        } catch(e:RuntimeException) {
            clear()
            android.util.Log.w("Chin","Could not attach bar",e)
            Toast.makeText(this,"Chin could not attach. Android navigation is still active.",Toast.LENGTH_LONG).show()
        }
    }
    override fun onSharedPreferenceChanged(p:SharedPreferences?,key:String?) {
        if(key=="on") until=0L
        // Slider drags write these on every step; redraw at once rather than after the debounce, or the bar lags in steps.
        if(key=="radius" || key=="brightness") { handler.removeCallbacks(refresh); drawBar(); return }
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
    }
    override fun onUnbind(i:Intent?):Boolean { stop(); return super.onUnbind(i) }
    override fun onDestroy() {stop(); super.onDestroy()}
}

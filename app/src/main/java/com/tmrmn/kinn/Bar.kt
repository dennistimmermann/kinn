package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityService
import android.animation.*
import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.content.*
import android.content.res.Configuration
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.graphics.*
import android.os.*
import android.provider.Settings
import android.util.Log
import android.view.*
import android.view.WindowManager.LayoutParams as LP
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.*
import kotlin.concurrent.thread
import kotlin.math.*

// BarService and its windows: when Kinn shows, sliding it in and out, laying out its keys, corners and Dock, and the
// touches on them. The other concerns sit in their own files: Keys (what the bar draws), Touch, Actions, Dock,
// Recents, Colours, Shift (burn-in protection) and Poppers.

val Context.prefs get() = getSharedPreferences("kinn", 0)
// What belongs to this phone only (consents, offered steps, Android's button layouts, apps closed in Recents, burn-in counters):
// left out of Android's backup, which takes only "kinn" (res/xml/data_extraction_rules.xml).
val Context.local get() = getSharedPreferences("local", 0)
private fun android.graphics.Insets.side() = maxOf(left,right,bottom)
// Gesture navigation still reports a navigation inset (the handle) but nothing tappable in it.
fun WindowInsets.gestures() = getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).side()>0 &&
    getInsetsIgnoringVisibility(WindowInsets.Type.tappableElement()).side()==0
fun Context.gestures() = getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets.gestures()
// Tap handling: Handled by Android (default) or by Kinn.
fun Context.byAndroid() = prefs.getBoolean("byAndroid",true)
fun Context.dp(n:Int) = (resources.displayMetrics.density*n).roundToInt()

// BarService's timings in ms, in one place; slides follow Android's animator scale, the arrival (Arrival.kt) doesn't.
object Timing {
    const val grace=120L     // a hide waits this long for a transient bar replacing Android's
    const val hint=500L      // the Game Dashboard hint lapses without Android's bar
    const val stale=500L     // at most this long, Android's bar window outlives a hide
    const val watch=1000L    // per-frame checks after a touch
    const val echo=100L      // an ACTION_OUTSIDE this soon after a touch on Kinn is Android's echo of it
    const val throttle=50L   // content-change checks, button and Recents re-reads
    const val retry=250L     // an unsettled reading of Android's buttons is tried again this soon
    const val debounce=80L   // redraw after preference and configuration changes
    // A rotation rebuilds once Android reports its bar on the new edge; this fallback covers turns whose insets never show one
    // (180°, or no bar to read), long enough that a slow report still wins.
    const val turn=250L
    const val catchup=80L    // slide-in racing Android's bar
    const val steady=250L    // Android's bar shown this long has nothing to race
    const val calm=250L      // the other slides
    const val pause=150L     // from "Let's go!" to the arrival
    const val fade=1000L     // the button fading out
    const val arrival=1600L  // Kinn's slide-in in the arrival, the build-up
    const val drop=80L       // the silence between it and the reveal, the confetti already flying
    const val reveal=arrival+drop
    const val burst=500L     // the confetti shooting up
    const val poppers=burst+2100L // then drifting down
    const val stay=1000L     // onboarding's last page stays this long after the reveal
    // Previous app's fallback: Recents again this soon is Pixel's quick switch. Pixel Launcher queues the second until
    // Recents is open (~560 ms), so a shorter gap only helps with shortened animations; 50 leaves a margin over 0 (measured).
    const val quick=50L
    // Previous app's task: not in front this long after moveTaskToFront means the task was gone; quick switch instead. Over
    // three times a cold start on the Pixel 11 Pro (Chrome resumed after ~0.3 s), so a slower phone doesn't switch twice.
    const val missed=1000L
    const val snap=250L      // the Dock snapping open or closed
}

class BarService: AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        var live:BarService?=null; private set
        // Onboarding is open: Kinn stays out of view until "Let's go!" (celebrate()), or until another app is in front than
        // Android's settings, where onboarding sends the user.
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
            if(id==Display.DEFAULT_DISPLAY) rotated()
        }
        override fun onDisplayAdded(id:Int) {}
        override fun onDisplayRemoved(id:Int) {}
    }
    // Whichever comes first, the display listener or onConfigurationChanged, starts the turn.
    private fun rotated():Boolean {
        val r=getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: return false
        if(r==rotation) return false

        rotation=r
        step()
        turn()
        return true
    }
    // Kinn's window turns with the screen at once, but its layout follows only once Android reports its bar on the new edge, so
    // for a few frames the old corners showed in the turned window. They are hidden until then (the bar stays, as Android's
    // does); the new layout slides in with its corners growing from 0 (grow, pin()). Any redraw can end the turn, Kinn's window
    // getting its new insets included (root); turnAt is the fallback.
    private var turnAt=0L
    private var grow=false
    private val fallback=Runnable { drawBar() }
    private fun turn() {
        turnAt=SystemClock.uptimeMillis()+Timing.turn
        corners?.visibility=View.INVISIBLE
        handler.removeCallbacks(fallback)
        handler.postAtTime(fallback,turnAt)
    }
    private var shown = true
    // The screen's brightness, for icons that follow it.
    private val light = object: ContentObserver(handler) {
        override fun onChange(self:Boolean) { if(prefs.getInt("brightness",80)<0) keys.forEach { it.invalidate() } }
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
    // Whether the status bar's window is listed. In gesture navigation the gesture bar's window (the launcher's) is never
    // listed, but a peek shows both transient bars: the status bar's window while the app hides it stands in for Android's bar.
    private var statusWindow = false
    // Pixel's Game Dashboard button reaches the window list 20–60 ms (once 200 ms) before Android's bar on the same edge
    // swipe in games, so its appearance right after a touch shows Kinn early; without the bar it lapses after 500 ms.
    private var hinted=false
    private var hintUntil=0L
    private var navId=-1
    private var navBounds:Rect?=null
    // Opening the keyboard sends a burst of changes from Android's bar, and each read takes several calls to Android
    // (up to 30 ms), which stalled Kinn's animations; the buttons are read once the burst is over.
    private val reread=Runnable { navBar(getWindows())?.let { unsettled=!read(it) } }
    // The last reading of Android's buttons was unsettled (read()): it is tried again after Timing.retry and with every window
    // change until one settles; after a change of display size the first reading came mid-relayout and the old layout stayed.
    private var unsettled=false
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
        val top=wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
        statusWindow=list.any { w -> w.type==AccessibilityWindowInfo.TYPE_SYSTEM && w.getBoundsInScreen(r).let { r.top==0 && r.height() in 1..top } }
        // Buttons are re-read when Android's bar window appears or moves; changes inside it arrive as content changes.
        val bounds=bar?.let { Rect().also { r -> it.getBoundsInScreen(r) } }
        if(bar==null && !statusWindow) staleUntil=0L
        if(bar!=null && (bar.id!=navId || bounds!=navBounds || unsettled)) {
            unsettled=!read(bar)
            if(unsettled) { handler.removeCallbacks(reread); handler.postDelayed(reread,Timing.retry) }
        }
        navId=bar?.id ?: -1
        navBounds=bounds
        drawBar()
    }
    // The foreground app is the owner of the topmost application window (the list is in z-order), picture-in-picture aside.
    // Read from the window list, not from events, which can arrive late from windows already gone. Its root is only
    // fetched when that window changes; a window without content yet is read on the next change.
    private var appWindow=-1
    private fun front(list:List<AccessibilityWindowInfo>) =
        list.firstOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }
    private fun foreground(list:List<AccessibilityWindowInfo>) {
        if(list.any { it.type==AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER })
            list.forEach { if(it.type==AccessibilityWindowInfo.TYPE_APPLICATION && part(it)) split+=it.task }
        val w=front(list) ?: return
        if(w.id==appWindow) return
        val p=w.root?.packageName?.toString() ?: return
        appWindow=w.id
        app=p
        atHome=p==launcher()
        if(!atHome) drawer=false
        if(p!=packageName && p!="com.android.settings") held=false
        if(!atHome) overview?.open=false
        if(opened) recents()
        val t=w.task
        if(t==target) handler.removeCallbacks(missed)
        if(atHome || p==packageName || t<0) return

        tasks.remove(t)
        tasks.addFirst(t)
        if(tasks.size>4) tasks.removeLast()
        if(!part(w)) split-=t
        split.retainAll(tasks)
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
        local.registerOnSharedPreferenceChangeListener(this)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON); addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        })
        getSystemService(DisplayManager::class.java).run { rotation=getDisplay(Display.DEFAULT_DISPLAY).rotation; registerDisplayListener(display,handler) }
        contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),false,light)
        getSystemService(WallpaperManager::class.java).addOnColorsChangedListener(wallpaper,handler)
        report()
    }
    // Opt-in ("Display over other apps"): an app overlay sits below Android's bar, so Android pushes it the bar's
    // visibility the moment it changes. Without it, touches and accessibility events trigger the checks.
    private val appWm by lazy { applicationContext.getSystemService(WindowManager::class.java) }
    private val sensor by lazy { View(this).apply { setOnApplyWindowInsetsListener { _,i -> drawBar(); i } } }
    // Starts off, so the first drawBar() attaches the sensor when Kinn is on.
    private var wasOff=true
    // removeView, not Immediate: this can run from the sensor's own insets callback.
    private fun detachSensor() { if(sensor.parent!=null) appWm.removeView(sensor) }
    fun attachSensor() {
        if(!wasOff && sensor.parent==null && Settings.canDrawOverlays(this))
            appWm.addView(sensor,LP(1,1,LP.TYPE_APPLICATION_OVERLAY,LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT).apply {alpha=0f})
    }
    // Layout of the current windows: redrawing an unchanged bar (e.g. unlock fires several triggers) would blank it for a frame.
    // dock: the Dock's apps, null while it is off or no gesture that is on opens it, with taps handled by Android and in
    // gesture navigation. gestures: gesture navigation, where the bar shows Kinn's handle and never takes touches.
    private data class Layout(val side:Int, val inset:Int, val radius:Int, val byAndroid:Boolean, val buttons:List<Button>, val look:Pair<Int,Int>,
        val dock:List<String>?, val recent:Boolean, val above:Boolean, val gestures:Boolean)
    private var drawn:Layout?=null
    // Kinn's keys, and its Back, which turns while the keyboard is open.
    private var keys=listOf<Key>()
    private val back get()=keys.firstOrNull { it.button.id=="back" }
    private fun clear() {
        interrupt()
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
        overview=null
        rest()
        reached=false
        out=true
        showing=false
    }
    // Only the bar takes touches: while Kinn is shown (on) or reaches Android's bar while hidden, never with taps handled by Android.
    // In gesture navigation the window takes no touches at all, so Android's gestures pass.
    private fun touchable(on:Boolean) {
        val layout=drawn ?: return
        val (side,inset)=layout
        // Not attached yet: drawBar tries again once it is.
        val control=root.rootSurfaceControl ?: run { root.post(refresh); return }
        reached=reach
        val b=wm.currentWindowMetrics.bounds; val w=b.width(); val h=b.height()
        // An open Dock takes the whole screen, so a touch outside it only closes it (the shield in drawBar).
        control.setTouchableRegion(if(!(on || reach) || byAndroid() || layout.gestures) Region() else Region(when {
            opened -> Rect(0,0,w,h)
            side==Gravity.RIGHT -> Rect(w-inset,0,w,h)
            side==Gravity.LEFT -> Rect(0,0,inset,h)
            else -> Rect(0,h-inset,w,h)
        }))
        val p=root.layoutParams as LP
        val flags=if(layout.gestures) p.flags or LP.FLAG_NOT_TOUCHABLE else p.flags and LP.FLAG_NOT_TOUCHABLE.inv()
        if(flags!=p.flags) wm.updateViewLayout(root,p.apply { this.flags=flags })
    }
    // The Dock: its row (null while off), how far it is open in px (0 to room), and whether it is open or snapping open.
    // While it shows, Kinn shows too, also where it would hide.
    private var dock:DockRow?=null
    private var lift=0f
    private var opened=false
    private var snap:ValueAnimator?=null
    private val room get()=if(dock==null) 0 else dp(Dock.size+Dock.pad)
    private val docked get()=dock!=null && (opened || lift>0 || swipe.dragging)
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
        pin()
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
        opened=false
        if(recogniser.isInitialized()) swipe.dragging=false
        raise(0f)
        if(was) touchable(showing)
    }
    // Swipes on the bar: read while taps are handled by Kinn and Swipe is on, or while the Dock shows, which follows the finger.
    // Made on the first touch that may be a swipe (Swipe on or the Dock there), so with neither the bar is plain taps.
    private val recogniser:Lazy<Swipe> = lazy { Swipe(this,object:Swipe.Host {
        override fun side() = drawn?.takeUnless { it.byAndroid || (!docked && !prefs.getBoolean("swipeOn",false)) }?.side
        override fun drags(open:Boolean) = dock!=null && if(open) lift<room && (lift>0 || action(Gesture.Up)==Action.Dock) else lift>0
        override fun grab():Float {
            if(lift==0f) recents()
            halt()
            val at=lift
            // Kinn slides in if it was hidden.
            drawBar()
            return at
        }
        override fun drag(to:Float) = raise(to.coerceIn(0f,room.toFloat()))
        override fun drop(open:Boolean?) = snap(open ?: (lift>room/2f))
        override fun flicks(g:Gesture) = lift==0f && action(g)!=Action.System
        override fun flick(g:Gesture) { act(action(g),root,HapticFeedbackConstants.GESTURE_END) }
    }) }
    private val swipe:Swipe by recogniser
    // The recent apps, read as the Dock starts to open and when the app in front changes while it is open; off the main
    // thread, as a week of usage events takes a while to read. Nothing is kept.
    private fun recents() {
        if(drawn?.recent!=true) return
        val skip=setOf(app,launcher(),packageName)
        thread { val apps=recentApps(skip); handler.post { dock?.fill(apps) } }
    }
    // A long press closes the Dock and does what was picked for its button with Kinn's long-press buzz; one set to the Dock opens
    // it, or leaves it closed. By default (and with Long press off) it is Android's own long press: forwarded, else Home opens the
    // assistant (no app can start Circle to Search) and the rest end as a plain tap.
    private fun onLongPress(b:Button,v:View):Boolean {
        val action=longPress(b.id)
        val shown=opened || lift>0
        snap(false)
        if(action==Action.Dock && shown) return true
        // Consumed even if it fails (no assistant), so it never ends as a tap.
        if(action!=Action.System) { act(action,v,HapticFeedbackConstants.LONG_PRESS); return true }
        if(forward(b,true)) return true
        if(b.id!="home") return false
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
        return assist()
    }
    // Kinn's own Action (not System, perform()) with the given buzz, or the Dock snapping open (with its tick), Kinn sliding
    // in if hidden.
    private fun act(action:Action,v:View,haptic:Int) {
        if(action!=Action.Dock) return perform(action,v,haptic)
        if(dock==null) return

        recents()
        snap(true)
        drawBar()
    }
    // One full-screen, untouchable window holds Kinn's panel and touch areas. It never moves: a bar-sized window had to move to
    // the new edge on rotation, and Android animated that move across the screen.
    // Touchable only over the bar (setTouchableRegion), or the whole screen while the Dock is open; touches elsewhere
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
        // Mid-turn, Kinn's window getting its new insets redraws; posted, since drawBar() may remove this window.
        override fun onApplyWindowInsets(i:WindowInsets):WindowInsets { if(turnAt!=0L) handler.post(refresh); return super.onApplyWindowInsets(i) }
        // A swipe takes over from the keys and apps it started on (they get a cancel). Touches nothing else takes are free
        // spots of the open Dock.
        override fun onInterceptTouchEvent(e:MotionEvent) = (dock!=null || prefs.getBoolean("swipeOn",false)) && swipe.track(e)
        override fun onTouchEvent(e:MotionEvent):Boolean {
            if(e.actionMasked==MotionEvent.ACTION_DOWN) return dock!=null
            val tap=!swipe.busy && e.actionMasked==MotionEvent.ACTION_UP && opened
            swipe.track(e)
            if(tap) dock?.add(if(drawn?.side==Gravity.BOTTOM) e.rawX else e.rawY)
            return true
        }
    } }
    // The panel that slides Kinn in and out (visible()): its background (sheet), the corners and, with the Dock, Remove.
    private var panel:FrameLayout?=null
    // Kinn's background: one rectangle, the bar and beyond the screen's edge the Dock's row, which it rises to show (raise()).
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
    // The touch areas, and the pills for presses while Kinn is hidden; they don't slide, so with taps handled by Kinn they can stay over
    // Android's bar while Kinn is out of view (reach).
    private var touch:View?=null
    // Wherever Android's bar shows (not a transient one, which it reports as hidden, so swipe-to-peek stays Android's), with
    // taps handled by Kinn its touch areas cover it even while Kinn is hidden, so taps are forwarded and long presses do their action there too.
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
        interrupt()
        if(on && !local.getBoolean("arrived",false) && ValueAnimator.areAnimatorsEnabled()) return arrive(side,inset)

        val (x,y)=offset(side,(if(on) 0 else distance).toFloat())
        // Android's bar already showing for a while (leaving the Home screen or a hidden app, the keyboard closing):
        // nothing to catch up with, so Kinn slides in calmly from fully hidden (Material's standard curve).
        val calm=on && shown && SystemClock.uptimeMillis()-shownAt>=Timing.steady
        val v=panel ?: return
        v.animate().cancel()
        if(on && !calm) { if(side==Gravity.BOTTOM) v.translationY=min(v.translationY,inset*.65f) else v.translationX=v.translationX.coerceIn(-inset*.65f,inset*.65f) }
        v.animate().setDuration(if(on && !calm) Timing.catchup else Timing.calm).setUpdateListener { pin() }
            .setInterpolator(when { calm -> PathInterpolator(.2f,0f,0f,1f); on -> DecelerateInterpolator(2.5f); else -> PathInterpolator(.3f,0f,1f,1f) })
            .translationX(x).translationY(y)
            // Touchability waits for the slide's end: a relayout mid-slide stalls it.
            .withEndAction { grow=false; if(showing==on) touchable(on); if(!on && !showing) { out=true; handler.post(refresh) } }
        pin()
    }
    // The arrival (Arrival.kt): Kinn slides in, speeding up, and as it lands two small poppers fire from the bar's corners,
    // the thock following after Timing.drop. Only then does it count as played ("arrived"); interrupted, it plays again next time.
    private var arriving=false
    private val reveal=Runnable { arriving=false; Arrival.knock(this); local.edit().putBoolean("arrived",true).apply() }
    private fun arrive(side:Int,inset:Int) {
        val v=panel ?: return
        arriving=true
        v.animate().cancel()
        // From right at the screen's edge, so black shows from the start.
        offset(side,inset.toFloat()).let { (x,y) -> v.translationX=x; v.translationY=y }
        v.animate().setDuration(unscaled(Timing.arrival)).setInterpolator(AccelerateInterpolator()).translationX(0f).translationY(0f)
            // The vibration with the slide's start, which waits for a window just added (Kinn turned on).
            .withStartAction { Arrival.build(this) }.setUpdateListener { pin() }.withEndAction { grow=false; touchable(true); root.addView(Poppers(this,side,inset),-1,-1); handler.postDelayed(reveal,Timing.drop) }
        pin()
    }
    // Kinn hiding, a new layout or the service going ends the arrival without its reveal.
    private fun interrupt() {
        if(!arriving) return

        arriving=false
        handler.removeCallbacks(reveal)
        panel?.animate()?.cancel()
        getSystemService(Vibrator::class.java).cancel()
    }
    // Plays the arrival now, again if need be. Returns the bar's edge, or null while Kinn is hidden or Android's animations are off.
    fun celebrate():Int? {
        held=false
        drawBar()
        // The first time, showing Kinn already started it.
        if(showing && !arriving && ValueAnimator.areAnimatorsEnabled()) drawn?.let { arrive(it.side,it.inset) }
        return drawn?.side?.takeIf { arriving }
    }
    // Only the black slides: Kinn's icons stay where Android's are, and the bar's moving edge (its clip) uncovers them. The
    // corners blend from the screen's radius, while Kinn is out of view, to the chosen one, once in place, so a smaller
    // radius isn't cut off by the screen's own rounded corners mid-slide; after a rotation they grow from 0 instead. They
    // learn where the bar's edge is, slid and raised by the Dock, so they meet the screen's corners there (corner()).
    private fun pin() {
        val bar=panel ?: return
        keys.forEach { it.translationX=-bar.translationX; it.translationY=-bar.translationY }
        val shift=abs(bar.translationX)+abs(bar.translationY)
        // Eased in: the radius changes little while mostly out of view and settles fast as the bar arrives.
        val shown=(1-shift/travel()).coerceIn(0f,1f)
        val from=if(grow) 0 else screenRadius()
        corners?.radius=from+(radius()-from)*shown*shown
        corners?.inset=(drawn?.inset ?: 0)+lift-shift
    }
    // How far the panel moves to hide: the bar plus the corners' height.
    private fun travel()=(drawn?.inset ?: 0)+max(radius(),screenRadius())
    // Gesture navigation's handle, centred along the bar.
    private fun handle(side:Int):Button {
        val b=wm.currentWindowMetrics.bounds
        val half=dp(Handle.length)/2f/(if(side==Gravity.BOTTOM) b.width() else b.height())
        return Button(Handle.id,"",.5f-half,.5f+half)
    }
    private var corners:Corners?=null
    // When an app hides Android's bar, its window stays in the window list for ~200 ms more, which would keep Kinn up
    // for that long. Bounded, so a transient bar that replaces it at once still shows Kinn.
    private var staleUntil=0L
    private fun drawBar() {
        val metrics=wm.currentWindowMetrics
        val ins=metrics.windowInsets
        val now=SystemClock.uptimeMillis()
        val was=shown
        shown=ins.isVisible(WindowInsets.Type.navigationBars())
        if(shown && !was) shownAt=now
        val listed=navWindow || ins.gestures() && statusWindow && !ins.isVisible(WindowInsets.Type.statusBars())
        if(was && !shown && listed) { staleUntil=now+Timing.stale; handler.postAtTime(refresh,staleUntil) }
        Choreographer.getInstance().removeFrameCallback(watch)
        // Only a hidden bar is raced (swipe-to-peek); hides wait out Timing.grace anyway.
        if(live===this && !shown && now<watchUntil) Choreographer.getInstance().postFrameCallback(watch)
        // Switched off, or in battery saver with "Turn off while Battery Saver is on": Kinn slides out like any hide, and its window goes
        // once it is out of view. The saver leaves the "on" pref alone, so Kinn comes back when it ends.
        val power=getSystemService(PowerManager::class.java)
        val off=!prefs.getBoolean("on",true) || prefs.getBoolean("saver",false) && power.isPowerSaveMode
        // Switched off (or in battery saver) the sensor goes too: nothing needs Android's bar then, and Android would keep
        // showing "Kinn is displaying over other apps". Only on a change, as attaching asks Android for the permission.
        if(off!=wasOff) { wasOff=off; if(off) detachSensor() else attachSensor() }
        if(live!==this || (off && out)) { clear(); return }
        val locked=getSystemService(KeyguardManager::class.java).isKeyguardLocked
        // Windows stay for lock and screen-off too: re-adding them on unlock waited for the whole unlock transition.
        // While the keyboard is open only "Hide while the keyboard is open" counts (with 3 buttons): it brings Kinn back even on the Home
        // screen, in a hidden app, in landscape or in the theme it hides in.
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
        // In gesture navigation Kinn always hides then, so Android's hide-keyboard and switcher buttons show whole (Dennis, 2026-12-22).
        val away=if(typing) ins.gestures() || prefs.getBoolean("keyboard",false)
            else (atHome && !drawer && prefs.getBoolean("home",true)) || app in prefs.getStringSet("hiddenApps",emptySet())!! ||
                prefs.getInt("theme",0).let { (it==1 && dark) || (it==2 && !dark) } ||
                prefs.getBoolean("landscape",false) && metrics.bounds.let { it.width()>it.height() }
        val nav=ins.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        val fresh=when {
            nav.right>0 -> Gravity.RIGHT to nav.right
            nav.left>0 -> Gravity.LEFT to nav.left
            else -> Gravity.BOTTOM to nav.bottom
        }
        // Mid-rotation (unlocking into a landscape game) Android briefly reports no bar. Removing the windows then made
        // Kinn late once the bar was back, so they stay in the last layout and only hide.
        val usable=fresh.second>0
        val gestures=ins.gestures()
        val (side,inset)=drawn?.takeIf { !usable }?.let { it.side to it.inset } ?: fresh
        val ready=!off && usable && !held && !locked && power.isInteractive
        val want=ready && (shown || (listed && now>=staleUntil) || now<hintUntil) && (!away || docked)
        // Kinn leaving takes the Dock with it.
        if(!want) snap(false)
        val byAndroid=byAndroid()
        reach=ready && shown && !byAndroid && !gestures
        // Only a hide because Android's bar went waits out the grace time; hiding on the Home screen, in a hidden app or
        // when switched off starts at once.
        val linger=!want && showing && !away && !held && !off && (hideAt==0L || now<hideAt)
        if(linger && hideAt==0L) { hideAt=now+Timing.grace; handler.postAtTime(settle,hideAt) }
        if(!linger) hideAt=0L
        val show=want || linger
        try {
            if(!usable && drawn==null) { clear(); return }
            val r=radius()
            // The Dock's own prefs are read only while it is there.
            val apps=if(!gestures && !byAndroid && dockUsed()) (if(recentDock()) listOf() else dockApps(false)) else null
            val layout=Layout(side,inset,r,byAndroid,if(gestures) listOf(handle(side)) else buttons(side),colours(),apps,apps!=null && recentDock(),
                apps!=null && prefs.getBoolean("dockAbove",false),gestures)
            // The turn ends with a fresh layout at the first redraw that finds Android's bar on a new edge, or after the fallback;
            // until then nothing rebuilds, so a rotation rebuilds once (again only when Android's real button layout for a new edge arrives).
            // shortcut: a turn keeping the bar's edge (180°) waits for the fallback, its insets look the same; compare displayCutout if that matters.
            val turned=turnAt!=0L && usable && (now>=turnAt || drawn?.side!=side || drawn?.inset!=inset)
            val rebuilt=if(turnAt!=0L) turned else layout!=drawn
            if(rebuilt) {
                // Only the look changed on the same edge (a settings slider, the keyboard switcher going as Kinn slides out):
                // stay in place instead of sliding in again, and let a slide under way carry on.
                val keep=!turned && (showing || !out) && drawn?.side==side && drawn?.inset==inset
                // Back is reused, so a rebuild (the keyboard switcher appearing) doesn't restart its turn.
                val bar=row(side,layout.buttons) { b -> (back?.takeIf { it.button==b }?.also { (it.parent as? ViewGroup)?.removeView(it) } ?: Key(this,b)).also { it.tint=layout.look.second } }
                keys=(0 until bar.childCount).map { bar.getChildAt(it) }.filterIsInstance<Key>()
                // A new order is saved as drawn too, so the preference change doesn't rebuild (and close) the Dock.
                dock=layout.dock?.let { DockRow(this,side,it,layout.recent,layout.look.second,if(layout.above) 0 else inset,{ snap(false) }) { apps ->
                    drawn=drawn?.copy(dock=apps); saveDock(apps) } }
                sheet=FrameLayout(this).apply {
                    setBackgroundColor(layout.look.first)
                    // A dragged app may leave it (see panel()).
                    clipChildren=false
                    dock?.let { addView(it,edge(side,room).from(side,if(layout.above) inset else 0)) }
                    // Last and filled, so above it covers the row coming out from behind it.
                    addView(bar.apply { setBackgroundColor(layout.look.first) },edge(side,inset).from(side,if(layout.above) 0 else room))
                }
                strip=bar
                corners=Corners(this,side,layout.look.first,screenRadius().toFloat())
                // The panel is tall enough for the corners at the screen's radius too, which they start from while sliding (see pin());
                // with the Dock it is full-screen, so a dragged app is never cut off.
                val tall=max(r,screenRadius())
                panel().run {
                    removeAllViews()
                    layoutParams=edge(side,if(dock==null) tall+inset else -1)
                    addView(corners,edge(side,tall+Corners.overlap).from(side,inset-Corners.overlap))
                    dock?.remove?.let { addView(it,FrameLayout.LayoutParams(-2,-2,side or if(side==Gravity.BOTTOM) Gravity.CENTER_HORIZONTAL else Gravity.CENTER_VERTICAL).from(side,inset+room+dp(Dock.gap))) }
                    // While the Dock is open the whole screen takes touches (touchable()): one beyond Kinn only closes it, like
                    // Android's menus, and never turns into a swipe.
                    if(dock!=null) addView(View(context).apply { setOnTouchListener { v,e -> if(e.actionMasked==MotionEvent.ACTION_DOWN) {
                        v.parent.requestDisallowInterceptTouchEvent(true); snap(false) }; true } },FrameLayout.LayoutParams(-1,-1).from(side,inset+room))
                    // Last, so a dragged app passes over the rest.
                    addView(sheet,edge(side,inset+room))
                }
                touch?.let(root::removeView)
                touch=null
                // In gesture navigation nothing takes touches: no touch areas, pills or long presses.
                if(!layout.gestures) {
                    val pills=mutableListOf<View>()
                    val ghost=row(side,layout.buttons) { View(this).apply { background=pill(Ghost.peak).also { it.color=Ghost.colour } }.also(pills::add) }
                    touch=FrameLayout(this).apply {
                        addView(ghost,-1,-1)
                        // A tap also closes the Dock.
                        addView(zones(side,keys,pills,{ showing },{ snap(false); press(it) }) { b,v -> onLongPress(b,v) },-1,-1)
                    }.also { root.addView(it,edge(side,inset)) }
                }
                // A switch of navigation mode changes whether the window takes touches at once, not only at the slide's end.
                val switched=drawn!=null && drawn?.gestures!=layout.gestures
                drawn=layout
                if(switched) touchable(false)
                overview=if(layout.recent) overview ?: Recents(this,handler) else null
                rest()
                // A new layout (a rotation) starts hidden, so Kinn slides in along the new edge instead of moving with the rotation.
                // In place the panel keeps its position, and a slide under way (the keyboard switcher appearing as Kinn slides
                // in) carries on; the touch region must follow a switch of the tap mode now, else the slide's end sets it.
                val v=panel()
                // A new layout drops a slide under way, which would carry it to the old layout's target.
                if(!keep) { interrupt(); v.animate().cancel(); offset(side,travel().toFloat()).let { (x,y) -> v.translationX=x; v.translationY=y } }
                if(turned) { turnAt=0L; grow=show; handler.removeCallbacks(fallback) }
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
        if(key in listOf("radius","colours","seed","swatchMode") || listOf("buttons","bar","key").any { key?.startsWith(it)==true }) { handler.removeCallbacks(refresh); drawBar(); return }
        // Only the keys draw these (Key.onDraw), so a slider step doesn't rebuild the bar and close the Dock.
        if(listOf("shift","brightness").any { key?.startsWith(it)==true }) { keys.forEach { it.invalidate() }; return }
        schedule()
    }
    private fun schedule() {
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh,Timing.debounce)
    }
    override fun onConfigurationChanged(c:Configuration) {
        super.onConfigurationChanged(c)
        clearCache()
        if(!rotated()) schedule()
    }
    // Previous app: the newest of the last app tasks (Home and Kinn left out, as quick switch skips Home) without a window on
    // screen, so neither the app in front, the other half of a split screen nor one in picture-in-picture. Tasks, not apps, as
    // with quick switch: an app's windows or deep links can each be one. Kept by foreground(); 4 covers a split pair and
    // picture-in-picture.
    private val tasks=ArrayDeque<Int>()
    // Tasks seen in a split screen: moveTaskToFront would pair them with the app in front, quick switch brings back the pair.
    // Both halves, from windows that don't fill the screen, as a closing split still lists the divider.
    private val split=mutableSetOf<Int>()
    private fun part(w:AccessibilityWindowInfo) =
        Rect().also(w::getBoundsInScreen).let { r -> wm.currentWindowMetrics.bounds.let { r.width()<it.width() || r.height()<it.height() } }
    private var target=-1
    // Straight to the task (~25 ms to the app). Without one, when the call fails, or when the task doesn't come to the front
    // within Timing.missed (Android ignores a task gone from Recents), Recents twice, Pixel's quick switch (~580 ms). Judged by
    // the target, not the app left, so returning to that app by another route meanwhile doesn't switch again.
    fun previous() {
        handler.removeCallbacks(missed)
        val list=windows
        val shown=list.map { it.task }
        target=tasks.firstOrNull { it !in shown } ?: -1
        if(target<0 || target in split || runCatching { getSystemService(ActivityManager::class.java).moveTaskToFront(target,0) }.isFailure) return quickSwitch()
        handler.postDelayed(missed,Timing.missed)
    }
    private val missed=Runnable { if(front(windows)?.task!=target) { tasks.remove(target); quickSwitch() } }
    private fun quickSwitch() {
        performGlobalAction(GLOBAL_ACTION_RECENTS)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_RECENTS) },Timing.quick)
    }
    // See foreground().
    private var app:String?=null
    private var atHome=false
    // The launcher shows its app list, which counts as an app, not the home screen (Dennis, 2026-12-23).
    private var drawer=false
    private var ime=false
    private var dragged=false
    private var keyboard=false
    // Apps relayout, and report it, whenever the nav bar or the keyboard shows or hides.
    override fun onAccessibilityEvent(e:AccessibilityEvent?) {
        overview?.let { o -> if(e!=null && (o.open || e.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) o.event(e,Setup.consented(this,Step.Bar)) }
        // Clicks only matter in Recents.
        if(e?.eventType==AccessibilityEvent.TYPE_VIEW_CLICKED) return
        // Pixel's launcher (Launcher3) names its state in a window state change; other launchers leave drawer false.
        if(e?.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.packageName?.toString()==launcher()) when(e.text.joinToString()) {
            launcherText("all_apps_button_label") -> drawer=true
            launcherText("home_screen"),launcherText("accessibility_recent_apps") -> drawer=false
        }
        // Window changes and app switches re-read the window list, which decides the foreground app.
        if(e?.eventType==AccessibilityEvent.TYPE_WINDOWS_CHANGED || e?.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return report()
        // Changes inside Android's bar: its keyboard switcher, accessibility or rotate button coming and going.
        if(e?.eventType==AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && e.windowId==navId && drawn?.gestures!=true) { handler.removeCallbacks(reread); handler.postDelayed(reread,Timing.throttle); return }
        if(!checking) { checking=true; handler.postDelayed(check,Timing.throttle) }
    }
    // Android's own event throttle keeps only the last event of each type, which can drop an app switch, so content
    // changes (scrolling, animations) are throttled here instead.
    private var checking=false
    private val check=Runnable {
        checking=false
        if(changed()) drawBar()
    }
    // Watches Android's Recents for apps closed there (Recents), only while the Dock shows recent apps.
    // Only the watcher needs clicks (Recents' Clear all), so they're subscribed while it exists, not from every app always.
    private var overview:Recents?=null
        set(v) {
            if((field==null)!=(v==null)) runCatching { serviceInfo=serviceInfo.apply {
                eventTypes=if(v!=null) eventTypes or AccessibilityEvent.TYPE_VIEW_CLICKED else eventTypes and AccessibilityEvent.TYPE_VIEW_CLICKED.inv() } }
            field=v
        }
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
        local.unregisterOnSharedPreferenceChangeListener(this)
        unregisterReceiver(receiver)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(display)
        contentResolver.unregisterContentObserver(light)
        getSystemService(WallpaperManager::class.java).removeOnColorsChangedListener(wallpaper)
    }
    override fun onUnbind(i:Intent?):Boolean { stop(); return super.onUnbind(i) }
    override fun onDestroy() {stop(); super.onDestroy()}
}

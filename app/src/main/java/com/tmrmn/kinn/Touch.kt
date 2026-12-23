package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.max

// A swipe that runs an action (not the Dock's, which follows the finger) takes the touch from the key once it went this many
// touch slops (Android's own, so it follows the device's configuration; 3 ≈ 24 dp on a Pixel) or this fast (dp/s) its way, and runs on release if it still is: past the touch slop alone a tap or a long press
// drifting a little would trigger it, or end as nothing.
object Flick {
    const val reach=3
    const val speed=1000
}

// Across and along the bar on side: across is up (towards the screen's middle), along is left to right as on a bottom bar
// turned with the phone (on the right edge right is up, on the left edge down).
fun axes(side:Int,x:Float,y:Float) = when(side) { Gravity.RIGHT -> -x to -y; Gravity.LEFT -> x to y; else -> -y to x }

// A swipe on the bar, from the system's touch slop on, the dominant axis deciding (axes()). The Dock (Host) follows the
// finger when it shows, or opens with swipe up, and on release snaps the way it was flung, else to the nearer end; while it
// shows only up and down count. Any other action (flick) runs on release (Flick), and only from a swipe taking the touch before
// a long press would; until it takes it the key keeps it, so a tap drifting sideways stays a tap.
class Swipe(private val c:Context, private val host:Host) {
    interface Host {
        // The bar's edge while swipes are read, else null.
        fun side():Int?
        // The Dock: whether a swipe up (open) or down may drag it; grab() starts a drag and returns how far it is open,
        // drag() moves it, drop() lets go, flung open or closed (null when not flung).
        fun drags(open:Boolean):Boolean
        fun grab():Float
        fun drag(to:Float)
        fun drop(open:Boolean?)
        // Whether a swipe its way runs g's action, and running it.
        fun flicks(g:Gesture):Boolean
        fun flick(g:Gesture)
    }

    // Dragging the Dock.
    var dragging=false
    // The flick's direction once past the touch slop, and whether it took the touch (went Flick.reach or Flick.speed its way).
    private var flick:Gesture?=null
    private var flung=false
    // Taken by a drag or a flick.
    val busy get()=dragging || flung
    private var mark=0f to 0f
    private var base=0f
    private val tracker=VelocityTracker.obtain()
    private val config=ViewConfiguration.get(c)

    // A touch on the bar; true while the swipe takes it.
    fun track(e:MotionEvent):Boolean {
        if(e.actionMasked==MotionEvent.ACTION_DOWN) { dragging=false; flick=null; flung=false }
        val side=host.side() ?: return false

        val (across,along)=axes(side,e.rawX,e.rawY)
        if(e.actionMasked==MotionEvent.ACTION_DOWN) { tracker.clear(); mark=across to along }
        tracker.addMovement(e)
        val d=across-mark.first
        val a=along-mark.second
        val early=e.eventTime-e.downTime<ViewConfiguration.getLongPressTimeout()
        fun far(g:Gesture):Boolean {
            tracker.computeCurrentVelocity(1000)
            val (vAcross,vAlong)=axes(side,tracker.xVelocity,tracker.yVelocity)
            val (gone,speed)=when(g) { Gesture.Up -> d to vAcross; Gesture.Right -> a to vAlong; else -> -a to -vAlong }
            return gone>=Flick.reach*config.scaledTouchSlop || speed>=c.dp(Flick.speed)
        }
        when(e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if(dragging) host.drag(base+d) else if(flick==null && max(abs(d),abs(a))>config.scaledTouchSlop) {
                    val up=abs(d)>=abs(a)
                    if(up && host.drags(d>0)) {
                        dragging=true
                        mark=across to along
                        base=host.grab()
                    } else {
                        val g=if(up) Gesture.Up.takeIf { d>0 } else if(a>0) Gesture.Right else Gesture.Left
                        if(g!=null && host.flicks(g) && early) flick=g
                    }
                }
                flick?.let { if(!flung && early) flung=far(it) }
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                tracker.computeCurrentVelocity(1000)
                val vAcross=axes(side,tracker.xVelocity,tracker.yVelocity).first
                if(dragging) {
                    dragging=false
                    host.drop(if(abs(vAcross)>=config.scaledMinimumFlingVelocity) vAcross>0 else null)
                }
                val g=flick ?: return false
                flick=null
                // Taken now if not before, so the key gets a cancel; short of it the key's tap goes ahead.
                val run=e.actionMasked==MotionEvent.ACTION_UP && (flung || early) && far(g)
                if(run) host.flick(g)
                return (flung || run).also { flung=false }
            }
        }
        return busy
    }
}

// Touch areas over Kinn's keys, each reaching halfway to its neighbours and the outer ones to the bar's ends, pressing the
// drawn key for its pill while Kinn shows (shown), else its pill in pills. Taps and long presses go to tap and longPress, which
// forward them to Android's own buttons, so a long press on Home starts Circle to Search with Android's own vibrations.
fun Context.zones(side:Int,keys:List<Key>,pills:List<View>,shown:()->Boolean,tap:(Button)->Unit,longPress:(Button,View)->Boolean) = LinearLayout(this).apply {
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
                MotionEvent.ACTION_DOWN -> { (if(shown()) key else pills[i]).isPressed=true; v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING) }
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> { key.isPressed=false; pills[i].isPressed=false } }; false }
            setOnClickListener { tap(b) }
            setOnLongClickListener { v -> longPress(b,v) }
        }, if(vertical) LinearLayout.LayoutParams(-1,0,to-from) else LinearLayout.LayoutParams(0,-1,to-from))
    }
}

// Clicks Android's own button, so long presses and anything Android attaches to them work as usual.
fun AccessibilityService.forward(b:Button,long:Boolean):Boolean {
    val root=navBar(getWindows())?.root ?: return false
    // A button without a view id (read() keeps those as "") by its name.
    val node=root.buttons().firstOrNull { n -> (n.viewIdResourceName?.substringAfter(":id/") ?: "").let { it==b.id && (it!="" || n.inner.contentDescription?.toString()==b.name) } }
    return node?.inner?.performAction(if(long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK)==true
}
// Android's own button when found, so it behaves exactly as Android's; else the global action for Back, Home and Recents.
fun AccessibilityService.press(b:Button) {
    if(forward(b,false)) return
    val action=mapOf("back" to AccessibilityService.GLOBAL_ACTION_BACK,"home" to AccessibilityService.GLOBAL_ACTION_HOME,
        "recent_apps" to AccessibilityService.GLOBAL_ACTION_RECENTS)[b.id] ?: return
    performGlobalAction(action)
}

package studio.facta.chin

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.*
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.graphics.*
import android.os.*
import android.view.*
import android.view.WindowManager.LayoutParams as LP
import android.view.accessibility.AccessibilityEvent
import android.widget.*
import kotlin.math.*

val Context.prefs get() = getSharedPreferences("chin", 0)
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

class Key(c:Context,val index:Int): View(c) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {color=Color.WHITE}
    init {
        contentDescription = listOf("Back","Home","Recents")[index]
        isFocusable = true
        setBackgroundResource(android.R.drawable.list_selector_background)
    }
    override fun onDraw(canvas:Canvas) {
        val r = min(context.dp(context.prefs.getInt("icon",16))/2f,height*.38f)
        canvas.translate(width/2f,height/2f)
        when(index) {
            0 -> canvas.drawPath(Path().apply {
                moveTo(-r*.96f,0f); lineTo(r*.7f,-r); lineTo(r*.7f,r); close()
            },p)
            1 -> canvas.drawCircle(0f,0f,r,p)
            else -> canvas.drawRoundRect(-r,-r,r,r,r*.18f,r*.18f,p)
        }
    }
}

// Side bars stack keys like the native bar: Back at the bottom on the right edge, at the top on the left.
fun Context.row(service:BarService?=null,side:Int=Gravity.BOTTOM) = LinearLayout(this).apply {
    setBackgroundColor(Color.BLACK)
    if(side!=Gravity.BOTTOM) orientation = LinearLayout.VERTICAL
    val margin = prefs.getInt("margin",11)
    fun weight(w:Float) = if(side==Gravity.BOTTOM) LinearLayout.LayoutParams(0,-1,w) else LinearLayout.LayoutParams(-1,0,w)
    fun space() = addView(Space(context), weight(margin.toFloat()))
    space()
    for(i in if(side==Gravity.RIGHT) 2 downTo 0 else 0..2) {
        val key = Key(context,i)
        if(service!=null) {
            key.isHapticFeedbackEnabled = prefs.getBoolean("buzz",true)
            key.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                val action = intArrayOf(AccessibilityService.GLOBAL_ACTION_BACK,
                    AccessibilityService.GLOBAL_ACTION_HOME,AccessibilityService.GLOBAL_ACTION_RECENTS)[i]
                if(!service.performGlobalAction(action)) service.pauseBar()
            }
            if(i==2) key.setOnLongClickListener {service.pauseBar(); true}
        }
        addView(key, weight((100-2*margin)/3f))
    }
    space()
}

class BarService: AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object { var live:BarService?=null; private set }
    private val windows = mutableListOf<View>()
    private val handler = Handler(Looper.getMainLooper())
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private var until = 0L
    private val refresh = Runnable { drawBar() }
    private val receiver = object: BroadcastReceiver() {
        override fun onReceive(c:Context,intent:Intent) {
            if(intent.action==Intent.ACTION_SCREEN_OFF) clear() else drawBar()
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
    private val watch:Choreographer.FrameCallback = Choreographer.FrameCallback { drawBar() }
    private val touches by lazy { View(this).apply {
        setOnTouchListener { _,_ -> watchUntil=SystemClock.uptimeMillis()+1000; drawBar(); false }
    } }
    override fun onServiceConnected() {
        if(live===this) return
        live=this
        prefs.registerOnSharedPreferenceChangeListener(this)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
        getSystemService(DisplayManager::class.java).registerDisplayListener(display,handler)
        wm.addView(touches,LP(1,1,LP.TYPE_ACCESSIBILITY_OVERLAY,LP.FLAG_NOT_FOCUSABLE or LP.FLAG_NOT_TOUCH_MODAL or
            LP.FLAG_WATCH_OUTSIDE_TOUCH,PixelFormat.TRANSLUCENT).apply {gravity=Gravity.TOP or Gravity.START})
        drawBar()
    }
    fun pauseBar() {
        until=SystemClock.uptimeMillis()+15000
        clear()
        handler.removeCallbacks(refresh)
        handler.postAtTime(refresh,until)
    }
    // Layout of the current windows: redrawing an unchanged bar (e.g. unlock fires several triggers) would blank it for a frame.
    private var drawn:Any?=null
    private fun clear() {
        windows.forEach { runCatching {wm.removeViewImmediate(it)} }
        windows.clear()
        drawn=null
    }
    private fun layer(v:View,side:Int,size:Int,offset:Int,touch:Boolean) {
        val vertical=side!=Gravity.BOTTOM
        val flags = LP.FLAG_NOT_FOCUSABLE or LP.FLAG_LAYOUT_IN_SCREEN or LP.FLAG_NOT_TOUCH_MODAL or
            (if(touch) 0 else LP.FLAG_NOT_TOUCHABLE)
        val params=LP(if(vertical) size else -1,if(vertical) -1 else size,LP.TYPE_ACCESSIBILITY_OVERLAY,flags,PixelFormat.TRANSLUCENT).apply {
            gravity=side
            if(vertical) x=offset else y=offset
            setFitInsetsTypes(0)
            softInputMode=LP.SOFT_INPUT_ADJUST_NOTHING
            layoutInDisplayCutoutMode=LP.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        wm.addView(v,params)
        windows.add(v)
    }
    private fun drawBar() {
        // The service's own metrics carry the nav bar's real visibility; its overlays (above the bar) always see it hidden.
        val ins=wm.currentWindowMetrics.windowInsets
        shown=ins.isVisible(WindowInsets.Type.navigationBars())
        Choreographer.getInstance().removeFrameCallback(watch)
        if(live===this && !shown && SystemClock.uptimeMillis()<watchUntil) Choreographer.getInstance().postFrameCallback(watch)
        if(live!==this || !shown || SystemClock.uptimeMillis()<until || !prefs.getBoolean("on",true) ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !getSystemService(PowerManager::class.java).isInteractive) { clear(); return }
        try {
            // Follow the native bar, which Android moves to a side edge in landscape on phones.
            val nav=ins.getInsets(WindowInsets.Type.navigationBars())
            val (side,inset)=when {
                nav.right>0 -> Gravity.RIGHT to nav.right
                nav.left>0 -> Gravity.LEFT to nav.left
                else -> Gravity.BOTTOM to nav.bottom
            }
            // Exactly the native bar: thicker would cover app content, thinner would show native buttons.
            if(inset==0) { clear(); return }
            val r=radius()
            val layout=listOf(side,inset,r)
            if(layout==drawn) return
            clear()
            layer(row(this,side),side,inset,0,true)
            if(r>0) layer(Corners(this,side),side,r,inset,false)
            drawn=layout
        } catch(e:RuntimeException) {
            clear()
            android.util.Log.w("Chin","Could not attach bar",e)
            Toast.makeText(this,"Chin could not attach. Android navigation is still active.",Toast.LENGTH_LONG).show()
        }
    }
    override fun onSharedPreferenceChanged(p:SharedPreferences?,key:String?) {
        if(key=="on") until=0L
        drawn=null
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
    // Apps relayout, and report it, whenever the nav bar shows or hides.
    override fun onAccessibilityEvent(e:AccessibilityEvent?) {
        if(wm.currentWindowMetrics.windowInsets.isVisible(WindowInsets.Type.navigationBars())!=shown) drawBar()
    }
    override fun onInterrupt() {}
    private fun stop() {
        if(live!==this) return
        live=null
        handler.removeCallbacksAndMessages(null)
        Choreographer.getInstance().removeFrameCallback(watch)
        runCatching {wm.removeViewImmediate(touches)}
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        unregisterReceiver(receiver)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(display)
        clear()
    }
    override fun onUnbind(i:Intent?):Boolean { stop(); return super.onUnbind(i) }
    override fun onDestroy() {stop(); super.onDestroy()}
}

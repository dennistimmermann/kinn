package studio.facta.chin

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.*
import android.content.res.Configuration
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

class Corners(c:Context): View(c) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas:Canvas) {
        val r = min(height.toFloat(), width/2f)
        val path = Path().apply {
            moveTo(0f,0f)
            arcTo(0f,-r,2*r,r,180f,-90f,false)
            lineTo(0f,r)
            close()
        }
        canvas.drawPath(path,paint)
        canvas.translate(width.toFloat(),0f)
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

fun Context.row(service:BarService?=null) = LinearLayout(this).apply {
    setBackgroundColor(Color.BLACK)
    val margin = prefs.getInt("margin",8)
    fun space() = addView(Space(context), LinearLayout.LayoutParams(0,-1,margin.toFloat()))
    space()
    for(i in 0..2) {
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
        addView(key, LinearLayout.LayoutParams(0,-1,(100-2*margin)/3f))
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
    override fun onServiceConnected() {
        if(live===this) return
        live=this
        prefs.registerOnSharedPreferenceChangeListener(this)
        registerReceiver(receiver, IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        })
        drawBar()
    }
    fun pauseBar() {
        until=SystemClock.uptimeMillis()+15000
        clear()
        handler.removeCallbacks(refresh)
        handler.postAtTime(refresh,until)
    }
    private fun clear() {
        windows.forEach { runCatching {wm.removeViewImmediate(it)} }
        windows.clear()
    }
    private fun layer(v:View,h:Int,offset:Int,touch:Boolean) {
        val flags = LP.FLAG_NOT_FOCUSABLE or LP.FLAG_LAYOUT_IN_SCREEN or LP.FLAG_NOT_TOUCH_MODAL or
            (if(touch) 0 else LP.FLAG_NOT_TOUCHABLE)
        val params=LP(-1,h,LP.TYPE_ACCESSIBILITY_OVERLAY,flags,PixelFormat.TRANSLUCENT).apply {
            gravity=Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y=offset
            setFitInsetsTypes(0)
            softInputMode=LP.SOFT_INPUT_ADJUST_NOTHING
            layoutInDisplayCutoutMode=LP.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        wm.addView(v,params)
        windows.add(v)
    }
    private fun drawBar() {
        clear()
        if(live!==this || SystemClock.uptimeMillis()<until || !prefs.getBoolean("on",true) ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !getSystemService(PowerManager::class.java).isInteractive) return
        try {
            val bottom=wm.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).bottom
            val h=if(prefs.getBoolean("auto",true) && bottom in dp(36)..dp(80)) bottom
                  else dp(prefs.getInt("height",48))
            layer(row(this),h,0,true)
            val r=radius()
            if(r>0) layer(Corners(this),r,h,false)
        } catch(e:RuntimeException) {
            clear()
            android.util.Log.w("Chin","Could not attach bar",e)
            Toast.makeText(this,"Chin could not attach. Android navigation is still active.",Toast.LENGTH_LONG).show()
        }
    }
    override fun onSharedPreferenceChanged(p:SharedPreferences?,key:String?) {
        if(key=="on") until=0L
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
    override fun onAccessibilityEvent(e:AccessibilityEvent?) {}
    override fun onInterrupt() {}
    private fun stop() {
        if(live!==this) return
        live=null
        handler.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        unregisterReceiver(receiver)
        clear()
    }
    override fun onUnbind(i:Intent?):Boolean { stop(); return super.onUnbind(i) }
    override fun onDestroy() {stop(); super.onDestroy()}
}

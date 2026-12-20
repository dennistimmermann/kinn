package studio.facta.chin

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

class Main:Activity() {
    private lateinit var panel:LinearLayout
    private lateinit var demo:FrameLayout
    private lateinit var status:TextView
    private lateinit var smooth:View
    private lateinit var exceptions:TextView
    private lateinit var navMode:View
    private val lime=Color.rgb(189,247,135)
    private val grey=Color.rgb(184,192,190)
    private fun text(s:String,size:Int=15,color:Int=grey,top:Int=12) = TextView(this).apply {
        text=s
        textSize=size.toFloat()
        setTextColor(color)
        setPadding(0,dp(top),0,dp(5))
        setLineSpacing(0f,1.08f)
        panel.addView(this,-1,-2)
    }
    private fun toggle(title:String,key:String,initial:Boolean=true) {
        panel.addView(Switch(this).apply {
            text=title
            textSize=17f
            setTextColor(Color.WHITE)
            minHeight=dp(56)
            isChecked=prefs.getBoolean(key,initial)
            setOnCheckedChangeListener { _,v ->
                prefs.edit().putBoolean(key,v).apply()
                preview()
            }
        },-1,-2)
    }
    private fun slider(name:String,key:String,lo:Int,hi:Int,initial:Int,unit:String="dp") {
        val label=text("",16,Color.WHITE)
        fun sync(n:Int) {
            label.text=name+"     "+when {
                n<0 -> "Device"
                key=="radius" && n==0 -> "Square"
                else -> "$n $unit"
            }
        }
        panel.addView(SeekBar(this).apply {
            min=lo; max=hi; progress=prefs.getInt(key,initial)
            sync(progress)
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b:SeekBar,n:Int,user:Boolean) {
                    sync(n)
                    if(user) {
                        prefs.edit().putInt(key,n).apply()
                        preview()
                    }
                }
                override fun onStartTrackingTouch(b:SeekBar) {}
                override fun onStopTrackingTouch(b:SeekBar) {}
            })
        },-1,dp(44))
    }
    private fun preview() {
        demo.removeAllViews()
        val ins=windowManager.currentWindowMetrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        val bar=maxOf(ins.left,ins.right,ins.bottom).takeIf {it>0} ?: dp(48)
        demo.addView(row(),FrameLayout.LayoutParams(-1,bar,Gravity.BOTTOM))
        val r=radius()
        if(r>0) demo.addView(Corners(this),FrameLayout.LayoutParams(-1,r,Gravity.BOTTOM).apply {
            bottomMargin=bar
        })
        val gestures=!Setup.done(this,Step.Navigation)
        navMode.visibility=if(gestures) View.VISIBLE else View.GONE
        status.text=if(gestures) "○   GESTURE NAVIGATION IS ON" else if(BarService.live==null) "○   SERVICE OFF"
            else if(!prefs.getBoolean("on",true)) "○   BAR OFF"
            else if(Tracker.live) "●   CONNECTED  •  PRECISE TRACKING" else "●   SERVICE CONNECTED"
        smooth.visibility=if(Settings.canDrawOverlays(this)) View.GONE else View.VISIBLE
        exceptions.text="Hide in selected apps  (" + prefs.getStringSet("except",emptySet())!!.size + ")"
    }
    private fun pickExceptions() {
        val apps=packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }.filter { it.first!=packageName }.sortedBy { it.second.lowercase() }
        val chosen=prefs.getStringSet("except",emptySet())!!.toMutableSet()
        AlertDialog.Builder(this).setTitle("Hide Chin in these apps")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(),apps.map { it.first in chosen }.toBooleanArray()) { _,i,on ->
                if(on) chosen+=apps[i].first else chosen-=apps[i].first }
            .setPositiveButton("Done") { _,_ -> prefs.edit().putStringSet("except",chosen).apply(); preview() }
            .setNegativeButton("Cancel",null).show()
    }
    private fun button(label:String,intent:Intent) = Button(this).apply {
        text=label
        isAllCaps=false
        setTextColor(Color.BLACK)
        background=GradientDrawable().apply {setColor(lime);cornerRadius=dp(28).toFloat()}
        setOnClickListener {startActivity(intent)}
        panel.addView(this,LinearLayout.LayoutParams(-1,dp(54)).apply {topMargin=dp(12)})
    }
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        window.setDecorFitsSystemWindows(false)
        val scroll=ScrollView(this)
        panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(24),dp(16),dp(24),dp(110))
        }
        scroll.addView(panel)
        scroll.setOnApplyWindowInsetsListener { v,i ->
            val s=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(s.left,s.top,s.right,s.bottom)
            i
        }
        setContentView(scroll)
        status=text("",12,lime)
        text("Chin",44,Color.WHITE,4).typeface=Typeface.DEFAULT_BOLD
        text("Keep Android’s 3-button navigation enabled. Chin covers its bar and steps aside when an app goes fullscreen.",15,grey,0)
        text("PREVIEW",12,lime,20)
        demo=FrameLayout(this).apply {
            background=GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(211,250,169),Color.rgb(96,167,159),Color.rgb(59,77,130))).apply {cornerRadius=dp(20).toFloat()}
            clipToOutline=true
        }
        panel.addView(demo,-1,dp(152))
        toggle("Show navigation bar","on")
        text("Hold the square for 15 seconds of native navigation. Tap it normally for Recents.",14,grey,0)
        text("Accessibility lets Chin draw the bar and send navigation actions. Chin does not read screen content or connect to the internet.",14)
        text("Optional: allowing Display over other apps lets Chin react the instant an app shows or hides Android’s bar. Enabling Chin precise tracking in Accessibility also covers Android’s bar when it appears briefly, after swiping up in fullscreen apps or unlocking.",14)
        navMode=button("Switch to 3-button navigation",Setup.intent(this,Step.Navigation))
        button("Open Accessibility settings",Setup.intent(this,Step.Bar))
        smooth=button("Smoother transitions",Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))
        text("WHEN YOU PRESS A BUTTON",12,lime,26)
        panel.addView(RadioGroup(this).apply {
            listOf("Chin presses Android’s button for you","Your press goes straight to Android’s button").forEachIndexed { i,s ->
                addView(RadioButton(context).apply {
                    id=i+1; text=s; textSize=17f; setTextColor(Color.WHITE); minHeight=dp(56)
                })
            }
            check(if(prefs.getBoolean("direct",false)) 2 else 1)
            setOnCheckedChangeListener { _,id -> prefs.edit().putBoolean("direct",id==2).apply() }
        },-1,-2)
        text("Straight to Android: everything Android’s buttons do works, like holding Home for Circle to Search without precise tracking. Chin shows no press, and holding the square no longer hides Chin.",14,grey,0)
        text("VISIBILITY",12,lime,26)
        toggle("Hide on the Home screen","home",false)
        toggle("Hide while typing","typing",false)
        exceptions=text("",16,lime,12).apply { setOnClickListener { pickExceptions() } }
        text("Where Chin is hidden, Android’s own bar shows. On the Home screen that includes the recent apps view.",14,grey,0)
        text("APPEARANCE",12,lime,26)
        slider("Corner radius","radius",-1,68,-1)
        slider("Side margins","margin",0,23,(BarService.nativeMargin ?: 11f).roundToInt(),"%")
        text("The leftmost radius setting follows the display, with a 32 dp fallback. Move one step right for square corners. Side margins follow Android’s own buttons when precise tracking is on, until you move the slider; Reset appearance matches them again.",14)
        text("Reset appearance",16,lime,20).setOnClickListener {
            prefs.edit().apply { appearance.forEach { remove(it) } }.apply()
            recreate()
        }
        text("CHIN    /    0.1.0    •    PROTOTYPE",11,grey,24)
    }
    // Picks up a just-granted overlay permission in the running service.
    override fun onResume() {super.onResume(); preview(); BarService.live?.attachSensor()}
}

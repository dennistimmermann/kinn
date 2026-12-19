package studio.facta.chin.probe

import android.app.Activity
import android.graphics.*
import android.os.Bundle
import android.util.Log
import android.view.*
import android.view.WindowInsets.Type
import android.view.WindowManager.LayoutParams as Lp

// Test harness: shows what insets and bounds an ordinary app gets while Chin runs.
class Probe:Activity() {
    private val modes=mapOf("default" to Lp.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT,
        "shortEdges" to Lp.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES,
        "never" to Lp.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER,
        "always" to Lp.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS)

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        modes[intent.getStringExtra("cutout")]?.let { m -> window.attributes=window.attributes.apply {layoutInDisplayCutoutMode=m} }
        if(intent.getBooleanExtra("edge",false)) window.setDecorFitsSystemWindows(false)
        setContentView(Board().apply { if(intent.getBooleanExtra("tap",false)) setOnClickListener { hidden=!hidden; immersive(hidden) } })
        hidden=intent.getBooleanExtra("immersive",false)
        if(hidden) immersive(true)
        // "flip": toggle immersive every N ms without input or layout change, the hardest case to detect.
        val flip=intent.getIntExtra("flip",0)
        if(flip>0) window.decorView.postDelayed(object:Runnable { var on=false; override fun run() {
            on=!on; immersive(on); Log.i("ChinProbe","flip immersive=$on"); window.decorView.postDelayed(this,flip.toLong())
        } },flip.toLong())
    }

    private var hidden=false
    private fun immersive(on:Boolean) = window.insetsController?.run {
        systemBarsBehavior=WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if(on) hide(Type.statusBars() or Type.navigationBars()) else show(Type.statusBars() or Type.navigationBars())
    }

    private inner class Board:View(this@Probe) {
        private var lines=listOf<String>()
        private val border=Paint().apply {color=Color.RED; style=Paint.Style.STROKE; strokeWidth=6f}
        private val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply {color=Color.BLACK; textSize=36f; textAlign=Paint.Align.CENTER; typeface=Typeface.MONOSPACE}

        init { setBackgroundColor(Color.LTGRAY) }

        override fun onApplyWindowInsets(i:WindowInsets):WindowInsets {
            val m=windowManager.currentWindowMetrics.bounds
            val c=i.displayCutout
            fun row(name:String,t:Int)=i.getInsets(t).run {"$name $left,$top,$right,$bottom"}
            lines=listOf("window ${m.width()}x${m.height()}",
                row("systemBars",Type.systemBars()),
                row("navigationBars",Type.navigationBars()),
                row("displayCutout",Type.displayCutout()),
                "cutoutRects ${c?.boundingRects?.joinToString(" ") {it.toShortString()} ?: "none"}",
                row("mandatoryGestures",Type.mandatorySystemGestures()),
                row("tappable",Type.tappableElement()),
                "cutoutMode ${window.attributes.layoutInDisplayCutoutMode}")
            Log.i("ChinProbe",lines.joinToString(" | "))
            invalidate()
            return i
        }

        override fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int) { invalidate() }

        override fun onDraw(canvas:Canvas) {
            canvas.drawRect(3f,3f,width-3f,height-3f,border)
            val top=height/2f-lines.size*ink.textSize*0.6f
            (lines+"view ${width}x${height}").forEachIndexed { n,s -> canvas.drawText(s,width/2f,top+n*ink.textSize*1.2f,ink) }
        }
    }
}

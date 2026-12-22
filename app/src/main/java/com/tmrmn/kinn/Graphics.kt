package com.tmrmn.kinn

import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// The pages' header pictures, drawn on a Canvas in theme colour roles; each draws Kinn's bar in its live colours (looks()).

// Kinn's bar and button colours as set, in dark or light mode, for the graphics that draw its bar.
@Composable
fun looks(dark:Boolean=isSystemInDarkTheme()) = context().colours(dark).let { (bar,key) -> Color(bar) to Color(key) }

// A decorative 300 dp square in graphic A's style (K10): a rounded backdrop, drawn in 300 units.
@Composable
private fun Art(modifier:Modifier, draw:DrawScope.(ColorScheme,Boolean)->Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    Canvas(modifier.size(300.dp)) {
        scale(size.width/300,Offset.Zero) {
            clipPath(Path().apply { addRoundRect(RoundRect(0f,20f,300f,280f,CornerRadius(40f))) }) {
                drawRect(colors.surfaceContainerHigh,Offset(0f,20f),Size(300f,260f))
                draw(colors,dark)
            }
        }
    }
}

// A rect from the top edge with rounded bottom corners.
private fun foot(left:Float, right:Float, bottom:Float, r:Float) = Path().apply {
    addRoundRect(RoundRect(Rect(left,0f,right,bottom),CornerRadius.Zero,CornerRadius.Zero,CornerRadius(r),CornerRadius(r)))
}

// One phone of graphic A, cut off at the top: its body ends at 250, sizes scale with its width (116 in K10).
// corner and outer: the radius of the content's and the screen's own bottom corners as a share of the screen's width; bar:
// the colour of the screen below the content; keys: colour and alpha of Back, Home, Recents, drawn at height y. Returns the
// keys' centres.
private fun DrawScope.phone(left:Float, width:Float, screen:Float, corner:Float, outer:Float, bar:Color, keys:Color, alpha:Float, colors:ColorScheme, dark:Boolean, y:Float=231f):List<Offset> {
    val k = width/116
    val inner = width-12*k
    // The body's corners are concentric with the screen's, whatever the screen's radius.
    val body = foot(left,left+width,250f,outer*inner+6*k)
    drawPath(body,Color.Black)
    if(dark) drawPath(body,colors.outline,style=Stroke(1.5f))
    drawPath(foot(left+6*k,left+width-6*k,250f-6*k,outer*inner),bar)
    drawPath(foot(left+6*k,left+width-6*k,screen,corner*inner),colors.primaryContainer)

    val card = if(dark) colors.surfaceContainerHighest else colors.surfaceContainerLowest
    listOf(56f to 46f,110f to 30f,148f to 30f).forEach { (y,h) -> drawRoundRect(card,Offset(left+10*k,y),Size(width-20*k,h),CornerRadius(10f)) }

    val x = left+width/2
    // Dimmed by mixing with the bar, not by alpha: Back's fill and rounding stroke overlap, and twice the alpha outlined it.
    val key = lerp(bar,keys,alpha)
    val back = Path().apply { moveTo(x-32.5f*k,y); lineTo(x-24.4f*k,y-4.68f*k); lineTo(x-24.4f*k,y+4.68f*k); close() }
    drawPath(back,key)
    drawPath(back,key,style=Stroke(1.44f*k,join=StrokeJoin.Round))
    drawCircle(key,4.95f*k,Offset(x,y))
    drawRoundRect(key,Offset(x+23.5f*k,y-4.5f*k),Size(9*k,9*k),CornerRadius(1.62f*k))
    return listOf(Offset(x-28.5f*k,y),Offset(x,y),Offset(x+28f*k,y))
}

// A small phone of graphic A, with Kinn's bar (look: its colours, see looks()) or only Android's.
private fun DrawScope.small(left:Float, kinn:Boolean, look:Pair<Color,Color>, colors:ColorScheme, dark:Boolean) =
    if(kinn) phone(left,116f,218f,16f/104,20f/104,look.first,look.second,1f,colors,dark)
    else phone(left,116f,244f,20f/104,20f/104,Color.Black,colors.onSurfaceVariant,1f,colors,dark)

// Welcome graphic A: Android's own bar, then Kinn's bar with rounded corners above it; hide turns it round for "Hide Kinn":
// Kinn's bar, then Android's with a dashed outline where Kinn's was.
@Composable
fun Graphic(modifier:Modifier=Modifier, hide:Boolean=false) {
    val look = looks()
    Art(modifier) { colors,dark ->
        small(22f,hide,look,colors,dark)
        small(162f,!hide,look,colors,dark)
        // Where Kinn's bar was: square on top, the screen's bottom corners below (as small() draws them), inset by the stroke.
        if(hide) drawPath(Path().apply { addRoundRect(RoundRect(Rect(170f,220f,270f,242f),CornerRadius.Zero,CornerRadius.Zero,CornerRadius(18f),CornerRadius(18f))) },
            colors.primary,style=Stroke(2f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(5f,5f))))
        drawCircle(colors.primary,14f,Offset(150f,150f))
        drawPath(Path().apply { moveTo(144f,150f); lineTo(156f,150f); moveTo(151.5f,145f); lineTo(156.5f,150f); lineTo(151.5f,155f) },colors.onPrimary,
            style=Stroke(2.2f,cap=StrokeCap.Round,join=StrokeJoin.Round))
    }
}

// One phone with Kinn's bar at the current corner radius (scaled from the real screen), colours and icon brightness (S3);
// raised, with the Dock open: the keys lifted, its apps below them, or above them, the keys staying. over draws on top, given the keys' centres, the phone's unit and the button colour.
@Composable
fun Preview(modifier:Modifier=Modifier, level:Int?=null, raised:Boolean=false, above:Boolean=false, over:DrawScope.(List<Offset>,Float,Color)->Unit={ _,_,_ -> }) {
    val c = context()
    val screen = c.resources.displayMetrics.let { minOf(it.widthPixels,it.heightPixels) }
    val corner = c.radius().toFloat()/screen
    val outer = c.screenRadius().toFloat()/screen
    val alpha = (level ?: c.brightness())/100f
    val (bar,keys) = looks()
    Art(modifier) { colors,dark -> over(phone(70f,160f,if(raised) 188f else 218f,corner,outer,bar,keys,alpha,colors,dark,if(raised && !above) 201f else 231f),160f/116,keys) }
}

// Onboarding's last page: the phone of Preview under the arrival's streamers (Poppers), held at their peak, about 60 % of
// their size there and from beside the phone, so they fill the picture.
@Composable
fun Confetti(modifier:Modifier=Modifier) = Preview(modifier) { _,_,_ ->
    streamers(.6f).forEach { s ->
        val x = if(s.left) 15f+s.x*.8f else 285f-s.x*.8f
        val y = 218f-s.y
        rotate(s.spin*.3f,Offset(x,y)) { drawRoundRect(Color(s.color),Offset(x-s.w/2,y-s.h/2),Size(s.w,s.h),CornerRadius(s.w/2)) }
    }
}

// "Dock": the phone of Preview with the Dock open, five apps as coloured circles below or above the keys.
private val dummies = listOf(0xFFD3E3FD,0xFFC4EED0,0xFFFFE08A,0xFFFFD8E4,0xFFE9DDFF).map { Color(it) }
@Composable
fun Raised(above:Boolean, modifier:Modifier=Modifier) = Preview(modifier,raised=true,above=above) { _,k,_ ->
    dummies.forEachIndexed { i,colour -> drawCircle(colour,6.5f*k,Offset(70f+160f*(i+1)/6,if(above) 203f else 226f)) }
}

// A picture's own clock in seconds, 0 while off: a picture is not a UI transition, so it ignores Android's animator scale.
@Composable
private fun clock(on:Boolean):Float {
    var t by remember { mutableFloatStateOf(0f) }
    if(on) LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while(true) withFrameNanos { t = (it-start)/1e9f }
    } else t = 0f
    return t
}

// Back, Home and Recents of the close-up graphics at s times their size, centred on y and moved dx along the bar.
private fun DrawScope.navKeys(y:Float, s:Float, color:Color, alpha:Float, dx:Float=0f) {
    drawPath(Path().apply { moveTo(80f-6*s+dx,y); lineTo(80f+6*s+dx,y-7*s); lineTo(80f+6*s+dx,y+7*s); close() },color,alpha=alpha)
    drawCircle(color,7.5f*s,Offset(150f+dx,y),alpha)
    drawRoundRect(color,Offset(220f-6.5f*s+dx,y-6.5f*s),Size(13*s,13*s),CornerRadius(2.5f*s),alpha=alpha)
}

// A looping picture's step: which of three (given, else each in turn), how far into it (s, in seconds) and still while Android's
// animations are off. Its own clock(), a fixed 2 s per step.
private class Loop(val at:Int, val s:Float, val still:Boolean) {
    fun ramp(from:Float, to:Float) = ((s-from)/(to-from)).coerceIn(0f,1f)
}
@Composable
private fun loop(given:Int?):Loop {
    val still = !ValueAnimator.areAnimatorsEnabled()
    val t = clock(!still)
    return Loop(given ?: ((t/2).toInt()%3),t%2,still)
}

// "Long press": the phone of Preview with a held button, its press pill and a ring growing as the long press goes on; button is
// Back, Home or Recents (0–2), or null for each in turn (loop()); still, on Back or the given button, mid-hold.
@Composable
fun LongPresses(button:Int?, modifier:Modifier=Modifier) = with(loop(button)) {
    // In: the pill fades in growing, stays and fades out; the ring shows, then grows and fades out.
    val pill = if(still) 1f else ramp(.18f,.54f)*(1-ramp(1.62f,1.98f))
    val grow = if(still) 1f else .7f+.3f*ramp(.18f,.54f)
    val ring = if(still) .55f else .9f*ramp(.48f,.72f)*(1-ramp(.72f,1.8f))
    val spread = if(still) 1.25f else .5f+.3f*ramp(.48f,.72f)+1.1f*ramp(.72f,1.8f)
    Preview(modifier) { keys,k,key ->
        val c = keys[at]
        val w = 25*k*grow; val h = 12*k*grow
        drawRoundRect(key,Offset(c.x-w/2,c.y-h/2),Size(w,h),CornerRadius(h/2),alpha=.3f*pill)
        drawCircle(key,8*k*spread,c,ring,Stroke(k))
    }
}

// "Swipe": the phone of Preview with a finger swiping from Home up, left or right, an arrow growing behind it; direction is
// Up, Left or Right (0–2), or null for each in turn (loop()); still, at the swipe's end.
@Composable
fun Swipes(direction:Int?, modifier:Modifier=Modifier) = with(loop(direction)) {
    val go = if(still) 1f else glide.transform(ramp(.3f,1.1f))
    val shown = if(still) 1f else ramp(.1f,.3f)*(1-ramp(1.5f,1.8f))
    val primary = MaterialTheme.colorScheme.primary
    Preview(modifier) { keys,k,_ ->
        val from = keys[1]
        val way = listOf(Offset(0f,-1f),Offset(-1f,0f),Offset(1f,0f))[at]
        val to = from+way*(36*k*go)
        // The arrowhead's wings, behind the finger and to either side.
        val back = to-way*8f; val side = Offset(-way.y,way.x)*6f
        drawLine(primary,from,to,3f,StrokeCap.Round,alpha=shown)
        drawPath(Path().apply { moveTo((back+side).x,(back+side).y); lineTo(to.x,to.y); lineTo((back-side).x,(back-side).y) },primary,alpha=shown*go,
            style=Stroke(3f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        drawCircle(primary,15f,to,.18f*shown)
        drawCircle(primary,7f,to,shown)
    }
}

// "Tap handling" (T3): Kinn's bar above Android's, side by side in section. Handled by Kinn: the tap lands on Kinn, which presses
// and hands it down; handled by Android: Kinn is faded and the tap drops straight to Android's bar.
@Composable
fun Taps(byAndroid:Boolean, modifier:Modifier=Modifier) {
    val (bar,key) = looks()
    Art(modifier) { colors,dark ->
        fun pill(y:Float, color:Color, alpha:Float) = drawRoundRect(color,Offset(118f,y-12),Size(64f,24f),CornerRadius(12f),alpha=alpha)
        fun arrow(from:Float, dashed:Boolean) {
            drawLine(colors.primary,Offset(150f,from),Offset(150f,194f),3f,StrokeCap.Round,if(dashed) PathEffect.dashPathEffect(floatArrayOf(5f,6f)) else null)
            drawPath(Path().apply { moveTo(144f,188f); lineTo(150f,196f); lineTo(156f,188f) },colors.primary,style=Stroke(3f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
        val android = if(dark) colors.surfaceContainerHighest else colors.surfaceContainerLowest
        drawRoundRect(android,Offset(40f,198f),Size(220f,30f),CornerRadius(10f))
        drawRoundRect(colors.outlineVariant,Offset(40f,198f),Size(220f,30f),CornerRadius(10f),style=Stroke(1.5f))
        navKeys(213f,.75f,colors.onSurfaceVariant,1f)
        val kinn = if(byAndroid) .3f else 1f
        drawRoundRect(bar,Offset(40f,140f),Size(220f,30f),CornerRadius(10f),alpha=kinn)
        navKeys(155f,.75f,key,if(byAndroid) .5f else 1f)
        val finger = if(byAndroid) 84f else 155f
        if(byAndroid) { pill(213f,colors.onSurfaceVariant,.18f); arrow(90f,true) } else { pill(155f,key,.25f); arrow(172f,false) }
        drawCircle(colors.primary,15f,Offset(150f,finger),.18f)
        drawCircle(colors.primary,7f,Offset(150f,finger))
    }
}

// "Burn-in protection": Kinn's bar up close. When on, the icons glide along Samsung's diagonal bounce, eased between
// points, and leave a copy at each point that fades out smoothly (A1d). The bounce is shortened to a closed 16-step loop and drawn
// about 3x the real distance so it reads at this size, 0.7 s a step. Off: still.
private val bounce = run {
    var h=0; var v=0; var dh=1; var dv=1
    List(16) { Offset(h*3f,v*3f).also {
        h+=dh; v+=dv
        if(abs(h)>4) { dh=-dh; h+=2*dh }
        if(abs(v)>2) { dv=-dv; v+=2*dv }
    } }
}
private val glide = CubicBezierEasing(.4f,0f,.2f,1f)

@Composable
fun Shift(on:Boolean, modifier:Modifier=Modifier) {
    val t = clock(on)/0.7f%bounce.size
    val (bar,key) = looks()
    Art(modifier) { _,_ ->
        fun keys(at:Offset, alpha:Float) = navKeys(155f+at.y,1.5f,key,alpha,at.x)
        drawRoundRect(bar,Offset(20f,120f),Size(260f,70f),CornerRadius(16f))
        val i = t.toInt()%bounce.size
        fun point(k:Int) = bounce[(k+bounce.size)%bounce.size]
        val f = t-t.toInt()
        // Each copy fades from 40 % to nothing over 3.5 steps after it is left.
        if(on) for(k in 0..3) keys(point(i-k),(.4f*(1-(k+f)/3.5f)).coerceAtLeast(0f))
        keys(lerp(point(i),point(i+1),glide.transform(f)),1f)
    }
}

// "Hide by theme" (pref theme): a light and a dark phone, each with Kinn's bar where it shows in that theme, else Android's.
@Composable
fun Themes(theme:Int, modifier:Modifier=Modifier) {
    val c = context()
    val light = dynamicLightColorScheme(c)
    val dark = dynamicDarkColorScheme(c)
    // Each phone in its mode's colours: wallpaper colours follow dark mode.
    val day = looks(false)
    val night = looks(true)
    Art(modifier) { _,_ ->
        small(22f,theme!=2,day,light,false)
        small(162f,theme!=1,night,dark,true)
    }
}

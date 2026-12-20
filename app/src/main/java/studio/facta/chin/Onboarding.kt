@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package studio.facta.chin

import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Onboarding (A1–A6), shown as Page.Welcome: Welcome, each step Setup.next still has, then Ready. The current step is
// re-read on every tick, so the flow moves on when the user comes back from Android's settings with the step done.
@Composable
fun Onboarding() {
    val c = context()
    var started by rememberSaveable { mutableStateOf(false) }
    val step = Setup.next(c)

    when {
        !started -> Welcome { started = true }
        step!=null -> StepPage(step,listOf(true)+Step.entries.map { Setup.done(c,it) || it<=step })
        else -> Ready()
    }
}

// Steps whose disclosure needs the user's consent before Chin may use the permission.
private val disclosed = setOf(Step.Bar,Step.Tracking)

// "Turn on" on a permission page: the disclosure first while consent is missing, else straight to Android's settings.
fun turnOn(c:Context, nav:Nav, step:Step) {
    if(step in disclosed && !Setup.consented(c,step)) nav.open(if(step==Step.Bar) Page.AgreeBar else Page.AgreeTracking)
    else c.startActivity(Setup.intent(c,step))
}

// One step, in onboarding with its progress, or standalone (progress null) from a permission page, which it returns to
// once the step is done.
@Composable
fun StepPage(step:Step, progress:List<Boolean>?=null) {
    val c = context()
    val nav = LocalNav.current
    val only = Setup.consentOnly(c,step)
    val open = { c.startActivity(Setup.intent(c,step)) }
    val agree = { Setup.consent(c,step); if(!only) open() }
    val agreeLabel = if(only) "Agree and continue" else "Agree and open settings"
    val later = when {
        progress==null -> nav::back
        step.required -> { { nav.reset(Page.Settings) } }
        else -> { { Setup.offered(c,step) } }
    }
    val laterLabel = if(progress!=null && !step.required) "Skip" else "Not now"
    if(progress==null) {
        val done = Setup.done(c,step)
        LaunchedEffect(done) { if(done) nav.back() }
    }

    when(step) {
        Step.Navigation -> Flow(progress,"Open navigation settings",open,laterLabel,later) {
            Header(R.drawable.ic_touch_app,"Switch to 3‑button navigation",
                "Chin replaces Android’s Back, Home and Recents buttons, so they need to be on screen. Gesture navigation is on right now.")
            Row(Modifier.padding(top=8.dp),Arrangement.spacedBy(12.dp)) {
                Mode(Modifier.weight(1f),"Gesture navigation","On now",false) {
                    Box(Modifier.height(20.dp),Alignment.Center) { Box(Modifier.size(44.dp,4.dp).background(MaterialTheme.colorScheme.onSurface,CircleShape)) }
                }
                Mode(Modifier.weight(1f),"3‑button navigation","Needed",true) {
                    Row(Modifier.fillMaxWidth().height(22.dp).background(Color.Black),Arrangement.SpaceEvenly,Alignment.CenterVertically) {
                        listOf(R.drawable.nav_back,R.drawable.nav_home,R.drawable.nav_recent).forEach { Icon(painterResource(it),null,Modifier.size(10.dp),Color.White) }
                    }
                }
            }
            Hint("In the next screen, choose 3‑button navigation. Chin notices the change when you come back.")
        }
        Step.Bar -> Flow(progress,agreeLabel,agree,laterLabel,later) {
            Header(R.drawable.ic_shield,"Turn on Chin","Chin uses Android’s accessibility service, the only way an app can draw over the navigation bar.")
            Uses(step)
        }
        Step.Smooth -> Flow(progress,"Allow",open,laterLabel,later) {
            Header(R.drawable.ic_bolt,"Smoother transitions",
                "Optional. With Display over other apps, Android tells Chin as soon as an app shows or hides its bar.")
            Uses(step)
            Hint("Without it, Chin follows within a frame after taps, and up to 0.2 s later otherwise.")
        }
        Step.Tracking -> Flow(progress,agreeLabel,agree,laterLabel,later) {
            Header(R.drawable.ic_my_location,"Window list access",
                "Optional. When you swipe up in a fullscreen app, or unlock into one, Android briefly shows its own bar and tells no app. Window list access spots it, so Chin covers it too.")
            Uses(step)
            Hint("Android will say it can view and control the screen: that’s the permission needed to see the window list.")
        }
    }
}

@Composable
private fun Welcome(start:()->Unit) = Flow(listOf(true)+Step.entries.map { false },"Get started",start) {
    Phone(150.dp,Modifier.align(Alignment.CenterHorizontally).padding(vertical=8.dp))
    Header(null,"Give your Pixel a chin","A black bar with Back, Home and Recents, drawn over Android’s own navigation bar. Apps keep their space.")
}

@Composable
private fun Ready() {
    val c = context()
    val nav = LocalNav.current
    val tile = {
        c.getSystemService(StatusBarManager::class.java).requestAddTileService(ComponentName(c,Toggle::class.java),"Chin",
            android.graphics.drawable.Icon.createWithResource(c,R.drawable.tile),c.mainExecutor) {}
    }

    Flow(null,"Done",{ (c as Activity).finish() },"Open settings",{ nav.reset(Page.Settings) }) {
        Phone(140.dp,Modifier.align(Alignment.CenterHorizontally).padding(vertical=8.dp))
        Header(null,"Chin is ready",null)
        Section("Good to know",
            { Item(it,R.drawable.ic_touch_app,"Tap the triangle, circle and square as usual") },
            { Item(it,R.drawable.tile,"Turn Chin on or off from its Quick Settings tile") { FilledTonalButton(tile) { Text("Add tile") } } },
        )
        Section("Permissions",*permissions.map { (step,p) ->
            @Composable { s:ListItemShapes -> Item(s,p.icon,p.title,onOff(c.granted(step))) }
        }.toTypedArray())
    }
}

// Full-screen step layout (A1–A6): progress segments, scrolling content, buttons at the bottom.
@Composable
private fun Flow(progress:List<Boolean>?, primary:String, onPrimary:()->Unit, secondary:String?=null, onSecondary:()->Unit={},
                 content:@Composable ColumnScope.()->Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(colors.surfaceContainer).safeDrawingPadding().padding(20.dp,24.dp,20.dp,20.dp),
        Arrangement.spacedBy(12.dp)) {
        if(progress!=null) Row(Modifier.padding(top=8.dp),Arrangement.spacedBy(6.dp)) {
            progress.forEach { Box(Modifier.weight(1f).height(4.dp).background(if(it) colors.primary else colors.surfaceContainerHighest,CircleShape)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),Arrangement.spacedBy(12.dp),content=content)
        Button(onPrimary,Modifier.fillMaxWidth().height(56.dp)) { Text(primary) }
        if(secondary!=null) TextButton(onSecondary,Modifier.fillMaxWidth().height(48.dp)) { Text(secondary) }
    }
}

@Composable
private fun Header(icon:Int?, title:String, text:String?) = Column(Modifier.padding(4.dp,4.dp,4.dp,0.dp),Arrangement.spacedBy(14.dp)) {
    val colors = MaterialTheme.colorScheme
    if(icon!=null) Box(Modifier.size(64.dp).background(colors.secondaryContainer,RoundedCornerShape(20.dp)),Alignment.Center) {
        Icon(painterResource(icon),null,Modifier.size(32.dp),colors.onSecondaryContainer)
    }
    Text(title,style=MaterialTheme.typography.displaySmall)
    if(text!=null) Text(text,color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodyLarge)
}

@Composable
private fun Hint(text:String) = Text(text,Modifier.padding(horizontal=8.dp),MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)

// A navigation mode as a picture only: Android's settings make the choice, so nothing here looks tappable.
@Composable
private fun Mode(modifier:Modifier, title:String, badge:String, needed:Boolean, bar:@Composable ()->Unit) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.background(if(needed) colors.primaryContainer else colors.surfaceContainerHigh,RoundedCornerShape(24.dp)).padding(10.dp,14.dp),
        Arrangement.spacedBy(10.dp),Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(colors.primaryContainer,colors.tertiaryContainer))),Alignment.BottomCenter) { bar() }
        Text(title,color=if(needed) colors.onPrimaryContainer else colors.onSurface,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyLarge)
        Text(badge,Modifier.background(colors.surfaceBright,CircleShape).padding(10.dp,3.dp),if(needed) colors.primary else colors.onSurfaceVariant,
            fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.labelMedium)
    }
}

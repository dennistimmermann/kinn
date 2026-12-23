@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.app.StatusBarManager
import android.content.ComponentName
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Onboarding (A1–A6), shown as Page.Welcome until it was finished once: Welcome, each of Setup.steps, then Ready, or Missing
// without Accessibility. Re-read on every tick, so a step shows as done when the user comes back from Android's settings.
@Composable
fun Onboarding() {
    val c = context()
    // -1 Welcome, then each step in order, then Ready. Every step shows, done or not, and moves on only by its button.
    var at by rememberSaveable { mutableIntStateOf(-1) }
    BackHandler(at>=0) { at-- }
    DisposableEffect(Unit) { BarService.held=true; onDispose { BarService.held=false } }

    // Right after an install or update Android rebinds the service a moment after Main starts, so Main may open here
    // although nothing is left to do; go to Settings once that shows.
    val nav = LocalNav.current
    if(at<0 && Setup.onboarded(c)) LaunchedEffect(Unit) { Setup.finish(c); nav.reset(Page.Settings) }
    val steps = Setup.steps
    val step = steps.getOrNull(at)
    when {
        at<0 -> Welcome(steps.size) { at=0 }
        step!=null -> StepPage(step,listOf(true)+steps.indices.map { it<=at }) { at++ }
        c.granted(Step.Bar) -> Ready()
        else -> Missing { at=steps.indexOf(Step.Bar) }
    }
}

// One step, in onboarding with its progress and next, or standalone (progress null) from a permission page, which it
// returns to once the step is done. In onboarding a done step says so and waits for "Next".
@Composable
fun StepPage(step:Step, progress:List<Boolean>?=null, next:()->Unit={}) {
    val c = context()
    val nav = LocalNav.current
    val done = Setup.done(c,step)
    val only = Setup.consentOnly(c,step)
    val open = { Setup.open(c,step) }
    // Already on, agreeing is all that's left: straight on to the next step.
    val agree = { Setup.consent(c,step); if(only) next() else open() }
    val agreeLabel = string(if(only) R.string.agree_continue else R.string.agree_open)
    val later = if(progress==null) nav::back else ({ if(!step.required) Setup.offered(c,step); next() })
    val laterLabel = string(if(progress!=null && !step.required) R.string.skip else R.string.not_now)
    if(progress==null) LaunchedEffect(done) { if(done) nav.back() }
    // Navigation needs nothing, so it is never "done": it always shows both modes.
    if(progress!=null && done && step!=Step.Navigation) {
        return Flow(progress,string(R.string.next),later,
            art={ Header(icons.getValue(step),string(permissions.getValue(step).title),string(texts.getValue(step))) }) {
            OnNotice(string(statuses.getValue(step).on))
            Uses(step)
        }
    }

    when(step) {
        Step.Navigation -> {
            val gestures = c.gestures()
            Flow(progress,string(R.string.next),next,string(R.string.change_navigation),open,
                { Header(icons.getValue(step),string(R.string.navigation),string(texts.getValue(step))) }) {
                Row(Modifier.padding(top=8.dp),Arrangement.spacedBy(12.dp)) {
                    Mode(Modifier.weight(1f),string(R.string.button_navigation),!gestures) {
                        listOf(R.drawable.nav_back,R.drawable.nav_home,R.drawable.nav_recent).forEach { Icon(painterResource(it),null,Modifier.size(10.dp),Color.White) }
                    }
                    Mode(Modifier.weight(1f),string(R.string.gesture_navigation),gestures) {
                        Box(Modifier.size(40.dp,3.dp).background(Color.White,CircleShape))
                    }
                }
                Info(R.drawable.ic_info,string(if(gestures) R.string.extras_buttons_only else R.string.extras_buttons_on),
                    MaterialTheme.colorScheme.surfaceBright,MaterialTheme.colorScheme.onSurface)
            }
        }
        Step.Bar -> Flow(progress,agreeLabel,agree,laterLabel,later,{ Header(icons.getValue(step),string(R.string.accessibility),string(texts.getValue(step))) }) {
            if(only) Renewal(step,8.dp)
            Uses(step)
            if(!only) Note(string(R.string.bar_hint),8.dp)
        }
        else -> Flow(progress,string(R.string.open_settings),open,laterLabel,later,
            { Header(icons.getValue(step),string(permissions.getValue(step).title),string(texts.getValue(step))) }) {
            Uses(step)
            Note(string(R.string.smooth_hint),8.dp)
        }
    }
}

private val icons = mapOf(Step.Navigation to R.drawable.ic_touch_app,Step.Bar to R.drawable.ic_shield,Step.Smooth to R.drawable.ic_bolt)
private val texts = mapOf(Step.Navigation to R.string.nav_text,Step.Bar to R.string.bar_text,Step.Smooth to R.string.smooth_text)

@Composable
private fun Welcome(steps:Int, start:()->Unit) = Flow(listOf(true)+List(steps) { false },string(R.string.get_started),start,art={
    Lockup(44.dp,32.sp,Modifier.align(Alignment.CenterHorizontally).padding(top=28.dp))
    Graphic(Modifier.align(Alignment.CenterHorizontally).padding(top=8.dp,bottom=4.dp))
}) {
    Header(null,string(if(Build.MANUFACTURER=="Google" && Build.MODEL.startsWith("Pixel")) R.string.welcome_title_pixel else R.string.welcome_title),string(R.string.welcome_text))
}

@Composable
private fun Ready() {
    val c = context()
    val nav = LocalNav.current
    val tile = {
        c.getSystemService(StatusBarManager::class.java).requestAddTileService(ComponentName(c,Toggle::class.java),c.getString(R.string.app_name),
            android.graphics.drawable.Icon.createWithResource(c,R.drawable.tile),c.mainExecutor) {}
    }

    // "Let's go!": the page makes room while Kinn arrives, then Settings follows, at once when the arrival is skipped.
    // Saved, so a rotation midway plays it again instead of asking for another press.
    var arriving by rememberSaveable { mutableStateOf(false) }
    var fade by remember { mutableFloatStateOf(1f) }
    BackHandler(arriving) {}
    if(arriving) LaunchedEffect(Unit) {
        Setup.finish(c)
        launch { frames(Timing.fade) { fade=(1-it/Timing.fade).coerceAtLeast(0f) } }
        delay(Timing.pause)
        Arrival.play()
        nav.reset(Page.Settings)
    }

    Flow(null,string(R.string.done),{ arriving=true },leaving=if(arriving) ({ fade }) else null,art={
        Confetti(Modifier.align(Alignment.CenterHorizontally).padding(vertical=8.dp))
    }) {
        // Kinn arrives with the button, so the text says where to look.
        Header(null,string(R.string.ready),string(R.string.ready_text))
        Section(null,{ Item(it,R.drawable.tile,string(R.string.tile_add),string(R.string.tile_summary),tile) })
        Section(string(R.string.permissions),*permissions.filterKeys { it in Setup.steps }.map { (step,p) ->
            @Composable { s:ListItemShapes -> Item(s,p.icon,string(p.title),onOff(c.granted(step))) }
        }.toTypedArray())
    }
}

// The last page without Accessibility; Turn on goes back to its step.
@Composable
private fun Missing(back:()->Unit) {
    val c = context()
    val nav = LocalNav.current
    val colors = MaterialTheme.colorScheme
    Flow(null,string(R.string.settings),{ Setup.finish(c); nav.reset(Page.Settings) },art={
        Header(icons.getValue(Step.Bar),string(R.string.off_title),string(texts.getValue(Step.Bar)))
    }) {
        Notice(string(R.string.accessibility),string(statuses.getValue(Step.Bar).off),colors.errorContainer,colors.onErrorContainer,string(R.string.turn_on),back)
    }
}

// Full-screen step layout (A1–A6): progress segments, scrolling content, buttons at the bottom. art (the graphic, or the
// title) leads the content; in landscape it takes the left half and the content with the buttons the right. leaving: the main
// button's alpha as it fades out, once pressed.
@Composable
private fun Flow(progress:List<Boolean>?, primary:String, onPrimary:()->Unit, secondary:String?=null, onSecondary:()->Unit={},
                 art:@Composable ColumnScope.()->Unit, leaving:(()->Float)?=null, content:@Composable ColumnScope.()->Unit) {
    val colors = MaterialTheme.colorScheme
    val main:@Composable (Modifier)->Unit = { m ->
        // Leaving, it keeps its pressed colour (10 % of the text's) at the given alpha and takes no more taps.
        Button(onPrimary,m.heightIn(min=56.dp).graphicsLayer { alpha=leaving?.invoke() ?: 1f },leaving==null,colors=ButtonDefaults.buttonColors(
            disabledContainerColor=colors.onPrimary.copy(.1f).compositeOver(colors.primary),disabledContentColor=colors.onPrimary)) { Text(primary) }
    }
    val buttons:@Composable ColumnScope.()->Unit = {
        main(Modifier.fillMaxWidth())
        if(secondary!=null) TextButton(onSecondary,Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(secondary) }
    }
    // Side by side, as in Pixel's setup: the dismissive action left, the main one right.
    val row:@Composable ColumnScope.()->Unit = {
        Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
            if(secondary!=null) TextButton(onSecondary,Modifier.weight(1f).heightIn(min=56.dp)) { Text(secondary) } else Spacer(Modifier.weight(1f))
            main(Modifier.weight(1f))
        }
    }
    // A Surface, so texts without a colour of their own (the titles) get the theme's instead of black.
    Surface(Modifier.fillMaxSize(),color=colors.surfaceContainer,contentColor=colors.onSurface) { BoxWithConstraints(Modifier.safeDrawingPadding().padding(20.dp,24.dp,20.dp,20.dp)) {
        val wide = maxWidth>maxHeight
        Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            if(progress!=null) Row(Modifier.padding(top=8.dp),Arrangement.spacedBy(6.dp)) {
                progress.forEach { Box(Modifier.weight(1f).height(4.dp).background(if(it) colors.primary else colors.surfaceContainerHighest,CircleShape)) }
            }
            if(wide) Row(Modifier.weight(1f).padding(top=24.dp),Arrangement.spacedBy(32.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),Arrangement.spacedBy(12.dp),content=art)
                Column(Modifier.weight(1f).fillMaxHeight(),Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),Arrangement.spacedBy(12.dp),content=content)
                    row()
                }
            }
            else {
                // Full width, so centred content is centred on screen.
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),Arrangement.spacedBy(12.dp)) { art(); content() }
                buttons()
            }
        }
    } }
}

@Composable
private fun Header(icon:Int?, title:String, text:String?) = Column(Modifier.padding(4.dp,4.dp,4.dp,0.dp),Arrangement.spacedBy(14.dp)) {
    val colors = MaterialTheme.colorScheme
    if(icon!=null) Box(Modifier.size(64.dp).background(colors.secondaryContainer,RoundedCornerShape(20.dp)),Alignment.Center) {
        Icon(painterResource(icon),null,Modifier.size(32.dp),colors.onSecondaryContainer)
    }
    Text(title,Modifier.semantics { heading() },style=MaterialTheme.typography.displaySmall)
    if(text!=null) Text(text,color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodyLarge)
}

// A navigation mode as a picture only, Kinn's chin with its buttons or handle (bar); Android's settings make the choice, so
// nothing here looks tappable. The mode that is on now is highlighted.
@Composable
private fun Mode(modifier:Modifier, title:String, current:Boolean, bar:@Composable RowScope.()->Unit) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.background(if(current) colors.primaryContainer else colors.surfaceContainerHigh,RoundedCornerShape(24.dp)).padding(10.dp,14.dp),
        Arrangement.spacedBy(10.dp),Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(colors.primaryContainer,colors.tertiaryContainer))),Alignment.BottomCenter) {
            Row(Modifier.fillMaxWidth().height(22.dp).background(Color.Black),Arrangement.SpaceEvenly,Alignment.CenterVertically,bar)
        }
        Text(title,color=if(current) colors.onPrimaryContainer else colors.onSurface,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyLarge)
        Text(string(if(current) R.string.on_now else R.string.off),Modifier.background(if(current) colors.surfaceBright else Color.Transparent,CircleShape).padding(10.dp,3.dp),
            if(current) colors.primary else colors.onSurfaceVariant,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.labelMedium)
    }
}

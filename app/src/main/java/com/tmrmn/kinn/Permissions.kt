@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// How each permission is presented, shared by its Settings row, its page and onboarding.
class Permission(val title:Int, val icon:Int, val does:List<Pair<Int,Int>>, val nevers:List<Pair<Int,Int>>)

private val offline = R.drawable.ic_cloud_off to R.string.offline
val permissions = mapOf(
    Step.Bar to Permission(R.string.accessibility,R.drawable.ic_shield,listOf(
        R.drawable.ic_layers to R.string.draw,
        R.drawable.ic_touch_app to R.string.act,
        R.drawable.ic_web_asset to R.string.fullscreen,
        R.drawable.ic_select_window to R.string.windows,
        R.drawable.ic_grid_view to R.string.front),
        listOf(R.drawable.ic_visibility_off to R.string.content,offline)),
    Step.Smooth to Permission(R.string.smooth,R.drawable.ic_bolt,listOf(
        R.drawable.ic_layers to R.string.place,
        R.drawable.ic_adjust to R.string.told),
        listOf(R.drawable.ic_visibility_off to R.string.overlay,offline)),
    Step.Usage to Permission(R.string.recent_apps,R.drawable.ic_dock_to_bottom,listOf(
        R.drawable.ic_grid_view to R.string.usage_read),
        listOf(R.drawable.ic_visibility_off to R.string.usage_inside,offline)),
)

// Permission counts as on when granted, even before consent is recorded (onboarding asks for that).
fun Context.granted(s:Step) = Setup.done(this,s) || Setup.consentOnly(this,s)

// A permission page's status line for on and off, the button to Android's settings when on, and a footnote.
class Status(val on:Int, val off:Int, val action:Int, val note:Int)

val statuses = mapOf(
    Step.Bar to Status(R.string.bar_on,R.string.bar_off,R.string.open_accessibility,R.string.bar_note),
    Step.Smooth to Status(R.string.smooth_on,R.string.smooth_off,R.string.manage,R.string.smooth_note),
    Step.Usage to Status(R.string.usage_on,R.string.usage_off,R.string.manage,R.string.usage_note),
)

// "Turn on" on a permission page: the disclosure first while consent is missing, else straight to Android's settings.
fun turnOn(c:Context, nav:Nav, step:Step) {
    if(step==Step.Bar && !Setup.consented(c,step)) nav.open(Page.AgreeBar)
    else Setup.open(c,step)
}

// What a permission is used for and what Kinn never does with it.
@Composable
fun Uses(step:Step) {
    val p = permissions.getValue(step)
    fun rows(list:List<Pair<Int,Int>>) = list.map { (icon,text) -> @Composable { s:ListItemShapes -> Item(s,icon,string(text)) } }.toTypedArray()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section(string(R.string.uses),*rows(p.does))
        Section(string(R.string.never),*rows(p.nevers))
    }
}

// Consent to a newer text while the permission is already on: it says so, and what changed since the user last agreed.
@Composable
fun Renewal(step:Step, inset:Dp) = Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
    OnNotice(string(statuses.getValue(step).on))
    if(Setup.outdated(context(),step)) Note(string(R.string.whats_new),inset)
}

@Composable
fun PermissionPage(step:Step) {
    val c = context()
    val nav = LocalNav.current
    val colors = MaterialTheme.colorScheme
    val on = c.granted(step)
    val only = Setup.consentOnly(c,step)
    val status = statuses.getValue(step)
    val big = Modifier.fillMaxWidth().heightIn(min=56.dp)

    Screen(string(permissions.getValue(step).title)) {
        item {
            // Green when on; red only while Kinn can't work, neutral for an optional permission that is off.
            if(only) Renewal(step,16.dp)
            else if(on) OnNotice(string(status.on))
            else (if(step.required) colors.errorContainer to colors.onErrorContainer else colors.secondaryContainer to colors.onSecondaryContainer)
                .let { (bg,fg) -> Notice(onOff(false),string(status.off),bg,fg,string(R.string.turn_on)) { turnOn(c,nav,step) } }
        }
        item { Uses(step) }
        // The big button stays in both states (Dennis): "Turn on" repeats the card's action, filled, where people look for it.
        item {
            // Agreeing is all that's left; the page then shows the usual on state.
            if(only) Button({ Setup.consent(c,step) },big) { Text(string(R.string.agree_continue)) }
            else if(on) FilledTonalButton({ Setup.open(c,step) },big) { Text(string(status.action)) }
            else Button({ turnOn(c,nav,step) },big) { Text(string(R.string.turn_on)) }
        }
        item { Note(string(status.note)) }
    }
}

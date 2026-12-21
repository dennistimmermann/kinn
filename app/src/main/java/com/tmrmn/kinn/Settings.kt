@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

// Design A7, with A15/A16 replacing the hero while Kinn can't work.
@Composable
fun Settings() {
    val c = context()
    val nav = LocalNav.current
    val prefs = c.prefs
    val colors = MaterialTheme.colorScheme
    val gestures = !Setup.done(c,Step.Navigation)
    val service = c.granted(Step.Bar)
    val on = prefs.getBoolean("on",true)
    val direct = prefs.getBoolean("direct",false)
    val apps = prefs.getStringSet("except",emptySet())!!.size
    val radius = prefs.getInt("radius",-2)
    val theme = prefs.getInt("theme",0)
    val colouring = prefs.getInt("colours",0)

    Screen(string(R.string.app_name),lockup=true) {
        // One problem at a time: navigation first, as Kinn can't work under gestures even with its service on.
        if(gestures) item {
            Notice(string(R.string.gestures_title),string(R.string.gestures_text),
                colors.secondaryContainer,colors.onSecondaryContainer,string(R.string.open_navigation)) { Setup.open(c,Step.Navigation) }
        }
        else if(!service) item {
            Notice(string(R.string.off_title),string(R.string.off_text),
                colors.errorContainer,colors.onErrorContainer,string(R.string.turn_on)) { turnOn(c,nav,Step.Bar) }
        }
        // The switch only means something while Kinn can run; the notices above say how to fix that first.
        if(!gestures && service) item { MainSwitch(string(R.string.use),on) { c.turn(it) } }
        item {
            Section(string(R.string.visibility),
                { PrefSwitch(it,R.drawable.ic_home,string(R.string.hide_home),"home",string(R.string.hide_home_summary),initial=true) },
                { PrefSwitch(it,R.drawable.ic_keyboard,string(R.string.hide_typing),"typing") },
                { PrefSwitch(it,R.drawable.ic_landscape,string(R.string.hide_landscape),"landscape") },
                { Link(it,R.drawable.ic_grid_view,string(R.string.hide_apps),if(apps==0) string(R.string.none) else pluralStringResource(R.plurals.apps,apps,apps),Page.Apps) },
                { Link(it,R.drawable.ic_contrast,string(R.string.theme_hide),string(themes[theme]),Page.Theme) },
                { PrefSwitch(it,R.drawable.ic_battery_saver,string(R.string.saver_off),"saver") },
            )
        }
        item {
            Section(string(R.string.appearance),
                { Link(it,R.drawable.ic_rounded_corner,string(R.string.radius),when(radius) { -1 -> string(R.string.radius_matches); -2 -> string(R.string.radius_half); 0 -> string(R.string.square); else -> stringResource(R.string.dp,radius) },Page.Radius) },
                { Link(it,R.drawable.ic_palette,string(R.string.colours),string(colourings.getOrElse(colouring) { colourings[0] }),Page.Colours) },
                { Link(it,R.drawable.ic_brightness,string(R.string.icon_brightness),if(prefs.getInt("brightness",80)<0) string(R.string.brightness_follow) else stringResource(R.string.percent,c.brightness()),Page.Brightness) },
            )
        }
        item {
            Section(string(R.string.behaviour),
                { Link(it,R.drawable.ic_alt_route,string(R.string.taps),string(presses[if(direct) 1 else 0].first),Page.Press) },
                { Link(it,R.drawable.ic_animation,string(R.string.shift),if(!c.shifting()) onOff(false) else stringResource(R.string.percent,c.range()),Page.Shift) },
            )
        }
        item {
            Section(string(R.string.gestures),
                { Link(it,R.drawable.ic_touch_long,string(R.string.hold),summary(Kind.Hold),Page.Holds) },
                { Link(it,R.drawable.ic_swipe,string(R.string.swipe),summary(Kind.Swipe),Page.Swipes) },
            )
        }
        item {
            Section(string(R.string.extras),
                { Link(it,R.drawable.ic_dock_to_bottom,string(R.string.app_bar),if(!c.dockOn()) onOff(false) else if(!c.dockUsed()) string(R.string.not_used) else if(c.recentDock()) string(R.string.recent_apps) else c.dockApps().size.let { pluralStringResource(R.plurals.apps,it,it) },Page.AppBar) },
            )
        }
        item {
            Section(string(R.string.permissions),*permissions.map { (step,p) ->
                @Composable { s:ListItemShapes -> Link(s,p.icon,string(p.title),onOff(c.granted(step)),Page.entries.first { it.step==step }) }
            }.toTypedArray())
        }
        item {
            Section(string(R.string.about),
                { Support(it) },
                { Link(it,R.drawable.ic_info,string(R.string.about_app),stringResource(R.string.version_summary,c.version),Page.About) },
            )
        }
    }
}

// Long press and Swipe: Off, the kind's default ("System actions", "App bar") while every gesture is at its default, else one or
// two gestures that do something by name ("Back: Screenshot", "Up: App bar, Left: Previous app"), or how many.
@Composable
private fun summary(kind:Kind):String {
    val c = context()
    if(!c.prefs.getBoolean(kind.pref,false)) return onOff(false)
    val picked = kind.rows.map { it to c.picked(it.gesture) }
    val dock = c.dockOn()
    // Swipe's default is the App bar, which says so while it is off.
    if(picked.all { (h,a) -> a==h.gesture.default }) return string(if(kind.standard==R.string.app_bar) kind.label(Action.AppBar,dock) else kind.standard)
    val parts = picked.filter { it.second!=Action.System }.map { (h,a) -> stringResource(R.string.hold_pair,string(h.name),string(kind.label(a,dock))) }
    return when(parts.size) {
        0 -> string(R.string.none)
        1 -> parts[0]
        2 -> stringResource(R.string.hold_two,parts[0],parts[1])
        else -> pluralStringResource(R.plurals.hold_count,parts.size,parts.size)
    }
}

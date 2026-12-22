@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

// The main screen (design A7): sections Appearance, Behaviour, Gestures, Extras, Permissions and About, under a notice
// while Kinn's service is off. In gesture navigation (C1) Tap handling, Gestures, Extras and Recent apps, which need
// Android's buttons, give way to one card about 3-button navigation.
@Composable
fun Settings() {
    val c = context()
    val nav = LocalNav.current
    val prefs = c.prefs
    val colors = MaterialTheme.colorScheme
    val gestures = c.gestures()
    val service = c.granted(Step.Bar)
    val on = prefs.getBoolean("on",true)
    val byAndroid = c.byAndroid()
    val radius = prefs.getInt("radius",-2)
    val colouring = prefs.getInt("colours",0)

    Screen(string(R.string.app_name),lockup=true) {
        if(!service) item {
            Notice(string(R.string.off_title),string(R.string.off_text),
                colors.errorContainer,colors.onErrorContainer,string(R.string.turn_on)) { turnOn(c,nav,Step.Bar) }
        }
        // The switch only means something while Kinn can run; the notice above says how to fix that first.
        if(service) item { MainSwitch(string(R.string.use),on) { c.turn(it) } }
        item {
            Section(string(R.string.appearance),
                { Link(it,R.drawable.ic_rounded_corner,string(R.string.radius),when(radius) { -1 -> string(R.string.radius_matches); -2 -> string(R.string.radius_half); 0 -> string(R.string.square); else -> stringResource(R.string.dp,radius) },Page.Radius) },
                { Link(it,R.drawable.ic_palette,string(R.string.colours),string(colourings.getOrElse(colouring) { colourings[0] }),Page.Colours) },
                { Link(it,R.drawable.ic_brightness,string(R.string.icon_brightness),if(prefs.getInt("brightness",80)<0) string(R.string.brightness_follow) else stringResource(R.string.percent,c.brightness()),Page.Brightness) },
            )
        }
        item {
            // When Kinn shows (hidden or switched off) first, then how it handles touches; last Android's own mode, which Kinn only links to.
            Section(string(R.string.behaviour),*listOfNotNull<@Composable (ListItemShapes)->Unit>(
                { Link(it,R.drawable.ic_visibility_off,string(R.string.hide_kinn),hiding(),Page.Hide) },
                { PrefSwitch(it,R.drawable.ic_battery_saver,string(R.string.saver_off),"saver") },
                if(gestures) null else { { Link(it,R.drawable.ic_alt_route,string(R.string.taps),string(handlers[if(byAndroid) 1 else 0].first),Page.Taps) } },
                { Link(it,R.drawable.ic_animation,string(R.string.shift),if(!c.shifting()) onOff(false) else stringResource(R.string.percent,c.range()),Page.Shift) },
                { Item(it,R.drawable.ic_touch_app,string(R.string.navigation_mode),string(if(gestures) R.string.gesture_navigation else R.string.button_navigation),onClick={ Setup.open(c,Step.Navigation) }) },
            ).toTypedArray())
        }
        if(gestures) item {
            Info(R.drawable.ic_swipe,string(R.string.extras_buttons_only),colors.secondaryContainer,colors.onSecondaryContainer,string(R.string.change)) {
                Setup.open(c,Step.Navigation)
            }
        }
        else {
            item {
                Section(string(R.string.gestures),
                    { Link(it,R.drawable.ic_touch_long,string(R.string.long_press),summary(Kind.LongPress),Page.LongPress) },
                    { Link(it,R.drawable.ic_swipe,string(R.string.swipe),summary(Kind.Swipe),Page.Swipe) },
                )
            }
            item {
                Section(string(R.string.extras),
                    { Link(it,R.drawable.ic_dock_to_bottom,string(R.string.dock),if(!c.dockOn()) onOff(false) else if(byAndroid) string(R.string.needs_kinn) else if(!c.dockUsed()) string(R.string.not_used) else if(c.recentDock()) string(R.string.recent_apps) else c.dockApps().size.let { pluralStringResource(R.plurals.apps,it,it) },Page.Dock) },
                )
            }
        }
        item {
            Section(string(R.string.permissions),*permissions.filterKeys { it in Setup.steps(c) }.map { (step,p) ->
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

// Long press and Swipe: Off, Needs taps handled by Kinn while Android's bar takes them, the kind's default ("System actions",
// "Dock") while every gesture is at its default, else one or two gestures that do something by name ("Back: Screenshot",
// "Up: Dock, Left: Previous app"), or how many; a gesture set to the Dock while it is off does nothing, so it isn't named.
@Composable
private fun summary(kind:Kind):String {
    val c = context()
    if(!c.prefs.getBoolean(kind.pref,false)) return onOff(false)
    if(c.byAndroid()) return string(R.string.needs_kinn)
    // Swipe's default is the Dock, which says so while it is off.
    if(kind.rows.all { c.picked(it.gesture)==it.gesture.default }) return string(if(kind.standard==R.string.dock) kind.label(Action.Dock,c.dockOn()) else kind.standard)
    val parts = kind.rows.map { it to c.action(it.gesture) }.filter { it.second!=Action.System }.map { (h,a) -> stringResource(R.string.gesture_pair,string(h.name),string(kind.label(a))) }
    return when(parts.size) {
        0 -> string(R.string.none)
        1 -> parts[0]
        2 -> stringResource(R.string.gesture_two,parts[0],parts[1])
        else -> pluralStringResource(R.plurals.action_count,parts.size,parts.size)
    }
}

// Hide Kinn: its active rules in the page's order, the first two by name and then how many more ("Home screen, keyboard and
// 2 more"), or Never.
@Composable
private fun hiding():String {
    val c = context()
    val prefs = c.prefs
    val apps = prefs.getStringSet("hiddenApps",emptySet())!!.size
    val parts = listOf(
        prefs.getBoolean("home",true) to string(R.string.short_home),
        // In gesture navigation Kinn always hides while the keyboard is open, so the switch is left out.
        (!c.gestures() && prefs.getBoolean("keyboard",false)) to string(R.string.short_keyboard),
        prefs.getBoolean("landscape",false) to string(R.string.short_landscape),
        (apps>0) to pluralStringResource(R.plurals.apps,apps,apps),
        (prefs.getInt("theme",0)!=0) to string(R.string.short_theme),
    ).filter { it.first }.map { it.second }
    val text = when(parts.size) {
        0 -> string(R.string.theme_never)
        1 -> parts[0]
        2 -> stringResource(R.string.hide_two,parts[0],parts[1])
        else -> pluralStringResource(R.plurals.hide_more,parts.size-2,parts[0],parts[1],parts.size-2)
    }
    // Names are written as they read inside the list; the first one starts the summary.
    return text.replaceFirstChar { it.titlecase(c.resources.configuration.locales[0]) }
}

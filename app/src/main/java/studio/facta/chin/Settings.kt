@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package studio.facta.chin

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Design A7, with A15/A16 replacing the hero while Chin can't work.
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

    Screen(string(R.string.app_name),lockup=true) {
        // One problem at a time: navigation first, as Chin can't work under gestures even with its service on.
        if(gestures) item {
            Notice(string(R.string.gestures_title),string(R.string.gestures_text),
                colors.secondaryContainer,colors.onSecondaryContainer,string(R.string.open_navigation)) { Setup.open(c,Step.Navigation) }
        }
        else if(!service) item {
            Notice(string(R.string.off_title),string(R.string.off_text),
                colors.errorContainer,colors.onErrorContainer,string(R.string.turn_on)) { turnOn(c,nav,Step.Bar) }
        }
        // The switch only means something while Chin can run; the notices above say how to fix that first.
        if(!gestures && service) item {
            Surface(checked=on,onCheckedChange={ prefs.edit().putBoolean("on",it).apply() },modifier=switch,shape=RoundedCornerShape(28.dp),color=colors.primaryContainer) {
                Row(Modifier.heightIn(min=80.dp).padding(20.dp,16.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(string(R.string.use),Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                    Switch(on,null,mute)
                }
            }
        }
        item {
            Section(string(R.string.visibility),
                { PrefSwitch(it,R.drawable.ic_home,string(R.string.hide_home),"home",string(R.string.hide_home_summary),initial=true) },
                { PrefSwitch(it,R.drawable.ic_keyboard,string(R.string.hide_typing),"typing") },
                { Link(it,R.drawable.ic_grid_view,string(R.string.hide_apps),if(apps==0) string(R.string.none) else pluralStringResource(R.plurals.apps,apps,apps),Page.Apps) },
                { Link(it,R.drawable.ic_contrast,string(R.string.theme_show),string(themes[theme]),Page.Theme) },
            )
        }
        item {
            Section(string(R.string.behaviour),
                { Link(it,R.drawable.ic_touch_app,string(R.string.taps),string(presses[if(direct) 1 else 0].first),Page.Press) },
                { Link(it,R.drawable.ic_open_with,string(R.string.shift),if(!c.shifting()) onOff(false) else stringResource(R.string.percent,c.range()),Page.Shift) },
            )
        }
        item {
            Section(string(R.string.appearance),
                { Link(it,R.drawable.ic_rounded_corner,string(R.string.radius),when(radius) { -1 -> string(R.string.radius_matches); -2 -> string(R.string.radius_half); 0 -> string(R.string.square); else -> stringResource(R.string.dp,radius) },Page.Radius) },
                { Link(it,R.drawable.ic_brightness,string(R.string.icon_brightness),if(prefs.getInt("brightness",100)<0) string(R.string.brightness_follow) else stringResource(R.string.percent,c.brightness()),Page.Brightness) },
            )
        }
        item {
            Section(string(R.string.permissions),*permissions.map { (step,p) ->
                @Composable { s:ListItemShapes -> Link(s,p.icon,string(p.title),onOff(c.granted(step)),Page.entries.first { it.step==step }) }
            }.toTypedArray())
        }
        item {
            Section(string(R.string.about),
                { Item(it,R.drawable.ic_coffee,string(R.string.coffee),string(R.string.coffee_summary),{ c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://ko-fi.com/tmrmn"))) }) },
                { Link(it,R.drawable.ic_info,string(R.string.about_app),stringResource(R.string.version_summary,c.version),Page.About) },
            )
        }
    }
}


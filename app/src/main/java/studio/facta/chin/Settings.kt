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
    val radius = prefs.getInt("radius",-1)

    Screen("Chin") {
        // One problem at a time: navigation first, as Chin can't work under gestures even with its service on.
        if(gestures) item {
            Notice("Gesture navigation is on","Chin replaces the Back, Home and Recents buttons, so it needs 3‑button navigation.",
                colors.secondaryContainer,colors.onSecondaryContainer,"Open navigation settings") { c.startActivity(Setup.intent(c,Step.Navigation)) }
        }
        else if(!service) item {
            Notice("Chin is off","Chin’s accessibility service is off. Android also turns it off after a force stop. Your settings are kept.",
                colors.errorContainer,colors.onErrorContainer,"Turn on") { turnOn(c,nav,Step.Bar) }
        }
        // The switch only means something while Chin can run; the notices above say how to fix that first.
        if(!gestures && service) item {
            Surface(checked=on,onCheckedChange={ prefs.edit().putBoolean("on",it).apply() },modifier=switch,shape=RoundedCornerShape(28.dp),color=colors.primaryContainer) {
                Row(Modifier.heightIn(min=80.dp).padding(20.dp,16.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text("Use Chin",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                    Switch(on,null,mute)
                }
            }
        }
        item {
            Section("Visibility",
                { PrefSwitch(it,R.drawable.ic_home,"Hide on the Home screen","home","Includes recent apps") },
                { PrefSwitch(it,R.drawable.ic_keyboard,"Hide while typing","typing") },
                { Link(it,R.drawable.ic_grid_view,"Hide in selected apps",when(apps) { 0 -> "None"; 1 -> "1 app"; else -> "$apps apps" },Page.Apps) },
            )
        }
        item { Section("Behaviour",{ Link(it,R.drawable.ic_touch_app,"When you tap a button",presses[if(direct) 1 else 0],Page.Press) }) }
        item {
            Section("Appearance",
                { Link(it,R.drawable.ic_rounded_corner,"Corner radius",when { radius<0 -> "Matches system"; radius==0 -> "Square"; else -> "$radius dp" },Page.Radius) },
                { Link(it,R.drawable.ic_width,"Side margins",if(prefs.contains("margin")) "${prefs.getInt("margin",11)}%" else "Matches system",Page.Margins) },
            )
        }
        item {
            Section("Permissions",*permissions.map { (step,p) ->
                @Composable { s:ListItemShapes -> Link(s,p.icon,p.title,onOff(c.granted(step)),Page.entries.first { it.step==step }) }
            }.toTypedArray())
        }
        item {
            Section("About",
                { Item(it,R.drawable.ic_coffee,"Buy me a coffee","Chin is free. Support it on Ko-fi.",{ c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://ko-fi.com/tmrmn"))) }) },
                { Link(it,R.drawable.ic_info,"About Chin","Version ${c.version}",Page.About) },
            )
        }
    }
}


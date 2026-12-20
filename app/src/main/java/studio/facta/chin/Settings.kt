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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// Design A7, with A15/A16 replacing the hero while Chin can't work.
@Composable
fun Settings() {
    val c = context()
    val prefs = c.prefs
    val colors = MaterialTheme.colorScheme
    val gestures = !Setup.done(c,Step.Navigation)
    val service = c.granted(Step.Bar)
    val on = prefs.getBoolean("on",true)
    val direct = prefs.getBoolean("direct",false)
    val apps = prefs.getStringSet("except",emptySet())!!.size
    val radius = prefs.getInt("radius",-1)

    Screen("Chin") {
        if(gestures) item {
            Notice("Gesture navigation is on","Chin replaces the Back, Home and Recents buttons, so it needs 3‑button navigation.",
                "Open navigation settings",Step.Navigation,colors.secondaryContainer,colors.onSecondaryContainer)
        }
        if(!service) item {
            Notice("Chin is turned off","Android switched off Chin’s accessibility service, for example after a force stop. Your settings are kept.",
                "Turn on again",Step.Bar,colors.errorContainer,colors.onErrorContainer)
        }
        if(!gestures && service) item { Hero(on,c.granted(Step.Tracking)) }
        // The switch only means something while Chin can run; the notices above say how to fix that first.
        if(!gestures && service) item {
            Surface(checked=on,onCheckedChange={ prefs.edit().putBoolean("on",it).apply() },shape=RoundedCornerShape(28.dp),color=colors.primaryContainer) {
                Row(Modifier.heightIn(min=80.dp).padding(20.dp,16.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text("Use Chin",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                    Switch(on,null)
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
        item { Section("Behaviour",{ Link(it,R.drawable.ic_touch_app,"When you press a button",presses[if(direct) 1 else 0],Page.Press) }) }
        item {
            Section("Appearance",
                { Link(it,R.drawable.ic_rounded_corner,"Corner radius",when { radius<0 -> "Matches your display"; radius==0 -> "Square"; else -> "$radius dp" },Page.Radius) },
                { Link(it,R.drawable.ic_width,"Side margins",if(prefs.contains("margin")) "${prefs.getInt("margin",11)} %" else "Matches Android",Page.Margins) },
            )
        }
        item {
            Section("Permissions",*permissions.map { (step,p) ->
                @Composable { s:ListItemShapes -> Link(s,p.icon,p.title,onOff(c.granted(step)),Page.entries.first { it.step==step }) }
            }.toTypedArray())
        }
        item {
            Section(null,
                { Link(it,R.drawable.ic_info,"About",c.version,Page.About) },
                { Item(it,R.drawable.ic_coffee,"Chin is free — buy me a coffee",onClick={ c.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://ko-fi.com/tmrmn"))) }) },
            )
        }
    }
}

@Composable
private fun Hero(on:Boolean, windowList:Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape=RoundedCornerShape(32.dp),color=colors.primaryContainer) {
        Row(Modifier.padding(20.dp),Arrangement.spacedBy(20.dp),Alignment.CenterVertically) {
            Phone(102.dp)
            Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text(if(on) "Chin is on" else "Chin is off",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                Text("Covers the navigation bar with a black backdrop and rounded corners",style=MaterialTheme.typography.bodyMedium)
                if(windowList) Surface(shape=RoundedCornerShape(16.dp),color=colors.surface,contentColor=colors.primary) {
                    Row(Modifier.padding(12.dp,6.dp),Arrangement.spacedBy(6.dp),Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_my_location),null,Modifier.size(16.dp))
                        Text(permissions.getValue(Step.Tracking).title,style=MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

// Why Chin can't work right now, with the Settings screen that fixes it.
@Composable
private fun Notice(title:String, text:String, action:String, step:Step, container:Color, content:Color) {
    val c = context()
    Surface(shape=RoundedCornerShape(28.dp),color=container,contentColor=content) {
        Column(Modifier.padding(20.dp,18.dp),Arrangement.spacedBy(10.dp)) {
            Text(title,style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            Text(text,style=MaterialTheme.typography.bodyMedium)
            Button({ c.startActivity(Setup.intent(c,step)) },colors=ButtonDefaults.buttonColors(content,container)) { Text(action) }
        }
    }
}

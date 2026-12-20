@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package studio.facta.chin

import android.content.Context
import android.content.Intent
import android.view.Gravity
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// Sub-pages opened from Settings: A8 Apps, A9 Radius, A11 Margins, A12–A14 as one page per permission Step, Press and About.

// Same look as Ui.kt's rows, for rows its helpers don't cover (app icons, radio rows with a summary).
@Composable
private fun bright() = MaterialTheme.colorScheme.surfaceBright.let { ListItemDefaults.segmentedColors(containerColor=it,selectedContainerColor=it) }

private class App(val name:String, val pkg:String, val icon:ImageBitmap)

private fun Context.launcherApps():List<App> {
    val size = dp(40)
    return packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
        .map { it.activityInfo }.filter { it.packageName!=packageName }.distinctBy { it.packageName }
        .map { App(it.loadLabel(packageManager).toString(),it.packageName,it.loadIcon(packageManager).toBitmap(size,size).asImageBitmap()) }
        .sortedBy { it.name.lowercase() }
}

@Composable
fun AppsPage() {
    val c = context()
    val prefs = c.prefs
    val except = prefs.getStringSet("except",emptySet())!!
    val apps by produceState<List<App>?>(null) { value = withContext(Dispatchers.IO) { c.launcherApps() } }
    var query by rememberSaveable { mutableStateOf("") }
    // getStringSet's set must not be modified, so each change writes a copy.
    fun hide(pkg:String,on:Boolean) = prefs.edit().putStringSet("except",except.toMutableSet().apply { if(on) add(pkg) else remove(pkg) }).apply()

    Screen("Hide in selected apps") {
        item { Note("Chin slides away while one of these apps is in front, and Android’s own bar shows.") }
        item {
            TextField(query,{ query=it },Modifier.fillMaxWidth(),placeholder={ Text("Search apps") },singleLine=true,
                leadingIcon={ Icon(painterResource(R.drawable.ic_search),null) },shape=RoundedCornerShape(28.dp),
                colors=TextFieldDefaults.colors(focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
        }
        val shown = apps?.filter { it.name.contains(query.trim(),true) } ?: return@Screen
        item {
            Section(null,*shown.map { a -> @Composable { s:ListItemShapes ->
                val on = a.pkg in except
                SegmentedListItem(checked=on,onCheckedChange={ v:Boolean -> hide(a.pkg,v) },shapes=s,leadingContent={ Image(a.icon,null,Modifier.size(40.dp)) },
                    trailingContent={ Switch(on,null) },colors=bright()) { Text(a.name) }
            } }.toTypedArray())
        }
    }
}

// Chin's real bar and corners at full size on the bottom of a wallpaper-like card, redrawn on every preference change.
@Composable
private fun Preview() {
    val colors = MaterialTheme.colorScheme
    AndroidView({ FrameLayout(it) },Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(28.dp))
        .background(Brush.linearGradient(listOf(colors.primaryContainer,colors.tertiaryContainer)))) { frame ->
        tick.intValue
        val c = frame.context
        val bar = c.dp(48)
        frame.removeAllViews()
        frame.addView(c.row(),FrameLayout.LayoutParams(-1,bar,Gravity.BOTTOM))
        val r = c.radius()
        if(r>0) frame.addView(Corners(c),FrameLayout.LayoutParams(-1,r,Gravity.BOTTOM).apply { bottomMargin=bar })
    }
}

// Radio rows with a summary (A9).
@Composable
private fun Choices(options:List<Pair<String,String>>, selected:Int, pick:(Int)->Unit) =
    Section(null,*options.mapIndexed { i,(title,summary) -> @Composable { s:ListItemShapes ->
        SegmentedListItem(selected=i==selected,onClick={ pick(i) },shapes=s,leadingContent={ RadioButton(i==selected,null) },
            supportingContent={ Text(summary) },colors=bright()) { Text(title) }
    } }.toTypedArray())

// A titled slider card (A9, A11) for an integer setting.
@Composable
private fun Adjust(title:String, value:Int, range:IntRange, unit:String, change:(Int)->Unit, done:()->Unit={}) {
    val colors = MaterialTheme.colorScheme
    Surface(shape=RoundedCornerShape(28.dp),color=colors.surfaceBright) {
        Column(Modifier.padding(18.dp),Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
                Text("$value $unit",color=colors.primary,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyLarge)
            }
            Slider(value.toFloat(),{ it.roundToInt().let { v -> if(v!=value) change(v) } },valueRange=range.first.toFloat()..range.last.toFloat(),onValueChangeFinished=done)
            Row {
                Text("${range.first} $unit",Modifier.weight(1f),colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                Text("${range.last} $unit",color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun RadiusPage() {
    val c = context()
    val prefs = c.prefs
    val radius = prefs.getInt("radius",-1)
    // Kept apart from the value, so a custom radius dragged to 0 stays Custom.
    var mode by rememberSaveable { mutableIntStateOf(when { radius<0 -> 0; radius==0 -> 2; else -> 1 }) }
    fun set(dp:Int?) = prefs.edit().apply { if(dp==null) remove("radius") else putInt("radius",dp) }.apply()

    Screen("Corner radius") {
        item { Preview() }
        item {
            Choices(listOf("Match your display" to "Uses the system’s corner radius","Custom" to "Pick a radius below","Square" to "No rounded corners"),mode) {
                // Custom starts from the radius shown now.
                if(it==1 && mode!=1) set((c.radius()/c.resources.displayMetrics.density).roundToInt())
                if(it!=1) set(if(it==0) null else 0)
                mode = it
            }
        }
        if(mode==1) item { Adjust("Custom radius",radius.coerceAtLeast(0),0..68,"dp",{ set(it) }) }
    }
}

@Composable
fun MarginsPage() {
    val c = context()
    val prefs = c.prefs
    val custom = prefs.contains("margin")
    // Chin's bar goes see-through while the slider is held, to line its keys up with Android's; never left that way.
    DisposableEffect(Unit) { onDispose { BarService.live?.dim(false) } }

    Screen("Side margins") {
        item { Preview() }
        item {
            Choices(listOf("Match Android" to "Uses the spacing of Android’s own buttons","Custom" to "Pick a margin below"),if(custom) 1 else 0) {
                prefs.edit().apply { if(it==0) remove("margin") else if(!custom) putInt("margin",c.margin().roundToInt()) }.apply()
            }
        }
        if(custom) {
            item {
                Adjust("Margins",prefs.getInt("margin",11),0..23,"%",{
                    BarService.live?.dim(true)
                    prefs.edit().putInt("margin",it).apply()
                }) { BarService.live?.dim(false) }
            }
            item { Note("At 11 % the buttons sit where Android’s own do on this Pixel.") }
        }
    }
}

// A12–A14: the status line for on and off, the button to Android's settings when on, and the footnote for on and off.
private class Status(val on:String, val off:String, val action:String, val note:String?, val offNote:String?=note)

private val statuses = mapOf(
    Step.Bar to Status("Chin draws the bar and handles your taps","Chin can’t draw its bar","Open Accessibility settings",
        "If you force-stop Chin, Android turns this off. You can turn it on again here."),
    Step.Smooth to Status("Chin catches changes to Android’s bar sooner","Chin catches changes to Android’s bar a little later","Manage permission",
        "Android calls this permission Display over other apps. Without it, Chin follows within a frame after taps, and up to 0.2 s later otherwise."),
    Step.Tracking to Status("Chin also covers Android’s bar when it shows briefly","Android’s bar can show briefly when you swipe up in fullscreen apps","Open Accessibility settings",
        null,"Turning it on asks you to agree first, then opens Accessibility settings. Android will say it can view and control the screen."),
)

@Composable
fun PermissionPage(step:Step) {
    val c = context()
    val nav = LocalNav.current
    val colors = MaterialTheme.colorScheme
    val on = c.granted(step)
    val status = statuses.getValue(step)
    val wide = Modifier.fillMaxWidth().height(56.dp)

    Screen(permissions.getValue(step).title) {
        item {
            // Fixed success green when on, as the theme has no green role; error colours when off.
            val dark = isSystemInDarkTheme()
            Surface(shape=RoundedCornerShape(28.dp),
                color=if(on) Color(if(dark) 0xFF1E4D2B else 0xFFC4EED0) else colors.errorContainer,
                contentColor=if(on) Color(if(dark) 0xFFB6F2C3 else 0xFF0B3D1E) else colors.onErrorContainer) {
                Column(Modifier.fillMaxWidth().heightIn(min=80.dp).padding(20.dp,16.dp),Arrangement.spacedBy(2.dp,Alignment.CenterVertically)) {
                    Text(onOff(on),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
                    Text(if(on) status.on else status.off,style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item { Uses(step) }
        item {
            if(on) FilledTonalButton({ c.startActivity(Setup.intent(c,step)) },wide) { Text(status.action) }
            else Button({ turnOn(c,nav,step) },wide) { Text("Turn on") }
        }
        (if(on) status.note else status.offNote)?.let { item { Note(it) } }
    }
}

@Composable
fun PressPage() {
    val prefs = context().prefs
    val direct = prefs.getBoolean("direct",false)
    val choose = { v:Boolean -> prefs.edit().putBoolean("direct",v).apply() }
    Screen("When you press a button") {
        item {
            Section(null,
                { RadioItem(it,presses[0],!direct) { choose(false) } },
                { RadioItem(it,presses[1],direct) { choose(true) } },
            )
        }
        item { Note("Straight to Android: everything Android’s buttons do works, like holding Home for Circle to Search without window list access. Chin shows no press.") }
    }
}

// Third-party parts Chin ships, all Apache-2.0 (THIRD_PARTY_NOTICES.md); each opens its notice with the licence text.
private val notices = listOf(
    "Android navigation icons" to "Copyright (C) 2018 The Android Open Source Project\n\nChin’s fallback Back, Home and Recents icons are SystemUI’s ic_sysbar_back, ic_sysbar_home and ic_sysbar_recent, filled plain white instead of SystemUI’s tone colour.",
    "Material Symbols" to "Copyright Google LLC\n\nChin’s icons are Material Symbols (Outlined), unchanged.",
    "AndroidX and Jetpack Compose" to "Copyright The Android Open Source Project",
    "Kotlin" to "Copyright JetBrains s.r.o. and Kotlin Programming Language contributors",
)

@Composable
fun AboutPage() {
    val c = context()
    // Title and text of the licence dialog, when open.
    var open by remember { mutableStateOf<Pair<String,String>?>(null) }
    // Joins hard-wrapped lines so the text reflows; blank lines stay.
    fun raw(id:Int) = c.resources.openRawResource(id).bufferedReader().use { it.readText() }.replace(Regex("(?<!\\n)\\n(?!\\n)[ \\t]*")," ")
    val apache = "Apache License 2.0"

    Screen("About") {
        item {
            Section(null,
                { Item(it,R.drawable.ic_info,c.version) },
                { Item(it,R.drawable.ic_person,"Made by Dennis Timmermann") },
                { Item(it,R.drawable.ic_license,"Licence","MIT",{ open = "Licence" to raw(R.raw.mit) }) },
            )
        }
        item {
            Section("Acknowledgements",*notices.map { (title,notice) -> @Composable { s:ListItemShapes ->
                Item(s,R.drawable.ic_license,title,apache,{ open = title to notice+"\n\n"+apache+"\n"+raw(R.raw.apache) })
            } }.toTypedArray())
        }
    }

    val (title,text) = open ?: return
    AlertDialog({ open=null },{ TextButton({ open=null }) { Text("Close") } },title={ Text(title) },
        text={ Text(text,Modifier.verticalScroll(rememberScrollState()),style=MaterialTheme.typography.bodySmall) })
}

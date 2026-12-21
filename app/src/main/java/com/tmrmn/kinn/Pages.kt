@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// Sub-pages opened from Settings: A8 Apps, A9 Radius, Brightness, Colours, Shift, one page per permission Step, Press, Long press
// (Holds and one Hold page per button), Theme and About.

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

    // Rows sit SegmentedGap apart like a Section; the items above them add their own space.
    Screen(string(R.string.hide_apps),ListItemDefaults.SegmentedGap) {
        item { Note(string(R.string.apps_note)) }
        item {
            TextField(query,{ query=it },Modifier.fillMaxWidth().padding(vertical=12.dp),placeholder={ Text(string(R.string.search_apps)) },singleLine=true,
                leadingIcon={ Icon(painterResource(R.drawable.ic_search),null) },
                trailingIcon={ if(query.isNotEmpty()) IconButton({ query="" }) { Icon(painterResource(R.drawable.ic_close),string(R.string.clear_search)) } },
                shape=RoundedCornerShape(28.dp),
                colors=TextFieldDefaults.colors(focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent))
        }
        val shown = apps?.filter { it.name.contains(query.trim(),true) }
        when {
            shown==null -> item { Box(Modifier.fillMaxWidth().padding(24.dp),Alignment.Center) { LoadingIndicator() } }
            shown.isEmpty() -> item { Note(string(R.string.no_apps)) }
            else -> items(shown.size,{ shown[it].pkg }) { i ->
                val a = shown[i]
                val on = a.pkg in except
                SegmentedListItem(checked=on,onCheckedChange={ v:Boolean -> hide(a.pkg,v) },shapes=segment(i,shown.size),modifier=switch,
                    leadingContent={ Image(a.icon,null,Modifier.size(40.dp)) },trailingContent={ Switched(on) },colors=rowColors()) { Text(a.name) }
            }
        }
    }
}

private val centred = Modifier.fillMaxWidth().wrapContentWidth()

// Radio rows with a summary (A9).
@Composable
private fun Choices(options:List<Pair<Int,Int>>, selected:Int, pick:(Int)->Unit) =
    Section(null,*options.mapIndexed { i,(title,summary) -> @Composable { s:ListItemShapes ->
        SegmentedListItem(selected=i==selected,onClick={ pick(i) },shapes=s,modifier=radio,leadingContent={ RadioButton(i==selected,null,mute) },
            supportingContent=if(summary==0) null else { { Text(string(summary)) } },colors=rowColors()) { Text(string(title)) }
    } }.toTypedArray(),modifier=Modifier.selectableGroup())

// A titled slider card (A9, Brightness) for an integer setting; unit is a string resource that formats the value; steps as
// Slider's (stops between the ends).
@Composable
private fun Adjust(title:String, value:Int, range:IntRange, unit:Int, change:(Int)->Unit, steps:Int=0) {
    val shown = stringResource(unit,value)
    Tuner(title,shown,range,unit) {
        // The thumb follows the finger itself: driven only by the stored int, a drag that rebuilds Kinn's bar on every
        // step left it stuck. Saved values snap to whole units.
        var drag by remember { mutableStateOf<Float?>(null) }
        Slider(drag ?: value.toFloat(),{ drag=it; it.roundToInt().let { v -> if(v!=value) change(v) } },
            Modifier.semantics { contentDescription=title; stateDescription=shown },
            valueRange=range.first.toFloat()..range.last.toFloat(),steps=steps,onValueChangeFinished={ drag=null })
    }
}

// Adjust with two handles; moving reports the value of the handle that moved, and null when let go.
@Composable
private fun AdjustRange(title:String, value:IntRange, range:IntRange, unit:Int, change:(IntRange)->Unit, moving:(Int?)->Unit) {
    val shown = stringResource(unit,value.first)+" – "+stringResource(unit,value.last)
    Tuner(title,shown,range,unit) {
        var drag by remember { mutableStateOf<ClosedFloatingPointRange<Float>?>(null) }
        RangeSlider(drag ?: value.first.toFloat()..value.last.toFloat(),{ r ->
                val v=r.start.roundToInt()..r.endInclusive.roundToInt()
                if(v.first!=value.first) moving(v.first) else if(v.last!=value.last) moving(v.last)
                drag=r
                if(v!=value) change(v) },
            Modifier.semantics { contentDescription=title; stateDescription=shown },
            valueRange=range.first.toFloat()..range.last.toFloat(),onValueChangeFinished={ drag=null; moving(null) })
    }
}

// A slider's card: title and value, the slider, and the range's ends below.
@Composable
private fun Tuner(title:String, shown:String, range:IntRange, unit:Int, slider:@Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape=RoundedCornerShape(28.dp),color=colors.surfaceBright) {
        Column(Modifier.padding(18.dp),Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
                Text(shown,color=colors.primary,fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyLarge)
            }
            slider()
            Row {
                Text(stringResource(unit,range.first),Modifier.weight(1f),colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
                Text(stringResource(unit,range.last),color=colors.onSurfaceVariant,style=MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun RadiusPage() {
    val c = context()
    val prefs = c.prefs
    val radius = prefs.getInt("radius",-2)
    // Kept apart from the value, so a custom radius dragged to 0 stays Custom.
    var mode by rememberSaveable { mutableIntStateOf(when(radius) { -1 -> 0; -2 -> 1; 0 -> 3; else -> 2 }) }
    fun set(dp:Int) = prefs.edit().putInt("radius",dp).apply()

    Screen(string(R.string.radius)) {
        item { Preview(centred) }
        item {
            Choices(listOf(R.string.match to R.string.match_summary,R.string.half to R.string.half_summary,
                R.string.custom to R.string.custom_summary,R.string.square to R.string.square_summary),mode) {
                // Custom starts from the radius shown now.
                if(it==2 && mode!=2) set((c.radius()/c.resources.displayMetrics.density).roundToInt())
                if(it!=2) set(listOf(-1,-2,0,0)[it])
                mode = it
            }
        }
        if(mode==2) item { Adjust(string(R.string.custom_radius),radius.coerceAtLeast(0),0..68,R.string.dp,{ set(it) }) }
    }
}

@Composable
fun BrightnessPage() {
    val c = context()
    val prefs = c.prefs
    val follow = prefs.getInt("brightness",80)<0
    // Read here, not inside the item: an item whose captures haven't changed isn't recomposed on a preference change.
    val level = c.brightness()
    val span = c.span()
    // The end being dragged, shown in the preview instead of the live brightness.
    var end by remember { mutableStateOf<Int?>(null) }

    Screen(string(R.string.icon_brightness)) {
        item { Preview(centred,end) }
        item {
            Choices(listOf(R.string.brightness_follow to 0,R.string.custom to 0),if(follow) 0 else 1) {
                // Custom comes back with its last value; kept apart, since "brightness" is -1 while following.
                if((it==0)==follow) return@Choices
                if(it==0) prefs.edit().putInt("brightnessCustom",level).putInt("brightness",-1).apply()
                else prefs.edit().putInt("brightness",prefs.getInt("brightnessCustom",80)).apply()
            }
        }
        if(follow) item { AdjustRange(string(R.string.range),span,0..100,R.string.percent,
            { prefs.edit().putInt("brightnessMin",it.first).putInt("brightnessMax",it.last).apply() },{ end=it }) }
        if(!follow) item { Adjust(string(R.string.brightness),level,0..100,R.string.percent,{ prefs.edit().putInt("brightness",it).apply() }) }
    }
}

// "Colours" (see colours()): white on black, the wallpaper colours' swatches in light, dark or the system's mode, or custom
// bar and button colours.
@Composable
fun ColoursPage() {
    val c = context()
    val prefs = c.prefs
    val mode = prefs.getInt("colours",0)
    // Read here, not inside the items (see BrightnessPage).
    val swatchMode = prefs.getInt("swatchMode",0)
    val swatches = c.swatches(c.swatchDark(isSystemInDarkTheme()))
    val seed = prefs.getInt("seed",0).takeIf { it in swatches.indices } ?: 0
    val parts = listOf("bar" to R.string.bar,"key" to R.string.buttons)
    val values = parts.map { (key) -> hsl.map { prefs.getInt(key+it,0) } }

    Screen(string(R.string.colours)) {
        item { Preview(centred) }
        item {
            Choices(colourings.map { it to 0 },mode) {
                if(it==mode) return@Choices
                val e = prefs.edit().putInt("colours",it)
                // The first Custom starts from the colours shown now; after that it keeps its own, also while unused.
                if(it==2 && !prefs.contains("barHue")) c.colours().toList().forEachIndexed { i,colour ->
                    val f = FloatArray(3).also { f -> ColorUtils.colorToHSL(colour,f) }
                    listOf(f[0],f[1]*100,f[2]*100).forEachIndexed { j,v -> e.putInt(parts[i].first+hsl[j],v.roundToInt()) }
                }
                e.apply()
            }
        }
        if(mode==1) item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                swatchModes.forEachIndexed { i,(title,value) ->
                    SegmentedButton(value==swatchMode,{ prefs.edit().putInt("swatchMode",value).apply() },
                        SegmentedButtonDefaults.itemShape(i,swatchModes.size)) { Text(string(title)) }
                }
            }
        }
        if(mode==1) item { Swatches(swatches.map { it.shown.map(::Color) },seed) { prefs.edit().putInt("seed",it).apply() } }
        if(mode==2) parts.forEachIndexed { i,(key,title) ->
            item { Picker(string(title),values[i]) { j,v -> prefs.edit().putInt(key+hsl[j],v).apply() } }
        }
    }
}

// The wallpaper colours as Pixel's Wallpaper & style shows them: a circle with its primary colour on top, secondary bottom
// left and tertiary bottom right, ringed when selected.
@Composable
private fun Swatches(swatches:List<List<Color>>, selected:Int, pick:(Int)->Unit) {
    val ring = MaterialTheme.colorScheme.primary
    Surface(shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.surfaceBright) {
        Row(Modifier.fillMaxWidth().padding(12.dp).selectableGroup(),Arrangement.SpaceEvenly) {
            swatches.forEachIndexed { i,(primary,secondary,tertiary) ->
                val name = stringResource(R.string.swatch,i+1)
                Canvas(Modifier.size(64.dp).clip(CircleShape).selectable(i==selected,role=Role.RadioButton) { pick(i) }
                    .semantics { contentDescription=name }) {
                    val r = size.minDimension/2
                    // Selected: a ring with a gap, and the swatch shrinks inside it.
                    val inner = if(i==selected) r-8.dp.toPx() else r-4.dp.toPx()
                    if(i==selected) drawCircle(ring,r-2.dp.toPx(),style=Stroke(2.dp.toPx()))
                    val box = Rect(center,inner)
                    drawArc(primary,180f,180f,true,box.topLeft,box.size)
                    drawArc(secondary,90f,90f,true,box.topLeft,box.size)
                    drawArc(tertiary,0f,90f,true,box.topLeft,box.size)
                }
            }
        }
    }
}

// Custom colour: hue, saturation and lightness in one card, under its title. Each track shows where its slider leads (a
// rainbow, grey to the colour, black through the colour to white), so the ends need no labels.
@Composable
private fun Picker(title:String, values:List<Int>, change:(Int,Int)->Unit) {
    val (h,s,l) = values.map { it.toFloat() }
    fun hsl(h:Float,s:Float,l:Float) = Color.hsl(h.coerceIn(0f,360f),s/100,l/100)
    val tracks = listOf(
        (0..12).map { hsl(it*30f,100f,50f) },
        listOf(hsl(h,0f,l),hsl(h,100f,l)),
        listOf(hsl(h,s,0f),hsl(h,s,50f),hsl(h,s,100f)))
    val titles = listOf(R.string.hue,R.string.saturation,R.string.lightness)
    Surface(shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.surfaceBright) {
        Column(Modifier.padding(18.dp),Arrangement.spacedBy(4.dp)) {
            Text(title,style=MaterialTheme.typography.titleMedium)
            values.forEachIndexed { i,value ->
                val title = string(titles[i])
                val shown = stringResource(if(i==0) R.string.degrees else R.string.percent,value)
                Row {
                    Text(title,Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                    Text(shown,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
                }
                // Follows the finger itself, as in Adjust.
                var drag by remember { mutableStateOf<Float?>(null) }
                // The gradient is drawn behind a slider whose own track is clear.
                Box(contentAlignment=Alignment.Center) {
                    Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp)).background(Brush.horizontalGradient(tracks[i])))
                    Slider(drag ?: value.toFloat(),{ drag=it; it.roundToInt().let { v -> if(v!=value) change(i,v) } },
                        Modifier.semantics { contentDescription=title; stateDescription=shown },
                        valueRange=0f..if(i==0) 360f else 100f,onValueChangeFinished={ drag=null },
                        colors=SliderDefaults.colors(activeTrackColor=Color.Transparent,inactiveTrackColor=Color.Transparent))
                }
            }
        }
    }
}

// Burn-in protection: on or off (pref "shiftOn", default on One UI only) and its range (pref "shift", kept while off).
@Composable
fun ShiftPage() {
    val c = context()
    val on = c.shifting()
    val range = c.range()

    Screen(string(R.string.shift)) {
        item { Shift(on,centred) }
        item { Choices(listOf(R.string.off to 0,R.string.on to 0),if(on) 1 else 0) { c.prefs.edit().putBoolean("shiftOn",it==1).apply() } }
        if(on) item { Adjust(string(R.string.shift_offset),range,10..100,R.string.percent,{ c.prefs.edit().putInt("shift",it).apply() },8) }
        item { Note(string(R.string.shift_note)) }
    }
}

// A permission page's status line for on and off, the button to Android's settings when on, and a footnote.
class Status(val on:Int, val off:Int, val action:Int, val note:Int)

val statuses = mapOf(
    Step.Bar to Status(R.string.bar_on,R.string.bar_off,R.string.open_accessibility,R.string.bar_note),
    Step.Smooth to Status(R.string.smooth_on,R.string.smooth_off,R.string.manage,R.string.smooth_note),
)

@Composable
fun PermissionPage(step:Step) {
    val c = context()
    val nav = LocalNav.current
    val colors = MaterialTheme.colorScheme
    val on = c.granted(step)
    val status = statuses.getValue(step)

    Screen(string(permissions.getValue(step).title)) {
        item {
            // Green when on; red only while Kinn can't work, neutral for an optional permission that is off.
            if(on) OnNotice(string(status.on))
            else (if(step.required) colors.errorContainer to colors.onErrorContainer else colors.secondaryContainer to colors.onSecondaryContainer)
                .let { (bg,fg) -> Notice(onOff(false),string(status.off),bg,fg,string(R.string.turn_on)) { turnOn(c,nav,step) } }
        }
        item { Uses(step) }
        // The big button stays in both states (Dennis): "Turn on" repeats the card's action, filled, where people look for it.
        item {
            if(on) FilledTonalButton({ Setup.open(c,step) },Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text(string(status.action)) }
            else Button({ turnOn(c,nav,step) },Modifier.fillMaxWidth().heightIn(min=56.dp)) { Text(string(R.string.turn_on)) }
        }
        item { Note(string(status.note)) }
    }
}

@Composable
fun PressPage() {
    val prefs = context().prefs
    val direct = prefs.getBoolean("direct",false)

    Screen(string(R.string.taps)) {
        item { Taps(direct,centred) }
        item { Choices(presses,if(direct) 1 else 0) { prefs.edit().putBoolean("direct",it==1).apply() } }
        item { Note(string(R.string.press_note)) }
    }
}

// Back, Home and Recents on the Long press pages: Android's view id, name, glyph (Kinn's bundled icon), what holding it does
// in Android itself, and its page.
class Held(val id:String, val name:Int, val icon:Int, val own:Int, val page:Page)
val helds = listOf(
    Held("back",R.string.back,R.drawable.nav_back,R.string.hold_own,Page.HoldBack),
    Held("home",R.string.home,R.drawable.nav_home,R.string.hold_home_own,Page.HoldHome),
    Held("recent_apps",R.string.recents,R.drawable.nav_recent,R.string.hold_own,Page.HoldRecents),
)

// "Long press": what holding each button does (see Hold); only Forward sees a hold, so with taps passing through the rows
// are disabled under a notice that leads to Tap handling.
@Composable
fun HoldsPage() {
    val c = context()
    val nav = LocalNav.current
    val colors = MaterialTheme.colorScheme
    val direct = c.prefs.getBoolean("direct",false)
    // Read here, not inside the items (see BrightnessPage).
    val picked = helds.map { c.hold(it.id) }

    Screen(string(R.string.hold)) {
        item { Holds(null,centred) }
        if(direct) item {
            Notice(string(R.string.hold_needs),string(R.string.hold_needs_text),colors.secondaryContainer,colors.onSecondaryContainer,
                string(R.string.change)) { nav.open(Page.Press) }
        }
        item {
            Section(null,*helds.mapIndexed { i,h -> @Composable { s:ListItemShapes ->
                Link(s,h.icon,string(h.name),string(picked[i].title),h.page,enabled=!direct)
            } }.toTypedArray())
        }
        if(!direct) item { Note(string(R.string.hold_note)) }
    }
}

// "Hold Back", "Hold Home", "Hold Recents": the action for one button (its pref in holdPrefs).
@Composable
fun HoldPage(held:Held) {
    val c = context()
    val picked = c.hold(held.id)

    Screen(stringResource(R.string.hold_title,string(held.name))) {
        item { Holds(helds.indexOf(held),centred) }
        item {
            Choices(Hold.entries.map { it.title to if(it==Hold.System) held.own else 0 },picked.ordinal) {
                c.prefs.edit().putInt(holdPrefs.getValue(held.id),it).apply()
            }
        }
    }
}

// "Hide by theme": Kinn hides in the dark or the light system theme, or never (pref "theme", see themes).
@Composable
fun ThemePage() {
    val prefs = context().prefs
    val theme = prefs.getInt("theme",0)

    Screen(string(R.string.theme_hide)) {
        item { Themes(theme,centred) }
        item { Choices(themes.map { it to 0 },theme) { prefs.edit().putInt("theme",it).apply() } }
    }
}

// Third-party parts Kinn ships (THIRD_PARTY_NOTICES.md): title, notice, and licence name and text; each opens its notice
// with the licence text. Their texts stay English (legal notices), so they are untranslatable resources.
private val apacheLicence = R.string.apache to R.raw.apache
private val notices = listOf(
    Triple(R.string.notice_icons,R.string.notice_icons_text,apacheLicence),
    Triple(R.string.notice_symbols,R.string.notice_symbols_text,apacheLicence),
    Triple(R.string.notice_androidx,R.string.notice_androidx_text,apacheLicence),
    Triple(R.string.notice_material,R.string.notice_material_text,apacheLicence),
    Triple(R.string.notice_kotlin,R.string.notice_kotlin_text,apacheLicence),
    Triple(R.string.notice_unbounded,R.string.notice_unbounded_text,R.string.ofl to R.raw.ofl),
)

@Composable
fun AboutPage() {
    val c = context()
    // Title and text of the licence dialog, when open.
    var open by remember { mutableStateOf<Pair<String,String>?>(null) }
    var taps by remember { mutableIntStateOf(0) }
    // Joins hard-wrapped lines so the text reflows; blank lines stay.
    fun raw(id:Int) = c.resources.openRawResource(id).bufferedReader().use { it.readText() }.replace(Regex("(?<!\\n)\\n(?!\\n)[ \\t]*")," ")
    val licence = string(R.string.licence)

    Screen(string(R.string.about)) {
        item {
            Section(null,
                // Easter egg: five taps celebrate again.
                { Item(it,R.drawable.ic_info,string(R.string.version),c.version,{ if(++taps%5==0) BarService.live?.celebrate() }) },
                { Item(it,R.drawable.ic_person,string(R.string.made_by)) },
                { Item(it,R.drawable.ic_license,licence,string(R.string.mit),{ open = licence to raw(R.raw.mit) }) },
            )
        }
        item {
            Section(string(R.string.acknowledgements),*notices.map { (title,notice,licence) -> @Composable { s:ListItemShapes ->
                val name = string(title)
                val text = string(notice)
                val kind = string(licence.first)
                Item(s,R.drawable.ic_license,name,kind,{ open = name to text+"\n\n"+kind+"\n"+raw(licence.second) })
            } }.toTypedArray())
        }
    }

    val (title,text) = open ?: return
    AlertDialog({ open=null },{ TextButton({ open=null }) { Text(string(R.string.close)) } },title={ Text(title) },
        text={ Text(text,Modifier.verticalScroll(rememberScrollState()),style=MaterialTheme.typography.bodySmall) })
}

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.zIndex
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// Sub-pages opened from Settings: Hide Kinn (with A8 Apps and Theme), A9 Radius, Colours, Brightness, Taps, Shift, Long press and
// Swipe (KindPage and one GesturePage per gesture), Dock (and its picker) and About; the permission pages are in Permissions.kt.

private class App(val name:String, val pkg:String, val icon:ImageBitmap)

private fun Context.app(info:ActivityInfo) = App(info.loadLabel(packageManager).toString(),info.packageName,roundIcon(info,dp(40)).asImageBitmap())

private fun Context.launcherApps():List<App> =
    packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
        .map { it.activityInfo }.filter { it.packageName!=packageName }.distinctBy { it.packageName }
        .map(::app).sortedBy { it.name.lowercase() }

@Composable
fun AppsPage() {
    val prefs = context().prefs
    val hidden = prefs.getStringSet("hiddenApps",emptySet())!!
    // getStringSet's set must not be modified, so each change writes a copy.
    AppList(string(R.string.hide_apps),string(R.string.apps_note),{ it in hidden }) { pkg,on ->
        prefs.edit().putStringSet("hiddenApps",hidden.toMutableSet().apply { if(on) add(pkg) else remove(pkg) }).apply()
    }
}

// Where the Dock's picker adds apps, from a tap on a free spot of the Dock (Main); -1 adds at the end.
var insert = -1

// The Dock's picker: up to Dock.most apps, added where the Dock was tapped or at the end.
@Composable
fun PickPage() {
    val c = context()
    val pinned = c.dockApps()
    DisposableEffect(Unit) { onDispose { insert = -1 } }
    AppList(string(R.string.choose_apps),string(R.string.pick_note,Dock.most),{ it in pinned },{ it !in pinned && pinned.size>=Dock.most }) { pkg,on ->
        c.saveDock(if(!on) pinned-pkg else pinned.toMutableList().apply { if(insert in 0..size) add(insert++,pkg) else add(pkg) })
    }
}

// Every launcher app with a switch, searchable; full: rows that can't be switched on now.
@Composable
private fun AppList(title:String, note:String, on:(String)->Boolean, full:(String)->Boolean={ false }, set:(String,Boolean)->Unit) {
    val c = context()
    val apps by produceState<List<App>?>(null) { value = withContext(Dispatchers.IO) { c.launcherApps() } }
    var query by rememberSaveable { mutableStateOf("") }

    // Rows sit SegmentedGap apart like a Section; the items above them add their own space.
    Screen(title,ListItemDefaults.SegmentedGap) {
        item { Note(note) }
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
                val checked = on(a.pkg)
                SegmentedListItem(checked=checked,onCheckedChange={ v:Boolean -> set(a.pkg,v) },shapes=segment(i,shown.size),modifier=switch,enabled=!full(a.pkg),
                    leadingContent={ Image(a.icon,null,Modifier.size(40.dp)) },trailingContent={ Switched(checked) },colors=rowColors()) { Text(a.name) }
            }
        }
    }
}

private val centred = Modifier.fillMaxWidth().wrapContentWidth()

// The answers to "Hide by theme" (pref "theme"): 0 never hidden, 1 hidden in dark theme, 2 hidden in light theme.
val themes = listOf(R.string.theme_never,R.string.theme_hide_dark,R.string.theme_hide_light)

// The answers to "Colours" (pref "colours", see colours()).
val colourings = listOf(R.string.standard,R.string.wallpaper_colours,R.string.custom)
// The answers to the swatches' mode, in the order shown, as pref "swatchMode" values (see swatchDark()).
val swatchModes = listOf(R.string.light to 1,R.string.dark to 2,R.string.system to 0)

// The two answers to "Tap handling" (pref "byAndroid", false = the first; the second is the default), each with its explanation.
val handlers = listOf(R.string.handled_kinn to R.string.handled_kinn_summary,R.string.handled_android to R.string.handled_android_summary)

// A page's card for sliders and swatches.
@Composable
private fun Panel(content:@Composable ()->Unit) = Surface(shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.surfaceBright,content=content)

// Radio rows with a summary (A9), under an optional title.
@Composable
// enabled: whether option i can be picked; glow: how far option i is tinted for a highlight (0 to 1).
private fun Choices(options:List<Pair<Int,Int>>, selected:Int, title:String?=null, enabled:(Int)->Boolean={ true }, glow:(Int)->Float={ 0f }, pick:(Int)->Unit) =
    Section(title,*options.mapIndexed { i,(title,summary) -> @Composable { s:ListItemShapes ->
        SegmentedListItem(selected=i==selected,onClick={ pick(i) },shapes=s,modifier=radio,enabled=enabled(i),leadingContent={ RadioButton(i==selected,null,mute,enabled=enabled(i)) },
            supportingContent=if(summary==0) null else { { Text(string(summary)) } },
            colors=rowColors(lerp(MaterialTheme.colorScheme.surfaceBright,MaterialTheme.colorScheme.secondaryContainer,glow(i)))) { Text(string(title)) }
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
    Panel {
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
            Choices(listOf(R.string.brightness_follow to 0,R.string.fixed to 0),if(follow) 0 else 1) {
                // Fixed comes back with its last value; kept apart, since "brightness" is -1 while following.
                if((it==0)==follow) return@Choices
                if(it==0) prefs.edit().putInt("brightnessFixed",level).putInt("brightness",-1).apply()
                else prefs.edit().putInt("brightness",prefs.getInt("brightnessFixed",80)).apply()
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
        if(mode==1) item { Note(string(R.string.colours_note)) }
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
    Panel {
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
    Panel {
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

@Composable
fun TapsPage() {
    val c = context()
    val prefs = c.prefs
    val byAndroid = c.byAndroid()
    val nav = LocalNav.current
    // From a NeedsKinn notice, "Handled by Kinn" pulses twice once the page has slid in.
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if(!nav.flash) return@LaunchedEffect
        delay(300)
        repeat(2) { pulse.animateTo(1f,tween(250)); pulse.animateTo(0f,tween(250)) }
    }

    Screen(string(R.string.taps)) {
        item { Taps(byAndroid,centred) }
        item { Choices(handlers,if(byAndroid) 1 else 0,glow={ if(it==0) pulse.value else 0f }) { prefs.edit().putBoolean("byAndroid",it==1).apply() } }
        item { Note(string(R.string.taps_note)) }
    }
}

// A row on the Long press and Swipe pages: its gesture, name, glyph, what Action.System does for it (0 for nothing to add), its page
// and, for a swipe, that page's title (long presses use "Hold %1$s").
class GestureRow(val gesture:Gesture, val name:Int, val icon:Int, val own:Int, val page:Page, val title:Int=0)
// The Long press and Swipe pages: title, switch and its label, what Action.System is called there, the main screen's summary while
// every gesture is at its default, the notice's text for taps handled by Android, the note and the rows.
enum class Kind(val title:Int, val use:Int, val first:Int, val standard:Int, val needs:Int, val note:Int, val page:Page, val rows:List<GestureRow>) {
    LongPress(R.string.long_press,R.string.use_long_press,R.string.system_action,R.string.long_press_default,R.string.long_press_needs,R.string.long_press_note,Page.LongPress,listOf(
        GestureRow(Gesture.Back,R.string.back,R.drawable.nav_back,R.string.android_own,Page.LongPressBack),
        GestureRow(Gesture.Home,R.string.home,R.drawable.nav_home,R.string.home_own,Page.LongPressHome),
        GestureRow(Gesture.Recents,R.string.recents,R.drawable.nav_recent,R.string.android_own,Page.LongPressRecents))),
    Swipe(R.string.swipe,R.string.use_swipe,R.string.nothing,R.string.dock,R.string.swipe_needs,R.string.swipe_note,Page.Swipe,listOf(
        GestureRow(Gesture.Up,R.string.up,R.drawable.ic_arrow_upward,0,Page.SwipeUp,R.string.swipe_up),
        GestureRow(Gesture.Left,R.string.left,R.drawable.ic_arrow_back,0,Page.SwipeLeft,R.string.swipe_left),
        GestureRow(Gesture.Right,R.string.right,R.drawable.ic_arrow_forward,0,Page.SwipeRight,R.string.swipe_right)));

    // The kind's switch, shared by its gestures.
    val pref get() = rows[0].gesture.on
}
// An action's name on a kind's pages; with dock false (the Dock off) Dock reads "Dock (off)".
fun Kind.label(a:Action, dock:Boolean=true) = if(a==Action.System) first else if(a==Action.Dock && !dock) R.string.dock_off else a.title

// What a feature still needs, with a button to the page that sets it up.
@Composable
private fun Needs(title:Int, text:Int, action:Int, page:Page, flash:Boolean=false) {
    val nav = LocalNav.current
    val colors = MaterialTheme.colorScheme
    Notice(string(title),string(text),colors.secondaryContainer,colors.onSecondaryContainer,string(action)) { nav.open(page,flash) }
}
// Only taps handled by Kinn see long presses and swipes: with taps handled by Android, this notice leads to Tap handling.
@Composable
private fun NeedsKinn(text:Int) = Needs(R.string.needs_kinn,text,R.string.change,Page.Taps,true)

// The header picture: a row's gesture (its index), or null for each in turn.
@Composable
private fun Kind.Art(row:Int?) = if(this==Kind.LongPress) LongPresses(row,centred) else Swipes(row,centred)

// "Long press" and "Swipe": the switch, then what each gesture does; with the switch off the rows are disabled; with taps handled
// by Android the switch too, shown off under NeedsKinn (its pref kept for Kinn's taps).
@Composable
fun KindPage(kind:Kind) {
    val c = context()
    val byAndroid = c.byAndroid()
    val on = !byAndroid && c.prefs.getBoolean(kind.pref,false)
    // Read here, not inside the items (see BrightnessPage).
    val picked = kind.rows.map { c.picked(it.gesture) }
    val dock = c.dockOn()

    Screen(string(kind.title)) {
        item { kind.Art(null) }
        if(byAndroid) item { NeedsKinn(kind.needs) }
        item { MainSwitch(string(kind.use),on,!byAndroid) { c.prefs.edit().putBoolean(kind.pref,it).apply() } }
        item {
            Section(null,*kind.rows.mapIndexed { i,h -> @Composable { s:ListItemShapes ->
                Link(s,h.icon,string(h.name),string(kind.label(picked[i],dock)),h.page,enabled=on)
            } }.toTypedArray())
        }
        if(!byAndroid) item { Note(string(kind.note)) }
    }
}

// "Hold Back", "Swipe up", …: the action for one gesture (its pref).
@Composable
fun GesturePage(kind:Kind, row:GestureRow) {
    val c = context()
    val picked = c.picked(row.gesture)
    val on = c.dockOn()

    Screen(if(row.title!=0) string(row.title) else stringResource(R.string.long_press_title,string(row.name))) {
        item { kind.Art(kind.rows.indexOf(row)) }
        item {
            // Dock is greyed out while it is off; a gesture set to it keeps it.
            Choices(Action.entries.map { kind.label(it) to when { it==Action.System -> row.own; it==Action.Dock && !on -> R.string.dock_first; else -> 0 } },
                picked.ordinal,enabled={ on || it!=Action.Dock.ordinal }) {
                c.prefs.edit().putInt(row.gesture.pref,it).apply()
            }
        }
    }
}

// "Dock": its apps (pref "dockSource"): the recent ones, or the pinned ones in order with drag
// handles to reorder, buttons to remove and Add app (the picker); its position above or below the buttons (pref "dockAbove");
// NeedsKinn as on the Long press page, with everything disabled as there; its switch (pref "dock"), the rest disabled while off; while on, a notice while no gesture
// opens it, and for the recent apps a notice while Usage access is off.
@Composable
fun DockPage() {
    val c = context()
    val nav = LocalNav.current
    val prefs = c.prefs
    val byAndroid = c.byAndroid()
    val on = !byAndroid && c.dockOn()
    val fade = if(on) 1f else .38f
    val above = prefs.getBoolean("dockAbove",false)
    val recent = c.recentDock()
    val pinned = c.dockApps()
    // Loaded again only when the set of apps changes, so a new order shows at once.
    val loaded by produceState(mapOf<String,App>(),pinned.toSet()) { value = withContext(Dispatchers.IO) { pinned.mapNotNull { c.entry(it)?.let(c::app) }.associateBy { it.pkg } } }
    // The order while a handle is dragged, the dragged app, how far it is from its slot, and a row's pitch.
    var order by remember { mutableStateOf<List<App>?>(null) }
    var held by remember { mutableStateOf<String?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    var pitch by remember { mutableFloatStateOf(1f) }
    val list = order ?: pinned.mapNotNull(loaded::get)
    val current by rememberUpdatedState(list)
    val gap = with(LocalDensity.current) { ListItemDefaults.SegmentedGap.toPx() }
    fun move(from:Int, to:Int) = current.toMutableList().apply { add(to,removeAt(from)) }
    val up = stringResource(R.string.move_up); val down = stringResource(R.string.move_down)

    Screen(string(R.string.dock)) {
        item { Raised(above,centred) }
        if(byAndroid) item { NeedsKinn(R.string.swipe_needs) }
        item { MainSwitch(string(R.string.use_dock),on,!byAndroid) { prefs.edit().putBoolean("dock",it).apply() } }
        if(on && !c.dockUsed()) item { Needs(R.string.unused,R.string.unused_text,R.string.set_up,Page.Swipe) }
        item { Choices(listOf(R.string.pinned_apps to 0,R.string.recent_apps to R.string.recent_summary),if(recent) 1 else 0,string(R.string.app_list),{ on }) {
            prefs.edit().putInt("dockSource",it).apply()
            // Recent apps asks for Usage access as it is picked; the notice below stays if it isn't given.
            if(it==1 && !Setup.done(c,Step.Usage)) nav.open(Page.Usage)
        } }
        if(on && recent && !Setup.done(c,Step.Usage)) item { Needs(R.string.usage_needs,R.string.usage_needs_text,R.string.turn_on,Page.Usage) }
        if(!recent) item {
            Column(verticalArrangement=Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                list.forEachIndexed { i,a ->
                    // Keyed by app, so a swap moves its row instead of handing its drag to the neighbour (which cancels it).
                    key(a.pkg) {
                        val dragged = a.pkg==held
                        val actions = if(!on) listOf() else listOfNotNull(
                            CustomAccessibilityAction(up) { c.saveDock(move(i,i-1).map { it.pkg }); true }.takeIf { i>0 },
                            CustomAccessibilityAction(down) { c.saveDock(move(i,i+1).map { it.pkg }); true }.takeIf { i<list.lastIndex })
                        SegmentedListItem(segment(i,list.size+1),modifier=Modifier.onSizeChanged { pitch=it.height+gap }.zIndex(if(dragged) 1f else 0f)
                                .graphicsLayer { translationY=if(dragged) shift else 0f }.semantics { customActions=actions },
                            leadingContent={ Row(Modifier.alpha(fade),verticalAlignment=Alignment.CenterVertically) {
                                // Dragged past half a row, it swaps with its neighbour; saved when let go.
                                Icon(painterResource(R.drawable.ic_drag_indicator),stringResource(R.string.reorder,a.name),Modifier.size(40.dp,48.dp)
                                    .pointerInput(a.pkg,on) { if(on) detectVerticalDragGestures(
                                        onDragStart={ order=current; held=a.pkg; shift=0f },
                                        onDragEnd={ order?.let { o -> c.saveDock(o.map { it.pkg }) }; order=null; held=null },
                                        onDragCancel={ order=null; held=null }) { change,d ->
                                        change.consume()
                                        shift+=d
                                        val at = current.indexOfFirst { it.pkg==a.pkg }
                                        if(shift>pitch/2 && at<current.lastIndex) { order=move(at,at+1); shift-=pitch }
                                        if(shift<-pitch/2 && at>0) { order=move(at,at-1); shift+=pitch }
                                    } }.wrapContentSize())
                                Image(a.icon,null,Modifier.padding(start=4.dp).size(40.dp))
                            } },
                            trailingContent={ IconButton({ c.saveDock(pinned-a.pkg) },enabled=on) { Icon(painterResource(R.drawable.ic_close),stringResource(R.string.remove,a.name)) } },
                            colors=rowColors()) { Text(a.name,Modifier.alpha(fade),style=MaterialTheme.typography.titleMedium) }
                    }
                }
                Item(segment(list.size,list.size+1),R.drawable.ic_add,string(R.string.add_app),stringResource(R.string.up_to,Dock.most),
                    { nav.open(Page.Pick) },enabled=on && pinned.size<Dock.most)
            }
        }
        item { Choices(listOf(R.string.above_buttons to 0,R.string.below_buttons to 0),if(above) 0 else 1,string(R.string.position),{ on }) { prefs.edit().putBoolean("dockAbove",it==0).apply() } }
        if(!byAndroid) item { Note(string(R.string.dock_note)) }
    }
}

// "Hide Kinn": when Kinn slides away; the switches, then the pages for apps and theme.
@Composable
fun HidePage() {
    val c = context()
    val prefs = c.prefs
    // In gesture navigation Kinn always hides while the keyboard is open: no switch, no note.
    val gestures = c.gestures()
    val apps = prefs.getStringSet("hiddenApps",emptySet())!!.size
    val theme = prefs.getInt("theme",0)

    Screen(string(R.string.hide_kinn)) {
        item { Graphic(centred,hide=true) }
        item {
            Section(null,*listOfNotNull<@Composable (ListItemShapes)->Unit>(
                { PrefSwitch(it,R.drawable.ic_home,string(R.string.hide_home),"home",string(R.string.hide_home_summary),initial=true) },
                if(gestures) null else { { PrefSwitch(it,R.drawable.ic_keyboard,string(R.string.hide_keyboard),"keyboard") } },
                { PrefSwitch(it,R.drawable.ic_landscape,string(R.string.hide_landscape),"landscape") },
            ).toTypedArray())
        }
        item {
            Section(null,
                { Link(it,R.drawable.ic_grid_view,string(R.string.hide_apps),if(apps==0) string(R.string.none) else pluralStringResource(R.plurals.apps,apps,apps),Page.Apps) },
                { Link(it,R.drawable.ic_contrast,string(R.string.theme_hide),string(themes[theme]),Page.Theme) },
            )
        }
        if(!gestures) item { Note(string(R.string.hide_note)) }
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
    // Easter egg: five taps on Version play the arrival again.
    var taps by remember { mutableIntStateOf(0) }
    if(taps>=5) LaunchedEffect(Unit) { Arrival.play(); taps=0 }
    // Joins hard-wrapped lines so the text reflows; blank lines stay.
    fun raw(id:Int) = c.resources.openRawResource(id).bufferedReader().use { it.readText() }.replace(Regex("(?<!\\n)\\n(?!\\n)[ \\t]*")," ")

    Screen(string(R.string.about)) {
        item {
            Section(null,*listOfNotNull<@Composable (ListItemShapes)->Unit>(
                { Item(it,null,string(R.string.version),stringResource(R.string.version_build,c.version,c.build),{ taps++ }) },
                { Item(it,null,string(R.string.github),string(R.string.mit_licensed),{ c.browse("https://github.com/dennistimmermann/kinn") },Out) },
                { Item(it,null,string(R.string.privacy),null,{ c.browse("https://dennistimmermann.github.io/kinn/privacy.html") },Out) },
                { Item(it,null,string(R.string.feedback),string(R.string.feedback_summary),{ c.browse("https://github.com/dennistimmermann/kinn/issues") },Out) },
                Rate,
            ).toTypedArray())
        }
        item { Section(null,{ Item(it,null,string(R.string.made_by),null,{ c.browse("https://github.com/dennistimmermann") },Out) }) }
        // Debug build only, so not translated: onboarding from the start. Android closes the app; an app can't revoke its own
        // special access (app ops), so that stays.
        if(c.packageName.endsWith(".debug")) item {
            Section(null,{ Item(it,null,"Reset","Deletes all settings and turns off Accessibility. Usage access and Display over other apps stay on; only Android's settings can turn them off.",{
                BarService.live?.disableSelf()
                c.getSystemService(ActivityManager::class.java).clearApplicationUserData()
            }) })
        }
        item {
            Section(string(R.string.acknowledgements),*notices.map { (title,notice,licence) -> @Composable { s:ListItemShapes ->
                val name = string(title)
                val text = string(notice)
                val kind = string(licence.first)
                Item(s,null,name,kind,{ open = name to text+"\n\n"+kind+"\n"+raw(licence.second) })
            } }.toTypedArray())
        }
    }

    val (title,text) = open ?: return
    AlertDialog({ open=null },{ TextButton({ open=null }) { Text(string(R.string.close)) } },title={ Text(title) },
        text={ Text(text,Modifier.verticalScroll(rememberScrollState()),style=MaterialTheme.typography.bodySmall) })
}

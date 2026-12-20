@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package studio.facta.chin

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

// Bumped by Main on any preference change and on resume. Composables call context(), which reads it, and then read
// prefs and Setup directly, so they recompose whenever either may have changed.
val tick = mutableIntStateOf(0)

@Composable
fun context():Context {
    tick.intValue
    return LocalContext.current
}

// Every screen. Pages that differ only by permission carry their Setup step and share PermissionPage; the Agree pages
// are the standalone disclosures (StepPage) and come last, so a step's first page is its PermissionPage.
enum class Page(val step:Step?=null) { Welcome, Settings, Apps, Press, Radius, Brightness, Theme, Bar(Step.Bar), Smooth(Step.Smooth), About,
    AgreeBar(Step.Bar) }

class Nav(private val stack:MutableState<List<Page>>) {
    val page get() = stack.value.last()
    val depth get() = stack.value.size
    val canBack get() = depth>1
    fun open(p:Page) { stack.value += p }
    fun back() { stack.value = stack.value.dropLast(1) }
    // Ends onboarding: the given page becomes the only one.
    fun reset(p:Page) { stack.value = listOf(p) }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("No Nav") }
// Per page, so a page sliding out keeps its own back arrow (or none) instead of the new page's.
val LocalDeep = staticCompositionLocalOf { false }

// Permission counts as on when granted, even before consent is recorded (onboarding asks for that).
fun Context.granted(s:Step) = Setup.done(this,s) || Setup.consentOnly(this,s)
val Context.version get() = packageManager.getPackageInfo(packageName,0).versionName!!
@Composable
fun onOff(on:Boolean) = string(if(on) R.string.on else R.string.off)

// Every text gets the app's name as %1$s (texts without it ignore it), so a rename is one edit to app_name.
@Composable
fun string(id:Int, vararg args:Any) = stringResource(id,stringResource(R.string.app_name),*args)

// How each permission is presented, shared by its Settings row, its page (A12–A14) and onboarding (A3–A5).
class Permission(val title:Int, val icon:Int, val uses:Int, val does:List<Pair<Int,Int>>, val never:Int, val nevers:List<Pair<Int,Int>>)

private val offline = R.drawable.ic_cloud_off to R.string.offline
val permissions = mapOf(
    Step.Bar to Permission(R.string.accessibility,R.drawable.ic_shield,R.string.uses,listOf(
        R.drawable.ic_layers to R.string.draw,
        R.drawable.ic_touch_app to R.string.act,
        R.drawable.ic_web_asset to R.string.fullscreen,
        R.drawable.ic_select_window to R.string.windows),
        R.string.never,listOf(R.drawable.ic_visibility_off to R.string.content,offline)),
    Step.Smooth to Permission(R.string.smooth,R.drawable.ic_bolt,R.string.uses,listOf(
        R.drawable.ic_layers to R.string.place,
        R.drawable.ic_adjust to R.string.told),
        R.string.never,listOf(R.drawable.ic_visibility_off to R.string.overlay,offline)),
)

@Composable
fun ChinTheme(content:@Composable ()->Unit) {
    val c = LocalContext.current
    MaterialExpressiveTheme(
        colorScheme = if(isSystemInDarkTheme()) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c),
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}

// A page with a collapsing large title and a back arrow when there is a page to go back to.
@Composable
fun Screen(title:String, gap:Dp=12.dp, content:LazyListScope.()->Unit) {
    val nav = LocalNav.current
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val dir = LocalLayoutDirection.current
    val page = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = page,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title) },
                navigationIcon = { if(LocalDeep.current) IconButton(nav::back) { Icon(painterResource(R.drawable.ic_arrow_back),string(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor=page,scrolledContainerColor=page),
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        LazyColumn(
            // The keyboard shrinks the list instead of covering it; Scaffold's own insets are already in the padding.
            Modifier.consumeWindowInsets(padding).imePadding(),
            // Side insets too: in landscape Android's bar sits at the side.
            contentPadding = PaddingValues(padding.calculateStartPadding(dir)+16.dp,padding.calculateTopPadding(),
                padding.calculateEndPadding(dir)+16.dp,padding.calculateBottomPadding()+40.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
    }
}

// Segment shapes by position; a selected or checked row keeps its shape, so a group's outline stays put.
@Composable
fun segment(i:Int, n:Int) = ListItemDefaults.segmentedShapes(i,n).let { it.copy(selectedShape=it.shape) }

@Composable
fun Heading(title:String) = Text(title,Modifier.padding(start=16.dp,top=16.dp,bottom=4.dp).semantics { heading() },
    MaterialTheme.colorScheme.primary,style=MaterialTheme.typography.titleSmall)

// Pixel-Settings group: optional header, rows joined with segment shapes. Radio lists pass Modifier.selectableGroup().
@Composable
fun Section(title:String?, vararg rows:@Composable (ListItemShapes)->Unit, modifier:Modifier=Modifier) {
    Column(modifier,Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        if(title!=null) Heading(title)
        rows.forEachIndexed { i,row -> row(segment(i,rows.size)) }
    }
}

@Composable
fun Note(text:String) = Text(text,Modifier.padding(horizontal=16.dp),MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)

@Composable
fun Glyph(icon:Int) = Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
    Alignment.Center) {
    Icon(painterResource(icon),null,Modifier.size(22.dp),MaterialTheme.colorScheme.onSecondaryContainer)
}

// Pixel Settings look: bright rows on a tinted page; a checked or selected row keeps the plain colour.
@Composable
fun rowColors() = MaterialTheme.colorScheme.surfaceBright.let { ListItemDefaults.segmentedColors(containerColor=it,selectedContainerColor=it) }

@Composable
private fun Summary(text:String?):(@Composable ()->Unit)? = text?.let { { Text(it) } }

@Composable
fun Item(shapes:ListItemShapes, icon:Int, title:String, summary:String?=null, onClick:(()->Unit)?=null, trailing:(@Composable ()->Unit)?=null) {
    val leading:@Composable ()->Unit = { Glyph(icon) }
    if(onClick==null) SegmentedListItem(shapes,leadingContent=leading,supportingContent=Summary(summary),trailingContent=trailing,colors=rowColors()) { Text(title) }
    else SegmentedListItem(onClick,shapes,leadingContent=leading,supportingContent=Summary(summary),trailingContent=trailing,colors=rowColors()) { Text(title) }
}

// A row that opens another page.
@Composable
fun Link(shapes:ListItemShapes, icon:Int, title:String, summary:String?, page:Page) {
    val nav = LocalNav.current
    Item(shapes,icon,title,summary,{ nav.open(page) })
}

// A switch row bound to a boolean preference.
@Composable
fun PrefSwitch(shapes:ListItemShapes, icon:Int, title:String, key:String, summary:String?=null, initial:Boolean=false) {
    val prefs = context().prefs
    val on = prefs.getBoolean(key,initial)
    val set = { v:Boolean -> prefs.edit().putBoolean(key,v).apply() }
    SegmentedListItem(on,set,shapes,switch,leadingContent={ Glyph(icon) },supportingContent=Summary(summary),
        trailingContent={ Switch(on,null,mute) },colors=rowColors()) { Text(title) }
}

// Roles for whole rows and cards; their drawn Switch or RadioButton is muted, as Android only reports a row's role
// when no child has one.
val switch = Modifier.semantics { role = Role.Switch }
val radio = Modifier.semantics { role = Role.RadioButton }
val mute = Modifier.clearAndSetSemantics {}

// A status or problem card, with an optional button that fixes it.
@Composable
fun Notice(title:String, text:String, container:Color, content:Color, action:String?=null, onAction:()->Unit={}) =
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(28.dp),color=container,contentColor=content) {
        Column(Modifier.heightIn(min=80.dp).padding(20.dp,16.dp),Arrangement.spacedBy(8.dp,Alignment.CenterVertically)) {
            Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
            Text(text,style=MaterialTheme.typography.bodyMedium)
            if(action!=null) Button(onAction,Modifier.padding(top=4.dp),colors=ButtonDefaults.buttonColors(content,container)) { Text(action) }
        }
    }

// The two answers to "Button taps" (pref "direct", false = the first), each with its explanation.
// The answers to "Show Kinn" (pref "theme").
val themes = listOf(R.string.theme_always,R.string.theme_light,R.string.theme_dark)

val presses = listOf(R.string.forward to R.string.forward_summary,R.string.through to R.string.through_summary)

// What a permission is used for and what Chin never does with it.
@Composable
fun Uses(step:Step) {
    val p = permissions.getValue(step)
    fun rows(list:List<Pair<Int,Int>>) = list.map { (icon,text) -> @Composable { s:ListItemShapes -> Item(s,icon,string(text)) } }.toTypedArray()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Section(string(p.uses),*rows(p.does))
        Section(string(p.never),*rows(p.nevers))
    }
}

// Chin's real bar and corners (the same views BarService draws) on a scaled-down copy of this screen.
@Composable
fun Phone(width:Dp, modifier:Modifier=Modifier) {
    val c = context()
    val metrics = c.getSystemService(WindowManager::class.java).currentWindowMetrics
    val screen = metrics.bounds
    val bar = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars()).let { maxOf(it.left,it.right,it.bottom) }.takeIf { it>0 } ?: c.dp(48)
    val density = LocalDensity.current
    val scale = with(density) { width.toPx() }/screen.width()
    val colors = MaterialTheme.colorScheme
    Box(modifier.background(Color.Black,RoundedCornerShape(16.dp)).padding(5.dp)) {
        Box(Modifier.size(width,width*screen.height()/screen.width()).clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(colors.primaryContainer,colors.tertiaryContainer))),
            Alignment.Center) {
            AndroidView(::preview,
                with(density) { Modifier.requiredSize(screen.width().toDp(),screen.height().toDp()) }.graphicsLayer { scaleX=scale; scaleY=scale },
            ) { frame ->
                tick.intValue
                frame.chin(bar)
            }
        }
    }
}

// A frame for previews of Chin's bar, whose keys look real but can't be pressed, so accessibility and focus skip them.
fun preview(c:Context) = FrameLayout(c).apply {
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
}

// Chin's real bar and corners at the bottom of a preview frame.
fun FrameLayout.chin(bar:Int) {
    removeAllViews()
    addView(context.row(),FrameLayout.LayoutParams(-1,bar,Gravity.BOTTOM))
    val r = context.radius()
    if(r>0) addView(Corners(context),FrameLayout.LayoutParams(-1,r,Gravity.BOTTOM).apply { bottomMargin=bar })
}

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.animation.ValueAnimator
import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.ui.geometry.lerp
import kotlin.math.abs
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Bumped by Main on any preference change and on resume. Composables call context(), which reads it, and then read
// prefs and Setup directly, so they recompose whenever either may have changed.
val tick = mutableIntStateOf(0)

@Composable
fun context():Context {
    tick.intValue
    // The navigation mode can change while Kinn is open (Setup reads it from the window metrics): tappable insets
    // appear or vanish with 3-button navigation, and reading them recomposes on that change.
    WindowInsets.tappableElement.let { val d=LocalDensity.current; it.getBottom(d)+it.getLeft(d,LayoutDirection.Ltr)+it.getRight(d,LayoutDirection.Ltr) }
    return LocalContext.current
}

// Every screen. Pages that differ only by permission carry their Setup step and share PermissionPage; AgreeBar, the
// standalone disclosure (StepPage), comes last, so a step's first page is its PermissionPage.
enum class Page(val step:Step?=null) { Welcome, Settings, Apps, Press, Holds, HoldBack, HoldHome, HoldRecents, Swipes, SwipeUp, SwipeLeft, SwipeRight, AppBar, Pick, Radius, Brightness, Colours, Shift, Theme,
    Bar(Step.Bar), Smooth(Step.Smooth), Usage(Step.Usage), About,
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

// Every text gets the app's name as %1$s (texts without it ignore it).
@Composable
fun string(id:Int, vararg args:Any) = stringResource(id,stringResource(R.string.app_name),*args)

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

@Composable
fun ChinTheme(content:@Composable ()->Unit) {
    val c = LocalContext.current
    MaterialExpressiveTheme(
        colorScheme = if(isSystemInDarkTheme()) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c),
        motionScheme = MotionScheme.expressive(),
        typography = typography,
        content = content,
    )
}

// The system's type, as Android's Settings uses it: on Pixels one tuned Google Sans Flex family per Material style
// ("variable-body-large" …); elsewhere Android falls back to the phone's own default font for a family it doesn't have.
private fun family(name:String) = FontFamily(android.graphics.Typeface.create("variable-$name",android.graphics.Typeface.NORMAL))
private fun TextStyle.system(name:String) = copy(fontFamily=family(name))
private val typography = Typography().run { Typography(
    displayLarge.system("display-large"),displayMedium.system("display-medium"),displaySmall.system("display-small"),
    headlineLarge.system("headline-large"),headlineMedium.system("headline-medium"),headlineSmall.system("headline-small"),
    titleLarge.system("title-large"),titleMedium.system("title-medium"),titleSmall.system("title-small"),
    bodyLarge.system("body-large"),bodyMedium.system("body-medium"),bodySmall.system("body-small"),
    labelLarge.system("label-large"),labelMedium.system("label-medium"),labelSmall.system("label-small"),
) }

// A switch with Android's ✓ and ✕ in its knob, as in Settings.
@Composable
fun Switched(on:Boolean) = Switch(on,null,mute,thumbContent={
    Icon(painterResource(if(on) R.drawable.ic_check else R.drawable.ic_close),null,Modifier.size(SwitchDefaults.IconSize))
})

// Settings' collapsed bar: 8 dp lower than Material's.
private val collapsed = 56.dp

// A page with a collapsing large title and a back arrow when there is a page to go back to. With lockup the expanded
// title is the logo and wordmark (S2); collapsed, a smaller one whose logo sits where sub-pages have the back button.
@Composable
fun Screen(title:String, gap:Dp=12.dp, lockup:Boolean=false, content:LazyListScope.()->Unit) {
    val nav = LocalNav.current
    val list = rememberLazyListState()
    // Like Android's Settings, a sub-page opens with its title collapsed; pulling down expands it.
    val deep = LocalDeep.current
    // Expanded titles sit as low as in Android's Settings (measured on a Pixel: 54 dp below Material's default); the logo's
    // wordmark shares their baseline.
    val expandedHeight = TopAppBarDefaults.LargeFlexibleAppBarWithoutSubtitleExpandedHeight+54.dp
    val limit = with(LocalDensity.current) { (collapsed-expandedHeight).toPx() }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState(limit,if(deep) limit else 0f))
    val dir = LocalLayoutDirection.current
    val page = MaterialTheme.colorScheme.surfaceContainer
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        containerColor = page,
        topBar = {
            LargeFlexibleTopAppBar(
                // The bar draws the title twice, large below and small on top, and crossfades them; the small one has the
                // smaller text style. Each keeps its own size, so neither jumps mid-scroll.
                title = {
                    val big = LocalTextStyle.current.fontSize>MaterialTheme.typography.titleLarge.fontSize
                    // As in Settings: titles in the emphasized faces, expanded ones 24 dp from the edge (8 dp more than Material's).
                    when {
                        lockup && big -> Lockup(60.dp,44.sp,Modifier.padding(start=8.dp))
                        lockup -> Lockup(40.dp,29.sp,Modifier.padding(start=8.dp))
                        big -> Text(title,Modifier.padding(start=8.dp),style=LocalTextStyle.current.copy(fontFamily=family("display-small-emphasized"),fontWeight=FontWeight.Medium))
                        else -> Text(title,style=LocalTextStyle.current.copy(fontFamily=family("title-large-emphasized"),fontWeight=FontWeight.Medium))
                    }
                },
                // In a circle, like Android's own Settings, and spaced like it: 24 dp from the edge, about 20 dp to the title.
                navigationIcon = { if(deep) FilledTonalIconButton(onClick=nav::back,Modifier.padding(start=16.dp,end=11.dp),colors=IconButtonDefaults.filledTonalIconButtonColors(containerColor=MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Icon(painterResource(R.drawable.ic_arrow_back),string(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor=page,scrolledContainerColor=page),
                scrollBehavior = scroll,
                collapsedHeight = collapsed,
                expandedHeight = expandedHeight,
            )
        },
    ) { padding ->
        LazyColumn(
            // The keyboard shrinks the list instead of covering it; Scaffold's own insets are already in the padding.
            // The whole page takes drags, also below the last item.
            Modifier.fillMaxSize().consumeWindowInsets(padding).imePadding(),
            list,
            // Side insets too: in landscape Android's bar sits at the side.
            // The bar aligns the lockup by its text baseline, so the gap below the logo comes from the list.
            contentPadding = PaddingValues(padding.calculateStartPadding(dir)+16.dp,padding.calculateTopPadding()+if(lockup) 40.dp else 0.dp,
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
// Starts 24 dp from the screen edge, like Settings' headings.
fun Heading(title:String) = Text(title,Modifier.padding(start=8.dp,top=16.dp,bottom=4.dp).semantics { heading() },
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
fun Note(text:String, inset:Dp=16.dp) = Text(text,Modifier.padding(horizontal=inset),MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)

@Composable
fun Glyph(icon:Int, modifier:Modifier=Modifier) = Box(modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
    Alignment.Center) {
    Icon(painterResource(icon),null,Modifier.size(22.dp),MaterialTheme.colorScheme.onSecondaryContainer)
}

// Pixel Settings look: bright rows on a tinted page; a checked or selected row keeps the plain colour.
@Composable
fun rowColors() = MaterialTheme.colorScheme.surfaceBright.let { ListItemDefaults.segmentedColors(containerColor=it,selectedContainerColor=it,disabledContainerColor=it) }

// A row's title in Settings' weight (Material's title medium, one step heavier than list items' default).
@Composable
private fun Title(text:String) = Text(text,style=MaterialTheme.typography.titleMedium)

@Composable
private fun Summary(text:String?):(@Composable ()->Unit)? = text?.let { { Text(it) } }

@Composable
fun Item(shapes:ListItemShapes, icon:Int, title:String, summary:String?=null, onClick:(()->Unit)?=null, trailing:(@Composable ()->Unit)?=null, enabled:Boolean=true) {
    // Disabled, the glyph fades like the texts (Material's 38 %).
    val leading:@Composable ()->Unit = { Glyph(icon,Modifier.alpha(if(enabled) 1f else .38f)) }
    if(onClick==null) SegmentedListItem(shapes,leadingContent=leading,supportingContent=Summary(summary),trailingContent=trailing,colors=rowColors()) { Title(title) }
    else SegmentedListItem(onClick,shapes,enabled=enabled,leadingContent=leading,supportingContent=Summary(summary),trailingContent=trailing,colors=rowColors()) { Title(title) }
}

// A row that opens another page.
@Composable
fun Link(shapes:ListItemShapes, icon:Int, title:String, summary:String?, page:Page, enabled:Boolean=true) {
    val nav = LocalNav.current
    Item(shapes,icon,title,summary,{ nav.open(page) },enabled=enabled)
}

// A page's main switch: a large tonal card (Kinn's own on Settings).
@Composable
fun MainSwitch(title:String, on:Boolean, set:(Boolean)->Unit) =
    Surface(checked=on,onCheckedChange=set,modifier=switch,shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.heightIn(min=80.dp).padding(20.dp,16.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
            Switched(on)
        }
    }

// A switch row bound to a boolean preference.
@Composable
fun PrefSwitch(shapes:ListItemShapes, icon:Int, title:String, key:String, summary:String?=null, initial:Boolean=false) {
    val prefs = context().prefs
    val on = prefs.getBoolean(key,initial)
    val set = { v:Boolean -> prefs.edit().putBoolean(key,v).apply() }
    SegmentedListItem(on,set,shapes,switch,leadingContent={ Glyph(icon) },supportingContent=Summary(summary),
        trailingContent={ Switched(on) },colors=rowColors()) { Title(title) }
}

// Roles for whole rows and cards; their drawn Switch or RadioButton is muted, as Android only reports a row's role
// when no child has one.
val switch = Modifier.semantics { role = Role.Switch }
val radio = Modifier.semantics { role = Role.RadioButton }
val mute = Modifier.clearAndSetSemantics {}

// A notice that something is on, in a fixed success green: the theme has no green role.
@Composable
fun OnNotice(text:String) {
    val dark = isSystemInDarkTheme()
    Notice(onOff(true),text,Color(if(dark) 0xFF1E4D2B else 0xFFC4EED0),Color(if(dark) 0xFFB6F2C3 else 0xFF0B3D1E))
}

// Consent to a newer text while the permission is already on: it says so, and what changed since the user last agreed.
@Composable
fun Renewal(step:Step, inset:Dp) = Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
    OnNotice(string(statuses.getValue(step).on))
    if(Setup.outdated(context(),step)) Note(string(R.string.whats_new),inset)
}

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

// The answers to "Hide by theme" (pref "theme"): 0 never hidden, 1 hidden in dark theme, 2 hidden in light theme.
val themes = listOf(R.string.theme_never,R.string.theme_hide_dark,R.string.theme_hide_light)

// The answers to "Colours" (pref "colours", see colours()).
val colourings = listOf(R.string.standard,R.string.wallpaper_colours,R.string.custom)
// The answers to the swatches' mode, in the order shown, as pref "swatchMode" values (see swatchDark()).
val swatchModes = listOf(R.string.light to 1,R.string.dark to 2,R.string.system to 0)

// Kinn's bar and button colours as set, in dark or light mode, for the graphics that draw its bar.
@Composable
fun looks(dark:Boolean=isSystemInDarkTheme()) = context().colours(dark).let { (bar,key) -> Color(bar) to Color(key) }

// The two answers to "Tap handling" (pref "direct", false = the first), each with its explanation.
val presses = listOf(R.string.forward to R.string.forward_summary,R.string.through to R.string.through_summary)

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

// The wordmark's face (W3): Unbounded, a variable font, at Bold.
private val unbounded = FontFamily(Font(R.font.unbounded,FontWeight.Bold,variationSettings=FontVariation.Settings(FontVariation.weight(700))))

// Logo and wordmark, read as the app's name.
@Composable
fun Lockup(logo:Dp, size:TextUnit, modifier:Modifier=Modifier) {
    val name = stringResource(R.string.app_name)
    Row(modifier.clearAndSetSemantics { contentDescription=name },Arrangement.spacedBy(logo*0.29f),Alignment.CenterVertically) {
        Image(painterResource(R.drawable.mark),null,Modifier.size(logo).background(Color.Black,CircleShape))
        Text(name,fontFamily=unbounded,fontSize=size,lineHeight=size,letterSpacing=(-0.5).sp)
    }
}

// A decorative 300 dp square in graphic A's style (K10): a rounded backdrop, drawn in 300 units.
@Composable
private fun Art(modifier:Modifier, draw:DrawScope.(ColorScheme,Boolean)->Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    Canvas(modifier.size(300.dp)) {
        scale(size.width/300,Offset.Zero) {
            clipPath(Path().apply { addRoundRect(RoundRect(0f,20f,300f,280f,CornerRadius(40f))) }) {
                drawRect(colors.surfaceContainerHigh,Offset(0f,20f),Size(300f,260f))
                draw(colors,dark)
            }
        }
    }
}

// A rect from the top edge with rounded bottom corners.
private fun foot(left:Float, right:Float, bottom:Float, r:Float) = Path().apply {
    addRoundRect(RoundRect(Rect(left,0f,right,bottom),CornerRadius.Zero,CornerRadius.Zero,CornerRadius(r),CornerRadius(r)))
}

// One phone of graphic A, cut off at the top: its body ends at 250, sizes scale with its width (116 in K10).
// corner and outer: the radius of the content's and the screen's own bottom corners as a share of the screen's width; bar:
// the colour of the screen below the content; keys: colour and alpha of Back, Home, Recents, drawn at height y. Returns the
// keys' centres.
private fun DrawScope.phone(left:Float, width:Float, screen:Float, corner:Float, outer:Float, bar:Color, keys:Color, alpha:Float, colors:ColorScheme, dark:Boolean, y:Float=231f):List<Offset> {
    val k = width/116
    val inner = width-12*k
    // The body's corners are concentric with the screen's, whatever the screen's radius.
    val body = foot(left,left+width,250f,outer*inner+6*k)
    drawPath(body,Color.Black)
    if(dark) drawPath(body,colors.outline,style=Stroke(1.5f))
    drawPath(foot(left+6*k,left+width-6*k,250f-6*k,outer*inner),bar)
    drawPath(foot(left+6*k,left+width-6*k,screen,corner*inner),colors.primaryContainer)

    val card = if(dark) colors.surfaceContainerHighest else colors.surfaceContainerLowest
    listOf(56f to 46f,110f to 30f,148f to 30f).forEach { (y,h) -> drawRoundRect(card,Offset(left+10*k,y),Size(width-20*k,h),CornerRadius(10f)) }

    val x = left+width/2
    // Dimmed by mixing with the bar, not by alpha: Back's fill and rounding stroke overlap, and twice the alpha outlined it.
    val key = lerp(bar,keys,alpha)
    val back = Path().apply { moveTo(x-32.5f*k,y); lineTo(x-24.4f*k,y-4.68f*k); lineTo(x-24.4f*k,y+4.68f*k); close() }
    drawPath(back,key)
    drawPath(back,key,style=Stroke(1.44f*k,join=StrokeJoin.Round))
    drawCircle(key,4.95f*k,Offset(x,y))
    drawRoundRect(key,Offset(x+23.5f*k,y-4.5f*k),Size(9*k,9*k),CornerRadius(1.62f*k))
    return listOf(Offset(x-28.5f*k,y),Offset(x,y),Offset(x+28f*k,y))
}

// A small phone of graphic A, with Kinn's bar (look: its colours, see looks()) or only Android's.
private fun DrawScope.small(left:Float, kinn:Boolean, look:Pair<Color,Color>, colors:ColorScheme, dark:Boolean) =
    if(kinn) phone(left,116f,218f,16f/104,20f/104,look.first,look.second,1f,colors,dark)
    else phone(left,116f,244f,20f/104,20f/104,Color.Black,colors.onSurfaceVariant,1f,colors,dark)

// Welcome graphic A: Android's own bar, then Kinn's bar with rounded corners above it.
@Composable
fun Graphic(modifier:Modifier=Modifier) {
    val look = looks()
    Art(modifier) { colors,dark ->
        small(22f,false,look,colors,dark)
        small(162f,true,look,colors,dark)
        drawCircle(colors.primary,14f,Offset(150f,150f))
        drawPath(Path().apply { moveTo(144f,150f); lineTo(156f,150f); moveTo(151.5f,145f); lineTo(156.5f,150f); lineTo(151.5f,155f) },colors.onPrimary,
            style=Stroke(2.2f,cap=StrokeCap.Round,join=StrokeJoin.Round))
    }
}

// One phone with Kinn's bar at the current corner radius (scaled from the real screen), colours and icon brightness (S3);
// raised, with the App bar open: the keys lifted, its apps below them, or above them, the keys staying. over draws on top, given the keys' centres, the phone's unit and the button colour.
@Composable
fun Preview(modifier:Modifier=Modifier, level:Int?=null, raised:Boolean=false, above:Boolean=false, over:DrawScope.(List<Offset>,Float,Color)->Unit={ _,_,_ -> }) {
    val c = context()
    val screen = c.resources.displayMetrics.let { minOf(it.widthPixels,it.heightPixels) }
    val corner = c.radius().toFloat()/screen
    val outer = c.screenRadius().toFloat()/screen
    val alpha = (level ?: c.brightness())/100f
    val (bar,keys) = looks()
    Art(modifier) { colors,dark -> over(phone(70f,160f,if(raised) 188f else 218f,corner,outer,bar,keys,alpha,colors,dark,if(raised && !above) 201f else 231f),160f/116,keys) }
}

// "App bar": the phone of Preview with the App bar open, five apps as coloured circles below or above the keys.
private val dummies = listOf(0xFFD3E3FD,0xFFC4EED0,0xFFFFE08A,0xFFFFD8E4,0xFFE9DDFF).map { Color(it) }
@Composable
fun Raised(above:Boolean, modifier:Modifier=Modifier) = Preview(modifier,raised=true,above=above) { _,k,_ ->
    dummies.forEachIndexed { i,colour -> drawCircle(colour,6.5f*k,Offset(70f+160f*(i+1)/6,if(above) 203f else 226f)) }
}

// A picture's own clock in seconds, 0 while off: a picture is not a UI transition, so it ignores Android's animator scale.
@Composable
private fun clock(on:Boolean):Float {
    var t by remember { mutableFloatStateOf(0f) }
    if(on) LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while(true) withFrameNanos { t = (it-start)/1e9f }
    } else t = 0f
    return t
}

// Back, Home and Recents of the close-up graphics at s times their size, centred on y and moved dx along the bar.
private fun DrawScope.navKeys(y:Float, s:Float, color:Color, alpha:Float, dx:Float=0f) {
    drawPath(Path().apply { moveTo(80f-6*s+dx,y); lineTo(80f+6*s+dx,y-7*s); lineTo(80f+6*s+dx,y+7*s); close() },color,alpha=alpha)
    drawCircle(color,7.5f*s,Offset(150f+dx,y),alpha)
    drawRoundRect(color,Offset(220f-6.5f*s+dx,y-6.5f*s),Size(13*s,13*s),CornerRadius(2.5f*s),alpha=alpha)
}

// "Long press": the phone of Preview with a held button, its press pill and a ring growing as the hold goes on; button is
// Back, Home or Recents (0–2), or null for each in turn. Its own clock(), a fixed 2 s per hold; still, on Back or the
// given button, while Android's animations are off.
@Composable
fun Holds(button:Int?, modifier:Modifier=Modifier) {
    val still = !ValueAnimator.areAnimatorsEnabled()
    val t = clock(!still)
    val hold = 2f
    val at = button ?: ((t/hold).toInt()%3)
    val s = t%hold
    fun ramp(from:Float, to:Float) = ((s-from)/(to-from)).coerceIn(0f,1f)
    // In: the pill fades in growing, stays and fades out; the ring shows, then grows and fades out. Still: both mid-hold.
    val pill = if(still) 1f else ramp(.18f,.54f)*(1-ramp(1.62f,1.98f))
    val grow = if(still) 1f else .7f+.3f*ramp(.18f,.54f)
    val ring = if(still) .55f else .9f*ramp(.48f,.72f)*(1-ramp(.72f,1.8f))
    val spread = if(still) 1.25f else .5f+.3f*ramp(.48f,.72f)+1.1f*ramp(.72f,1.8f)
    Preview(modifier) { keys,k,key ->
        val c = keys[at]
        val w = 25*k*grow; val h = 12*k*grow
        drawRoundRect(key,Offset(c.x-w/2,c.y-h/2),Size(w,h),CornerRadius(h/2),alpha=.3f*pill)
        drawCircle(key,8*k*spread,c,ring,Stroke(k))
    }
}

// "Swipe": the phone of Preview with a finger swiping from Home up, left or right, an arrow growing behind it; direction is
// Up, Left or Right (0–2), or null for each in turn. Its own clock(), a fixed 2 s per swipe; still, at the swipe's end, while
// Android's animations are off.
@Composable
fun Swipes(direction:Int?, modifier:Modifier=Modifier) {
    val still = !ValueAnimator.areAnimatorsEnabled()
    val t = clock(!still)
    val each = 2f
    val at = direction ?: ((t/each).toInt()%3)
    val s = t%each
    fun ramp(from:Float, to:Float) = ((s-from)/(to-from)).coerceIn(0f,1f)
    val go = if(still) 1f else glide.transform(ramp(.3f,1.1f))
    val shown = if(still) 1f else ramp(.1f,.3f)*(1-ramp(1.5f,1.8f))
    val primary = MaterialTheme.colorScheme.primary
    Preview(modifier) { keys,k,_ ->
        val from = keys[1]
        val way = listOf(Offset(0f,-1f),Offset(-1f,0f),Offset(1f,0f))[at]
        val to = from+way*(36*k*go)
        // The arrowhead's wings, behind the finger and to either side.
        val back = to-way*8f; val side = Offset(-way.y,way.x)*6f
        drawLine(primary,from,to,3f,StrokeCap.Round,alpha=shown)
        drawPath(Path().apply { moveTo((back+side).x,(back+side).y); lineTo(to.x,to.y); lineTo((back-side).x,(back-side).y) },primary,alpha=shown*go,
            style=Stroke(3f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        drawCircle(primary,15f,to,.18f*shown)
        drawCircle(primary,7f,to,shown)
    }
}

// "Tap handling" (T3): Kinn's bar above Android's, side by side in section. Forwarded: the tap lands on Kinn, which presses
// and hands it down; passed through: Kinn is faded and the tap drops straight to Android's bar.
@Composable
fun Taps(direct:Boolean, modifier:Modifier=Modifier) {
    val (bar,key) = looks()
    Art(modifier) { colors,dark ->
        fun pill(y:Float, color:Color, alpha:Float) = drawRoundRect(color,Offset(118f,y-12),Size(64f,24f),CornerRadius(12f),alpha=alpha)
        fun arrow(from:Float, dashed:Boolean) {
            drawLine(colors.primary,Offset(150f,from),Offset(150f,194f),3f,StrokeCap.Round,if(dashed) PathEffect.dashPathEffect(floatArrayOf(5f,6f)) else null)
            drawPath(Path().apply { moveTo(144f,188f); lineTo(150f,196f); lineTo(156f,188f) },colors.primary,style=Stroke(3f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
        val android = if(dark) colors.surfaceContainerHighest else colors.surfaceContainerLowest
        drawRoundRect(android,Offset(40f,198f),Size(220f,30f),CornerRadius(10f))
        drawRoundRect(colors.outlineVariant,Offset(40f,198f),Size(220f,30f),CornerRadius(10f),style=Stroke(1.5f))
        navKeys(213f,.75f,colors.onSurfaceVariant,1f)
        val kinn = if(direct) .3f else 1f
        drawRoundRect(bar,Offset(40f,140f),Size(220f,30f),CornerRadius(10f),alpha=kinn)
        navKeys(155f,.75f,key,if(direct) .5f else 1f)
        val finger = if(direct) 84f else 155f
        if(direct) { pill(213f,colors.onSurfaceVariant,.18f); arrow(90f,true) } else { pill(155f,key,.25f); arrow(172f,false) }
        drawCircle(colors.primary,15f,Offset(150f,finger),.18f)
        drawCircle(colors.primary,7f,Offset(150f,finger))
    }
}

// "Burn-in protection": Kinn's bar up close. When on, the icons glide along Samsung's diagonal bounce, eased between
// points, and leave a copy at each point that fades out smoothly (A1d). The bounce is shortened to a closed 16-step loop and drawn
// about 3x the real distance so it reads at this size, 0.7 s a step. Off: still.
private val bounce = run {
    var h=0; var v=0; var dh=1; var dv=1
    List(16) { Offset(h*3f,v*3f).also {
        h+=dh; v+=dv
        if(abs(h)>4) { dh=-dh; h+=2*dh }
        if(abs(v)>2) { dv=-dv; v+=2*dv }
    } }
}
private val glide = CubicBezierEasing(.4f,0f,.2f,1f)

@Composable
fun Shift(on:Boolean, modifier:Modifier=Modifier) {
    val t = clock(on)/0.7f%bounce.size
    val (bar,key) = looks()
    Art(modifier) { _,_ ->
        fun keys(at:Offset, alpha:Float) = navKeys(155f+at.y,1.5f,key,alpha,at.x)
        drawRoundRect(bar,Offset(20f,120f),Size(260f,70f),CornerRadius(16f))
        val i = t.toInt()%bounce.size
        fun point(k:Int) = bounce[(k+bounce.size)%bounce.size]
        val f = t-t.toInt()
        // Each copy fades from 40 % to nothing over 3.5 steps after it is left.
        if(on) for(k in 0..3) keys(point(i-k),(.4f*(1-(k+f)/3.5f)).coerceAtLeast(0f))
        keys(lerp(point(i),point(i+1),glide.transform(f)),1f)
    }
}

// "Hide by theme" (pref theme): a light and a dark phone, each with Kinn's bar where it shows in that theme, else Android's.
@Composable
fun Themes(theme:Int, modifier:Modifier=Modifier) {
    val c = context()
    val light = dynamicLightColorScheme(c)
    val dark = dynamicDarkColorScheme(c)
    // Each phone in its mode's colours: wallpaper colours follow dark mode.
    val day = looks(false)
    val night = looks(true)
    Art(modifier) { _,_ ->
        small(22f,theme!=2,day,light,false)
        small(162f,theme!=1,night,dark,true)
    }
}

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.tmrmn.kinn

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.graphics.Color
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
    // The navigation mode can change while Kinn is open (gestures() reads it from the window metrics): tappable insets
    // appear or vanish with 3-button navigation, and reading them recomposes on that change.
    WindowInsets.tappableElement.let { val d=LocalDensity.current; it.getBottom(d)+it.getLeft(d,LayoutDirection.Ltr)+it.getRight(d,LayoutDirection.Ltr) }
    return LocalContext.current
}

// Every screen. Pages that differ only by permission carry their Setup step and share PermissionPage; AgreeBar, the
// standalone disclosure (StepPage), comes last, so a step's first page is its PermissionPage.
enum class Page(val step:Step?=null) { Welcome, Settings, Hide, Apps, Taps, LongPress, LongPressBack, LongPressHome, LongPressRecents, Swipe, SwipeUp, SwipeLeft, SwipeRight, Dock, Pick, Radius, Brightness, Colours, Shift, Theme,
    Bar(Step.Bar), Smooth(Step.Smooth), Usage(Step.Usage), About,
    AgreeBar(Step.Bar) }

class Nav(private val stack:MutableState<List<Page>>) {
    val page get() = stack.value.last()
    val depth get() = stack.value.size
    val canBack get() = depth>1
    // flash: the page highlights the entry it was opened for (TapsPage), as Android's Settings does for a deep link.
    var flash = false
        private set
    fun open(p:Page, flash:Boolean=false) { this.flash=flash; stack.value += p }
    fun back() { stack.value = stack.value.dropLast(1) }
    // Ends onboarding: the given page becomes the only one.
    fun reset(p:Page) { stack.value = listOf(p) }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("No Nav") }
// Per page, so a page sliding out keeps its own back arrow (or none) instead of the new page's.
val LocalDeep = staticCompositionLocalOf { false }

val Context.version get() = packageManager.getPackageInfo(packageName,0).versionName!!
val Context.build get() = packageManager.getPackageInfo(packageName,0).longVersionCode
@Composable
fun onOff(on:Boolean) = string(if(on) R.string.on else R.string.off)

// Every text gets the app's name as %1$s (texts without it ignore it).
@Composable
fun string(id:Int, vararg args:Any) = stringResource(id,stringResource(R.string.app_name),*args)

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
fun Switched(on:Boolean, enabled:Boolean=true) = Switch(on,null,mute,enabled=enabled,thumbContent={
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
fun rowColors(color:Color=MaterialTheme.colorScheme.surfaceBright) = ListItemDefaults.segmentedColors(containerColor=color,selectedContainerColor=color,disabledContainerColor=color)

// A row's title in Settings' weight (Material's title medium, one step heavier than list items' default).
@Composable
private fun Title(text:String) = Text(text,style=MaterialTheme.typography.titleMedium)

@Composable
private fun Summary(text:String?):(@Composable ()->Unit)? = text?.let { { Text(it) } }

@Composable
fun Item(shapes:ListItemShapes, icon:Int?, title:String, summary:String?=null, onClick:(()->Unit)?=null, trailing:(@Composable ()->Unit)?=null, enabled:Boolean=true) {
    // Disabled, the glyph fades like the texts (Material's 38 %).
    val leading:(@Composable ()->Unit)? = icon?.let { { Glyph(it,Modifier.alpha(if(enabled) 1f else .38f)) } }
    if(onClick==null) SegmentedListItem(shapes,leadingContent=leading,supportingContent=Summary(summary),trailingContent=trailing,colors=rowColors()) { Title(title) }
    else SegmentedListItem(onClick,shapes,enabled=enabled,leadingContent=leading,supportingContent=Summary(summary),trailingContent=trailing,colors=rowColors()) { Title(title) }
}

// Trailing mark of a row that leaves Kinn (Android's settings, a website), Material's open_in_new.
val Out:@Composable ()->Unit = { Icon(painterResource(R.drawable.ic_open_in_new),null,Modifier.size(20.dp),MaterialTheme.colorScheme.onSurfaceVariant) }

// Opens a web page (or a market: link) in the app that handles it.
// False when nothing handles the link (no browser or store app) instead of crashing.
fun Context.browse(url:String) = runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.isSuccess

// A row that opens another page.
@Composable
fun Link(shapes:ListItemShapes, icon:Int, title:String, summary:String?, page:Page, enabled:Boolean=true) {
    val nav = LocalNav.current
    Item(shapes,icon,title,summary,{ nav.open(page) },enabled=enabled)
}

// A page's main switch: a large tonal card (Kinn's own on Settings); disabled, its title fades like a disabled row's.
@Composable
fun MainSwitch(title:String, on:Boolean, enabled:Boolean=true, set:(Boolean)->Unit) =
    Surface(checked=on,onCheckedChange=set,modifier=switch,enabled=enabled,shape=RoundedCornerShape(28.dp),color=MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.heightIn(min=80.dp).padding(20.dp,16.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(title,Modifier.weight(1f).alpha(if(enabled) 1f else .38f),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
            Switched(on,enabled)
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

// A line of information with its icon, and an optional button.
@Composable
fun Info(icon:Int, text:String, container:Color, content:Color, action:String?=null, onAction:()->Unit={}) =
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),color=container,contentColor=content) {
        Column(Modifier.padding(20.dp,16.dp),Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Icon(painterResource(icon),null,Modifier.size(22.dp))
                Text(text,style=MaterialTheme.typography.bodyMedium)
            }
            if(action!=null) Button(onAction,colors=ButtonDefaults.buttonColors(content,container)) { Text(action) }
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

package com.tmrmn.kinn

import android.content.SharedPreferences
import android.os.Bundle
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

class Main:ComponentActivity() {
    // A field, because SharedPreferences holds its listeners weakly.
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _,_ -> tick.intValue++ }
    // Accessibility turned on or off while this activity shows.
    private val services = AccessibilityManager.AccessibilityServicesStateChangeListener { tick.intValue++ }

    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        // No scrim behind Android's buttons: while Kinn slides, Android's bar shows over the page's own background.
        window.isNavigationBarContrastEnforced = false
        prefs.registerOnSharedPreferenceChangeListener(changed)
        local.registerOnSharedPreferenceChangeListener(changed)
        settle(this)
        getSystemService(AccessibilityManager::class.java).addAccessibilityServicesStateChangeListener(mainExecutor,services)
        // From a free spot of the Dock: its picker, adding there.
        insert = intent.getIntExtra("at",-1)
        val onboarded = Setup.onboarded(this)
        if(onboarded) Setup.finish(this)
        // From the Dock without Usage access: its permission page.
        val from = if(insert>=0) listOf(Page.Dock,Page.Pick) else if(intent.getBooleanExtra("usage",false)) listOf(Page.Dock,Page.Usage) else listOf()
        val start = if(!onboarded) listOf(Page.Welcome) else listOf(Page.Settings)+from+listOfNotNull(Page.AgreeBar.takeIf { Setup.consentOnly(this,Step.Bar) })
        // An update with a new disclosure starts over, so reopening Kinn from Recents asks for consent too.
        setContent { ChinTheme { key(Setup.disclosure) { App(start) } } }
    }

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(changed)
        local.unregisterOnSharedPreferenceChangeListener(changed)
        getSystemService(AccessibilityManager::class.java).removeAccessibilityServicesStateChangeListener(services)
        super.onDestroy()
    }

    // Permissions may have changed in Android's Settings; a just-granted overlay permission reaches the running service.
    override fun onResume() {
        super.onResume()
        tick.intValue++
        BarService.live?.attachSensor()
    }
}

@Composable
private fun App(start:List<Page>) {
    val stack = rememberSaveable { mutableStateOf(start) }
    val nav = remember { Nav(stack) }
    // Keeps each page's scroll position while it is covered by another page.
    val saved = rememberSaveableStateHolder()
    BackHandler(nav.canBack) { nav.back() }

    CompositionLocalProvider(LocalNav provides nav) {
        // Pixel Settings' slide: a deeper page comes in from the right, going back brings the previous one from the left.
        // The arrival moves the page; what it uncovers has the pages' own background.
        AnimatedContent(nav.page to nav.depth,Modifier.background(MaterialTheme.colorScheme.surfaceContainer).graphicsLayer { with(Arrival) { makeRoom() } },transitionSpec={
            val dir = if(targetState.second>=initialState.second) 1 else -1
            slideInHorizontally { it*dir } togetherWith slideOutHorizontally { -it*dir }
        },contentKey={ it.first }) { (page,depth) -> CompositionLocalProvider(LocalDeep provides (depth>1)) { saved.SaveableStateProvider(page) {
            when(page) {
                Page.Welcome -> Onboarding()
                Page.Settings -> Settings()
                Page.Hide -> HidePage()
                Page.Apps -> AppsPage()
                Page.Taps -> TapsPage()
                Page.LongPress,Page.Swipe -> KindPage(Kind.entries.first { it.page==page })
                Page.LongPressBack,Page.LongPressHome,Page.LongPressRecents,Page.SwipeUp,Page.SwipeLeft,Page.SwipeRight ->
                    Kind.entries.firstNotNullOf { k -> k.rows.firstOrNull { it.page==page }?.let { k to it } }.let { (k,row) -> GesturePage(k,row) }
                Page.Dock -> DockPage()
                Page.Pick -> PickPage()
                Page.Radius -> RadiusPage()
                Page.Theme -> ThemePage()
                Page.Brightness -> BrightnessPage()
                Page.Colours -> ColoursPage()
                Page.Shift -> ShiftPage()
                Page.Bar,Page.Smooth,Page.Usage -> PermissionPage(page.step!!)
                Page.About -> AboutPage()
                Page.AgreeBar -> StepPage(page.step!!)
            }
        } } }
    }
}

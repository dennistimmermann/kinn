package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.accessibility.AccessibilityWindowInfo

// What a long press or a swipe on Kinn's bar does (Gesture): 0 is Android's own, its long press, or for a swipe nothing (Android's
// bar has none); Kinn's own actions are Android's global actions, apart from the assistant and the Dock. Prefs keep
// its name.
enum class Action(val title:Int, val global:Int=0) {
    System(R.string.system_action),
    Lock(R.string.lock_screen,AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN),
    Screenshot(R.string.screenshot,AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT),
    Notifications(R.string.notifications,AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS),
    QuickSettings(R.string.quick_settings,AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS),
    Power(R.string.power_menu,AccessibilityService.GLOBAL_ACTION_POWER_DIALOG),
    Split(R.string.split_screen,AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN),
    Media(R.string.play_pause,AccessibilityService.GLOBAL_ACTION_KEYCODE_HEADSETHOOK),
    Assistant(R.string.assistant),
    // BarService.previous().
    Previous(R.string.previous_app),
    Dock(R.string.dock),
}
// Where an Action is picked: a long press on Back, Home or Recents, or swiping up, left or right on Kinn's bar. pref keeps the Action's
// name; each kind has its switch (on, off by default), and while it is off its gestures are Android's own.
enum class Gesture(val pref:String, val on:String, val default:Action=Action.System) {
    Back("longPressBack","longPressOn"), Home("longPressHome","longPressOn"), Recents("longPressRecents","longPressOn"),
    Up("swipeUp","swipeOn",Action.Dock), Left("swipeLeft","swipeOn"), Right("swipeRight","swipeOn"),
}
// Through all, as getString would throw on a number, which prefs once held.
fun Context.picked(g:Gesture) = Action.entries.find { it.name==prefs.all[g.pref] } ?: g.default
// The Dock picked while it is off stays picked but does Android's own (nothing for a swipe).
fun Context.action(g:Gesture) = if(!prefs.getBoolean(g.on,false)) Action.System else picked(g).takeUnless { it==Action.Dock && !dockOn() } ?: Action.System
// Long presses by Android's view id; other buttons always do Android's own.
val longPresses = mapOf("back" to Gesture.Back,"home" to Gesture.Home,"recent_apps" to Gesture.Recents)
fun Context.longPress(id:String) = longPresses[id]?.let(::action) ?: Action.System
// The Dock's switch (pref "dock", off by default); it is there only while it is on and a gesture that is on opens it.
fun Context.dockOn() = prefs.getBoolean("dock",false)
fun Context.dockUsed() = dockOn() && Gesture.entries.any { action(it)==Action.Dock }

// Kinn's own Action, apart from the Dock (BarService.act()), with the given buzz. A failed action does nothing.
fun BarService.perform(action:Action,v:View,haptic:Int) {
    v.performHapticFeedback(haptic,HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING)
    when(action) {
        Action.Assistant -> assist()
        Action.Previous -> previous()
        else -> performGlobalAction(action.global)
    }
}
// The window's task id, -1 without one. Read from toString(), which is undocumented (getTaskId() is hidden and blocked);
// should it change, Previous app falls back to Recents twice. The last match, as the window's title comes first.
fun taskId(window:String) = Regex(", taskId=(\\d+),").findAll(window).lastOrNull()?.groupValues?.get(1)?.toInt() ?: -1
val AccessibilityWindowInfo.task get() = taskId(toString())
fun Context.assist() = runCatching { startActivity(Intent(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

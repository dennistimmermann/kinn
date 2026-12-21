package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityService
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.concurrent.thread

// Apps by when they last came to the front, newest first, from Android's usage stats (empty without Usage access): up to
// Dock.recent launcher apps, newest last (on the right, next to the app in front, as in Pixel's Recents), those in skip and
// those closed in Recents since (dismissed()) left out.
fun Context.recentApps(skip:Set<String?>):List<String> {
    val now=System.currentTimeMillis()
    val events=getSystemService(UsageStatsManager::class.java).queryEvents(now-Dock.days*86_400_000L,now)
    val last=HashMap<String,Long>()
    val e=UsageEvents.Event()
    while(events.getNextEvent(e)) if(e.eventType==UsageEvents.Event.ACTIVITY_RESUMED) last[e.packageName]=e.timeStamp
    val closed=dismissed()
    return last.entries.filter { it.value>maxOf(closed[it.key] ?: 0,closed["*"] ?: 0) }.sortedByDescending { it.value }.asSequence().map { it.key }.filter { it !in skip && entry(it)!=null }.take(Dock.recent).toList().asReversed()
}
// Apps closed in Recents (see Recents), "*" for all (Clear all), by when: pref "dismissed", package=time joined by commas.
fun Context.dismissed() = prefs.getString("dismissed","")!!.split(',').mapNotNull { p ->
    p.substringAfter('=').toLongOrNull()?.let { p.substringBefore('=') to it } }.toMap()
fun Context.dismiss(pkg:String) {
    val now=System.currentTimeMillis()
    // Older ones can't matter: recent apps only go back Dock.days.
    val keep=dismissed().filterValues { now-it<Dock.days*86_400_000L }+(pkg to now)
    prefs.edit().putString("dismissed",keep.entries.joinToString(",") { "${it.key}=${it.value}" }).apply()
}
// Launcher apps by name; a name two apps share is left out.
fun Context.labels():Map<String,String> = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
    .groupBy({ it.loadLabel(packageManager).toString() },{ it.activityInfo.packageName }).mapNotNull { (k,v) -> v.distinct().singleOrNull()?.let { k to it } }.toMap()

// Apps closed in Recents, while the App bar shows recent apps: usage stats can't tell closing an app there from switching
// away, so Kinn reads the launcher's cards. Pixel's launcher (Launcher3) names its state in a window state change ("Recent
// apps"); every card (task_view) is listed, scrolled off or not, but only cards near the screen carry their app's name on
// their snapshot. Scrolling keeps the number of cards; one card fewer is a swipe (dismiss()), its app the one name gone.
// Clear all dismisses every app; any other click (a card, Android's buttons) leaves Recents.
class Recents(private val service:AccessibilityService, private val handler:Handler) {
    // Android's Recents screen is open.
    var open=false
    private var cardsWindow=-1
    private var seen=setOf<String>()
    private var count=0
    private var reading=false
    // Launcher apps by name, read when Recents opens (reading every label takes a while). Cards also hold frames named for
    // other things ("Selectable image"), which only this tells apart from apps.
    private var names:Map<String,String>?=null

    // An accessibility event; on: the App bar shows recent apps.
    fun event(e:AccessibilityEvent, on:Boolean) {
        if(!on) { open=false; return }

        when(e.eventType) {
            // Only Recents' own window ends it (on Pixels the launcher draws Android's bar too).
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> if(e.packageName?.toString()==service.launcher() && (!open || e.windowId==cardsWindow)) {
                val shown=e.text.joinToString()==service.launcherText("accessibility_recent_apps")
                if(shown && !open) { cardsWindow=e.windowId; seen=setOf(); count=0; names=null; thread { service.labels().let { handler.post { names=it } } }; read() }
                open=shown
            }
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                if(e.windowId==cardsWindow && e.text.joinToString()==service.launcherText("recents_clear_all")) service.dismiss("*")
                open=false
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if(e.windowId==cardsWindow) read()
        }
    }
    private fun read() { if(!reading) { reading=true; handler.postDelayed(scan,Timing.throttle) } }
    private val scan=Runnable {
        reading=false
        val root=service.getWindows().firstOrNull { it.id==cardsWindow }?.root
        if(!open || root==null) return@Runnable
        val apps=names ?: return@Runnable read()
        val tasks=root.tasks()
        val now=tasks.flatMap { it.names() }.mapNotNull(apps::get).toSet()
        val gone=seen-now
        if(tasks.size==count-1 && gone.size==1) service.dismiss(gone.first())
        seen=now
        count=tasks.size
    }
}

// Recents' cards (task_view_single, task_view_grouped for a split pair), and the app names on their snapshots.
private fun AccessibilityNodeInfo.tasks():List<AccessibilityNodeInfo> =
    children().flatMap { c -> if(c.viewIdResourceName?.contains(":id/task_view")==true) listOf(c) else c.tasks() }
private fun AccessibilityNodeInfo.names():List<String> =
    children().flatMap { c -> if(c.viewIdResourceName?.endsWith(":id/snapshot")==true) listOfNotNull(c.contentDescription?.toString()) else c.names() }

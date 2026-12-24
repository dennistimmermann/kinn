package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File

// Checks Kinn on other brands' Android (Firebase Test Lab via tools/testlab.sh, or any phone over adb): 3-button and gesture
// navigation, Kinn's bar against Android's, taps forwarded to Android's buttons, Previous app's task ids, moveTaskToFront
// and its Recents-twice fallback. Writes results.txt (PASS / FAIL / INFO per check), probe.txt (evidence), screenshots
// and logcat.txt to /sdcard/Download/kinn. Every check is caught: a failure is a finding, the run goes on. The JUnit test
// itself never fails. Settings and prefs it changes are restored at the end.
class DeviceProbe {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    // Without the flag UiAutomation switches off the other accessibility services, Kinn included.
    private val ui = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val app = instrumentation.targetContext
    private val tests = instrumentation.context.packageName
    private val dir = File("/sdcard/Download/kinn")
    private val log = File(dir,"probe.txt")
    private val results = File(dir,"results.txt")
    private val start = SystemClock.uptimeMillis()
    private var shots = 0
    // Settings as found before their first change, restored in reverse order.
    private val changed = LinkedHashMap<String,String>()
    // Kinn on, shown on the Home screen too and taking taps, so its keys can be tapped and checked everywhere.
    private val set = mapOf("on" to true,"home" to false,"byAndroid" to false)
    private var settings:String? = null

    @Test fun probe() {
        read("rm -rf ${dir.path}")
        dir.mkdirs()
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS }
        val prefs = app.prefs.all.filterKeys { it in set }
        val consent = app.local.getInt("consent_Bar",0)
        var mode:String? = null
        try {
            step("device") {
                info("device","${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) SDK ${Build.VERSION.SDK_INT} ${Build.DISPLAY}")
                sh("wm size")
                sh("wm density")
                mode = sh("settings get secure navigation_mode")
                sh("settings list global",navigation)
                sh("settings list secure",navigation)
                info("start navigation","navigation_mode=$mode; ${sh("cmd overlay list",navbar).lines().filter { it.startsWith("[x]") }}")
                // Test Lab turns animations off, which makes Kinn's slides instant too; 1x shows them as users see them.
                for(scale in listOf("animator_duration_scale","transition_animation_scale","window_animation_scale")) put("global",scale,"1")
                put("system","screen_off_timeout","600000")
            }
            step("Kinn on") {
                app.prefs.edit().apply { set.forEach { (k,v) -> putBoolean(k,v) } }.commit()
                app.local.edit().putInt("consent_Bar",Setup.disclosure).remove("arrived").commit()
                val me = ComponentName(app,BarService::class.java)
                val enabled = sh("settings get secure enabled_accessibility_services")
                // Remembered before the delete below, which put() doesn't see, so the end restores it.
                changed.getOrPut("secure enabled_accessibility_services") { enabled }
                val others = enabled.split(':')
                    .filter { it!="null" && it.isNotEmpty() && ComponentName.unflattenFromString(it)!=me }
                // am instrument restarts this process, which Android counts as a crash of the service: only a settings change rebinds it.
                if(others.isEmpty()) sh("settings delete secure enabled_accessibility_services") else put("secure","enabled_accessibility_services",others.joinToString(":"))
                Thread.sleep(1500)
                put("secure","enabled_accessibility_services",(others+me.flattenToString()).joinToString(":"))
                put("secure","accessibility_enabled","1")
                until(10_000) { BarService.live!=null }
            }
            check("service running") { (BarService.live!=null) to "BarService.live=${BarService.live}" }
            check("first arrival") { until(6000) { app.local.getBoolean("arrived",false) }.let { app.local.getBoolean("arrived",false) to "played to its end after $it ms" } }
            buttons()
            gestures()
            step("logcat") { File(dir,"logcat.txt").writeText(read("logcat -d -t 3000").grep(Regex("kinn|AndroidRuntime|ActivityTaskManager",RegexOption.IGNORE_CASE))) }
        } finally {
            step("restore rotation") { put("system","user_rotation","0") }
            step("restore navigation") {
                // One UI and HyperOS list no navbar overlay as enabled, so the mode is restored the way it was switched.
                if(mode!=null && sh("settings get secure navigation_mode")!=mode) navigate(mode!="0")
            }
            step("restore settings") { changed.entries.reversed().forEach { (setting,old) -> sh(if(old=="null") "settings delete $setting" else "settings put $setting $old") } }
            step("restore prefs") {
                app.prefs.edit().apply {
                    set.keys.forEach { remove(it) }
                    prefs.forEach { (k,v) -> putBoolean(k,v as Boolean) }
                }.commit()
                app.local.edit().putInt("consent_Bar",consent).commit()
            }
        }
    }

    // 3-button navigation: Kinn's bar against Android's, its taps, Previous app and the fallback, landscape.
    private fun buttons() {
        check("switch to 3-button navigation") { navigate(false) }
        step("windows") {
            ui.windows.forEach { w -> note("window type=${w.type} layer=${w.layer} id=${w.id} title=${w.title} bounds=${bounds(w).toShortString()} pkg=${w.root?.packageName}") }
            dumpNav()
        }
        check("Android's buttons found") {
            val bar = kinn().navBar(kinn().windows) ?: return@check false to "no nav bar window"
            val nodes = bar.root?.buttons() ?: return@check false to "nav bar window without nodes"
            val ids = nodes.map { it.viewIdResourceName?.substringAfter(":id/") }
            listOf("back","home","recent_apps").all { it in ids } to
                "window '${bar.title}' ${bounds(bar).toShortString()} pkg=${bar.root?.packageName}: " +
                nodes.joinToString { "${it.viewIdResourceName}|${it.contentDescription}" } + "; saved=${app.local.getString("buttons${Gravity.BOTTOM}",null)?.replace("\n"," / ")}"
        }
        check("screen corner radius") {
            val insets = metrics().windowInsets
            val corners = listOf("TL" to RoundedCorner.POSITION_TOP_LEFT,"TR" to RoundedCorner.POSITION_TOP_RIGHT,
                "BR" to RoundedCorner.POSITION_BOTTOM_RIGHT,"BL" to RoundedCorner.POSITION_BOTTOM_LEFT)
                .map { (n,p) -> n to insets.getRoundedCorner(p)?.radius }
            // Some phones report none; Kinn then uses 32 dp.
            (kinn().screenRadius()==(corners.last().second ?: app.dp(32))) to corners.joinToString { (n,r) -> "$n=$r" } + " px; Kinn uses ${kinn().screenRadius()} px, Half ${kinn().radius()} px"
        }

        settings()
        plain()
        check("bar over an app (portrait)") { aligned("app") }
        step("Android's bar over an app") { android("app") }
        check("Kinn's keys over Android's buttons") {
            val nodes = kinn().navBar(kinn().windows)?.root?.buttons()?.associateBy { it.viewIdResourceName?.substringAfter(":id/") ?: "" }
                ?: return@check false to "no nav bar window"
            val keys = main { field<List<Key>>("keys")!!.map { it.button.id to onScreen(it) } }
            val offsets = keys.map { (id,k) -> id to nodes[id]?.let { k.centerX()-Rect().also(it::getBoundsInScreen).centerX() } }
            (keys.isNotEmpty() && offsets.all { (_,d) -> d!=null && kotlin.math.abs(d)<=app.dp(4) }) to
                offsets.joinToString { (id,d) -> "$id ${d ?: "no node"} px" }
        }
        // HyperOS spends the first tap on a dimmed screen on brightening it, so that one goes to the empty test app.
        step("brighten") { metrics().bounds.let { sh("input tap ${it.centerX()} ${it.height()/4}") }; Thread.sleep(1500) }
        check("tap Kinn's Back") { tapped("back") { top()==settings } }
        check("tap Kinn's Home") {
            tapped("home") { top()==app.launcher() }.also { Thread.sleep(1500); shot("home") }
        }
        check("bar on the Home screen") { aligned("home-bar") }
        // Hide Kinn on Home: hidden there, shown in the app drawer where the launcher names it (Launcher3), hidden again after.
        check("app drawer") {
            app.prefs.edit().putBoolean("home",true).commit()
            val seen = mutableListOf<String>()
            val look = { name:String -> Thread.sleep(2000); shot(name); seen += "$name ${if(main { field<Boolean>("showing") }==true) "shown" else "hidden"}, drawer=${main { field<Boolean>("drawer") }}" }
            look("home-hide")
            val b = metrics().bounds
            sh("input swipe ${b.centerX()} ${b.height()*7/10} ${b.centerX()} ${b.height()*2/10} 200")
            look("drawer")
            key("BACK")
            look("drawer-closed")
            app.prefs.edit().putBoolean("home",false).commit()
            Thread.sleep(1500)
            null to seen.joinToString("; ")
        }
        check("tap Kinn's Recents") {
            settings()
            tapped("recent_apps") { top()!=settings }.also { Thread.sleep(1500); shot("recents") }
        }
        key("HOME")
        check("keyboard") {
            sh("am start -W -n $tests/${Typing::class.java.name}")
            Thread.sleep(2500)
            shot("keyboard")
            android("keyboard")
            dumpNav()
            unknown()
            null to "keys ${main { field<List<Key>>("keys")?.map { it.button.id } }}"
        }
        key("HOME")

        // Previous app: Plain, then Settings, in their own tasks; Kinn should bring Plain back.
        plain()
        settings()
        check("task id in AccessibilityWindowInfo.toString()") {
            val apps = kinn().windows.filter { it.type==AccessibilityWindowInfo.TYPE_APPLICATION }
            apps.forEach { note("app window: $it") }
            (apps.isNotEmpty() && apps.all { it.task>=0 }) to apps.joinToString { "${it.root?.packageName} taskId=${it.task}" } +
                "; sample: " + apps.firstOrNull()?.toString()?.take(160)
        }
        check("Previous app (moveTaskToFront)") {
            val tasks = main { field<Collection<Int>>("tasks")?.toList() }
            main { kinn().previous() }
            // Past Timing.missed, so Kinn's own check (the target not in front: fallback) has run.
            val seen = watch(Timing.missed+1000)
            shot("previous")
            val ms = seen.firstOrNull { it.second==tests }?.first ?: -1L
            // Over Timing.missed means the target didn't come to the front and the fallback ran.
            (ms in 0 until Timing.missed && seen.last().second==tests) to "Kinn's tasks $tasks, target ${main { field<Int>("target") }}; in front: ${seen.joinToString { "${it.first} ms ${it.second}" }} (expected $tests)"
        }
        check("Recents twice (quick switch fallback)") {
            if(top()!=tests) plain()
            settings()
            main { BarService::class.java.getDeclaredMethod("quickSwitch").apply { isAccessible=true }.invoke(kinn()) }
            val seen = watch(3000)
            shot("quickswitch")
            (seen.last().second==tests) to "in front: ${seen.joinToString { "${it.first} ms ${it.second}" }} (expected $tests; the launcher means Recents stayed open)"
        }
        key("HOME")

        plain()
        step("landscape") {
            put("system","accelerometer_rotation","0")
            put("system","user_rotation","1")
            Thread.sleep(3000)
        }
        check("bar over an app (landscape)") { aligned("landscape") }
        step("landscape nav") { dumpNav(); android("landscape") }
        put("system","user_rotation","0")
        Thread.sleep(2000)
    }

    // The app behind each button Kinn has no icon for, to look up the icon's name in.
    private fun unknown() = kinn().navBar(kinn().windows)?.root?.buttons().orEmpty().mapNotNull { it.viewIdResourceName }
        .filter { id -> app.buttons(Gravity.BOTTOM).any { it.id==id.substringAfter(":id/") && app.navIcon(it)==null } }.map { it.substringBefore(":id/") }.distinct()
        .forEach { pkg -> sh("pm path $pkg").lines().map { it.removePrefix("package:") }.forEach { sh("cp $it ${dir.path}/$pkg-${File(it).name}") } }

    // Gesture navigation: Kinn's handle on its bar.
    private fun gestures() {
        check("switch to gesture navigation") { navigate(true) }
        plain()
        check("gesture handle") {
            val ids = main { field<List<Key>>("keys")?.map { it.button.id } }
            val (ok,notes) = aligned("gesture-app")
            android("gesture-app")
            (ok && ids==listOf(Handle.id) && kinn().gestures()) to "keys $ids; $notes"
        }
        key("HOME")
        Thread.sleep(2000)
        shot("gesture-home")
    }

    // Kinn's key row against the navigation inset (and Android's bar window, where listed), and the screenshot there: Kinn's
    // default colours are white on black, the test app is white. A pixel just above the row's start shows whether its corner is drawn.
    private fun aligned(name:String):Pair<Boolean,String> {
        val m = metrics()
        val ins = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
        val b = m.bounds
        val expected = when { ins.right>0 -> Rect(b.right-ins.right,b.top,b.right,b.bottom); ins.left>0 -> Rect(b.left,b.top,b.left+ins.left,b.bottom)
            else -> Rect(b.left,b.bottom-ins.bottom,b.right,b.bottom) }
        val nav = kinn().navBar(kinn().windows)?.let(::bounds)
        val row = main { field<View>("strip")?.let(::onScreen) }
        val png = shot(name)
        val notes = "inset $ins, expected ${expected.toShortString()}, Android's window ${nav?.toShortString()}, Kinn's row ${row?.toShortString()}, " +
            "drawn ${main { field<Any>("drawn") }}"
        if(row==null || png==null) return false to notes
        val dark = luminance(png,row)
        val corner = when { ins.right>0 -> row.left-3 to row.top+1; ins.left>0 -> row.right+2 to row.top+1; else -> row.left+1 to row.top-3 }
            .let { (x,y) -> png.getPixel(x.coerceIn(0,png.width-1),y.coerceIn(0,png.height-1)) }
        val near = { a:Rect, c:Rect -> listOf(a.left-c.left,a.top-c.top,a.right-c.right,a.bottom-c.bottom).all { kotlin.math.abs(it)<=2 } }
        return (near(row,expected) && dark<60) to "$notes; mean luminance over the row $dark, corner pixel #${Integer.toHexString(corner)}"
    }
    private fun luminance(png:Bitmap,r:Rect):Int {
        val c = Rect(r).apply { intersect(0,0,png.width,png.height) }
        var sum = 0L
        var n = 0
        for(y in c.top until c.bottom step 2) for(x in c.left until c.right step 2) png.getPixel(x,y).let { sum += (Color.red(it)*299+Color.green(it)*587+Color.blue(it)*114)/1000; n++ }
        return if(n==0) -1 else (sum/n).toInt()
    }

    // Each brand's switch, tried in order until the insets follow (AOSP's overlay, One UI's and HyperOS's settings).
    private fun navigate(gestures:Boolean):Pair<Boolean,String> {
        val tried = mutableListOf<String>()
        if(kinn().gestures()==gestures) return true to "already"
        for(name in listOf("overlay","samsung","xiaomi")) {
            when(name) {
                "overlay" -> sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.${if(gestures) "gestural" else "threebutton"}")
                "samsung" -> { put("global","navigation_bar_gesture_while_hidden",if(gestures) "1" else "0"); if(gestures) put("global","navigation_bar_gesture_hint","1") }
                else -> put("global","force_fsg_nav_bar",if(gestures) "1" else "0")
            }
            tried += name
            if(until(6000) { kinn().gestures()==gestures }>=0) {
                Thread.sleep(2000)
                shot(if(gestures) "gesture-mode" else "button-mode")
                return true to "by $name (tried $tried); navigation_mode=${sh("settings get secure navigation_mode")}"
            }
        }
        shot("navigation-failed")
        return false to "tried $tried; navigation_mode=${sh("settings get secure navigation_mode")}"
    }

    private val navigation = Regex("navigation|fsg",RegexOption.IGNORE_CASE)
    private val navbar = Regex("navbar",RegexOption.IGNORE_CASE)

    private fun kinn() = BarService.live ?: error("Kinn's service isn't running")
    private fun metrics() = kinn().getSystemService(WindowManager::class.java).currentWindowMetrics
    @Suppress("UNCHECKED_CAST")
    private fun <T> field(name:String) = BarService::class.java.getDeclaredField(name).apply { isAccessible=true }.get(kinn()) as T?
    private fun <T> main(block:()->T):T {
        var r:Result<T>? = null
        instrumentation.runOnMainSync { r = runCatching(block) }
        return r!!.getOrThrow()
    }
    private fun onScreen(v:View) = IntArray(2).let { v.getLocationOnScreen(it); Rect(it[0],it[1],it[0]+v.width,it[1]+v.height) }
    // Taps Kinn's key and waits for done; on a miss, whether a second tap or Kinn's forward() alone does it.
    private fun tapped(id:String, done:()->Boolean):Pair<Boolean,String> {
        tap(id)
        val ms = until(3000,done)
        if(ms>=0) return true to "top ${top()} after $ms ms"
        val notes = "missed: top ${top()}"
        tap(id)
        val again = until(3000,done)
        if(again>=0) return false to "$notes; a second tap worked after $again ms"
        val button = main { field<List<Key>>("keys")!!.first { it.button.id==id }.button }
        val forwarded = main { kinn().forward(button,false) }
        val direct = until(3000,done)
        return false to "$notes; a second tap missed too; forward() returned $forwarded, ${if(direct>=0) "and worked after $direct ms" else "without effect"}; top ${top()}"
    }
    // The same view with Kinn off, so Android's own bar shows for comparison.
    private fun android(name:String) {
        app.prefs.edit().putBoolean("on",false).commit()
        Thread.sleep(1500)
        shot("$name-android")
        app.prefs.edit().putBoolean("on",true).commit()
        Thread.sleep(1500)
    }
    // Taps Kinn's key for Android's button id where Kinn drew it.
    private fun tap(id:String) {
        val k = main { field<List<Key>>("keys")?.firstOrNull { it.button.id==id }?.let(::onScreen) } ?: error("Kinn has no key $id")
        sh("input tap ${k.centerX()} ${k.centerY()}")
    }
    // Ms until done() held, polled every 50 ms; -1 when it didn't within ms.
    private fun until(ms:Long, done:()->Boolean):Long {
        val t0 = SystemClock.uptimeMillis()
        while(SystemClock.uptimeMillis()-t0<ms) { if(runCatching(done).getOrDefault(false)) return SystemClock.uptimeMillis()-t0; Thread.sleep(50) }
        return -1
    }
    // The app in front for ms, each change with its time: a switch that comes back shows.
    private fun watch(ms:Long):List<Pair<Long,String?>> {
        val t0 = SystemClock.uptimeMillis()
        val seen = mutableListOf<Pair<Long,String?>>()
        while(SystemClock.uptimeMillis()-t0<ms) {
            val now = runCatching { top() }.getOrNull()
            if(seen.lastOrNull()?.second!=now || seen.isEmpty()) seen += (SystemClock.uptimeMillis()-t0) to now
            Thread.sleep(50)
        }
        return seen
    }
    // The test app's plain white activity in its own task, and Android's Settings, each in front after it returns.
    private fun plain() {
        sh("am start -W --activity-clear-task -n $tests/${Plain::class.java.name}")
        until(3000) { top()==tests }
        Thread.sleep(1500)
    }
    private fun settings() {
        sh("am start -W -a android.settings.SETTINGS")
        until(3000) { top()!=null && top()!=tests && top()!=app.launcher() }
        Thread.sleep(1500)
        if(settings==null) settings=top()
    }

    private fun step(name:String, block:()->Unit) {
        note("== $name")
        runCatching(block).onFailure { note("FAILED $name: ${it.stackTraceToString()}") }
    }
    // A check: true PASS, false FAIL, null INFO, with its notes; a thrown check is a FAIL.
    private fun check(name:String, block:()->Pair<Boolean?,String>) {
        note("== $name")
        val (ok,notes) = runCatching(block).getOrElse { false to "threw ${it.stackTraceToString().lines().take(4).joinToString(" | ")}" }
        record(when(ok) { true -> "PASS"; false -> "FAIL"; null -> "INFO" },name,notes)
    }
    private fun info(name:String, notes:String) = record("INFO",name,notes)
    private fun record(status:String, name:String, notes:String) {
        val line = "$status  $name: $notes"
        Log.i("KinnProbe",line)
        note(line)
        results.appendText(line+"\n")
    }
    private fun note(line:String) = log.appendText("%6.1f %s\n".format((SystemClock.uptimeMillis()-start)/1000f,line))
    private fun read(fd:ParcelFileDescriptor) = ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().readText().trim()
    // UiAutomation runs commands without a shell, so no pipes or quotes: filters run here.
    private fun read(cmd:String) = read(ui.executeShellCommand(cmd))
    private fun String.grep(only:Regex) = lines().filter { only.containsMatchIn(it) }.joinToString("\n")
    private fun sh(cmd:String, only:Regex?=null) = read(cmd).let { if(only==null) it else it.grep(only) }.also { note("$ $cmd\n$it") }
    private fun put(namespace:String, key:String, value:String) {
        changed.getOrPut("$namespace $key") { sh("settings get $namespace $key") }
        sh("settings put $namespace $key $value")
    }
    private fun key(name:String) { sh("input keyevent KEYCODE_$name"); Thread.sleep(1500) }
    private fun shot(name:String):Bitmap? {
        // A hardware bitmap, which can't be read by pixel.
        val bitmap = ui.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888,false) ?: return null.also { note("no screenshot: $name") }
        File(dir,"%02d-%s.png".format(++shots,name)).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
        return bitmap
    }

    private fun bounds(w:AccessibilityWindowInfo) = Rect().also(w::getBoundsInScreen)
    // Windows are listed top first.
    private fun top() = ui.windows.firstOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }?.root?.packageName?.toString()
    private fun dumpNav() {
        val w = kinn().navBar(kinn().windows) ?: return note("no nav bar window")
        note("nav window id=${w.id} title=${w.title} bounds=${bounds(w).toShortString()}")
        w.root?.let { dump(it,1) }
    }
    private fun dump(node:AccessibilityNodeInfo, depth:Int) {
        note("  ".repeat(depth)+"${node.className} id=${node.viewIdResourceName} desc=${node.contentDescription} text=${node.text} " +
            "bounds=${Rect().also(node::getBoundsInScreen).toShortString()} clickable=${node.isClickable} children=${node.childCount}")
        for(i in 0 until node.childCount) node.getChild(i)?.let { dump(it,depth+1) }
    }
}

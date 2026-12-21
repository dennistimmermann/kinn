package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.Display
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

// Evidence of how Kinn behaves on other brands' Android (Firebase Test Lab, or any phone over adb): device facts, Android's
// nav bar windows and nodes, screenshots and a short recording, all in /sdcard/Download/kinn. A probe, not a check: a
// failed step is logged and the run goes on. Settings and prefs it changes are restored at the end.
class DeviceProbe {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    // Without the flag UiAutomation switches off the other accessibility services, Kinn included.
    private val ui = instrumentation.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val app = instrumentation.targetContext
    private val dir = File("/sdcard/Download/kinn")
    private val log = File(dir,"probe.txt")
    private val start = SystemClock.uptimeMillis()
    private var shots = 0
    // Settings as found before their first change, restored in reverse order.
    private val changed = LinkedHashMap<String,String>()
    private val keys = listOf("on","home")

    @Test fun probe() {
        read("rm -rf ${dir.path}")
        dir.mkdirs()
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS }
        val prefs = app.prefs.all.filterKeys { it in keys }
        val consent = app.local.getInt("consent_Bar",0)
        var mode:String? = null
        var overlay:String? = null
        try {
            step("device") {
                note("${Build.MANUFACTURER} ${Build.MODEL} SDK ${Build.VERSION.SDK_INT} ${Build.DISPLAY}")
                note("screen ${screen()} density ${app.resources.displayMetrics.densityDpi}")
                mode = sh("settings get secure navigation_mode")
                sh("settings list global",navigation)
                sh("settings list secure",navigation)
                overlay = Regex("""\[x] (\S+)""").find(sh("cmd overlay list",navbar))?.groupValues?.get(1)
                sh("wm size")
                sh("wm density")
                sh("settings list global",Regex("animator|animation_scale"))
                // Test Lab turns animations off, which makes Kinn's slides instant too; 1x shows them as users see them.
                for(scale in listOf("animator_duration_scale","transition_animation_scale","window_animation_scale")) put("global",scale,"1")
            }
            step("3-button navigation") {
                sh("cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.threebutton")
                sh("settings get secure navigation_mode")
                if(Build.MANUFACTURER.equals("samsung",true)) {
                    put("global","navigation_bar_gesture_while_hidden","0")
                    put("global","navigation_bar_gesture_hint","0")
                    sh("settings get secure navigation_mode")
                }
                Thread.sleep(2000)
                shot("navigation")
            }
            step("Kinn on") {
                app.prefs.edit().putBoolean("on",true).putBoolean("home",true).commit()
                app.local.edit().putInt("consent_Bar",Setup.disclosure).commit()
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
                val until = SystemClock.uptimeMillis()+10_000
                while(BarService.live==null && SystemClock.uptimeMillis()<until) Thread.sleep(100)
                note("BarService.live=${BarService.live}")
                note(sh("dumpsys accessibility").lines().filter { "services:" in it }.joinToString("\n"))
            }
            step("apks") {
                // SystemUI and the launcher draw Android's bar; their APKs list the drawable names Kinn can borrow icons by.
                for((name,pkg) in listOf("systemui" to "com.android.systemui","launcher" to app.launcher()))
                    sh("pm path $pkg").lines().firstOrNull()?.removePrefix("package:")?.let { sh("cp $it ${dir.path}/$name.apk") }
            }
            step("views") {
                // Every visible window's real view tree (positions, padding, translation), for where Android draws its icons.
                ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("cmd window dump-visible-window-views")).use { File(dir,"views.zip").outputStream().use(it::copyTo) }
            }
            step("windows") {
                ui.windows.forEach { w -> note("window type=${w.type} layer=${w.layer} id=${w.id} title=${w.title} bounds=${bounds(w).toShortString()} " +
                    "active=${w.isActive} focused=${w.isFocused} pkg=${w.root?.packageName}") }
                dumpNav()
                Thread.sleep(3000)
                note("saved buttons: ${app.local.all.filterKeys { it.startsWith("buttons") }}")
            }
            step("home") { key("HOME"); after("home") }
            step("settings") { settings(); after("settings",true) }
            step("keyboard") { sh("am start -n ${instrumentation.context.packageName}/${Typing::class.java.name}"); after("keyboard",true) }
            step("back") { key("BACK"); after("back") }
            step("recents") { key("APP_SWITCH"); after("recents") }
            step("home again") { key("HOME"); after("home") }
            step("landscape") {
                settings()
                after("settings")
                put("system","accelerometer_rotation","0")
                frames("rotate") { put("system","user_rotation","1"); Thread.sleep(2500) }
                shot("landscape")
                note("top: ${top()}")
                dumpNav()
                put("system","user_rotation","0")
                after("portrait")
            }
            step("tap Kinn's Home") {
                val bar = navWindows().firstOrNull()?.let(::bounds) ?: screen().let { Rect(0,it.y-app.dp(48),it.x,it.y) }
                val home = app.buttons(Gravity.BOTTOM).first { it.id=="home" }
                sh("input tap ${(bar.left+bar.width()*(home.start+home.end)/2).toInt()} ${bar.centerY()}")
                after("tapped-home")
            }
            step("recording") {
                // Runs on until its time limit; reading its output waits for that.
                val recording = ui.executeShellCommand("screenrecord --time-limit 6 ${dir.path}/slide.mp4")
                frames("slides") {
                    key("HOME")
                    Thread.sleep(1500)
                    settings()
                    Thread.sleep(1500)
                    key("HOME")
                    Thread.sleep(1000)
                }
                note("screenrecord: ${read(recording)}")
            }
            step("logcat") { File(dir,"logcat.txt").writeText(read("logcat -d -t 2000").grep(Regex("chin|kinn|AndroidRuntime",RegexOption.IGNORE_CASE))) }
        } finally {
            step("restore navigation") { if(mode!=null && overlay!=null && sh("settings get secure navigation_mode")!=mode) sh("cmd overlay enable-exclusive --category $overlay") }
            step("restore settings") { changed.entries.reversed().forEach { (setting,old) -> sh(if(old=="null") "settings delete $setting" else "settings put $setting $old") } }
            step("restore prefs") { app.prefs.edit().apply {
                keys.forEach { remove(it) }
                prefs.forEach { (k,v) -> if(v is Boolean) putBoolean(k,v) else putInt(k,v as Int) }
            }.commit()
                app.local.edit().putInt("consent_Bar",consent).commit() }
        }
    }

    private val navigation = Regex("navigation",RegexOption.IGNORE_CASE)
    private val navbar = Regex("navbar",RegexOption.IGNORE_CASE)

    private fun step(name:String, block:()->Unit) {
        note("== $name")
        runCatching(block).onFailure { note("FAILED $name: ${it.stackTraceToString()}") }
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
    private fun key(name:String) = sh("input keyevent KEYCODE_$name")
    private fun settings() = sh("am start -a android.settings.SETTINGS")
    private fun shot(name:String) {
        val bitmap = ui.takeScreenshot() ?: return note("no screenshot: $name")
        File(dir,"%02d-%s.png".format(++shots,name)).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    private fun after(name:String, nav:Boolean=false) {
        Thread.sleep(1500)
        shot(name)
        note("top: ${top()}")
        if(nav) dumpNav()
        note("kinn: ${state()}")
    }
    // BarService's own fields (it keeps them private), so a run shows why Kinn is up, hidden or late.
    private fun state():String {
        val s = BarService.live ?: return "not running"
        return BarService::class.java.declaredFields.filter { f -> f.type.isPrimitive || f.type==String::class.java || f.name=="drawn" }
            .joinToString(" ") { f -> f.isAccessible=true; "${f.name}=${f.get(s)}" } + " windows=" + windows().joinToString { "${it.translationX},${it.translationY}" }
    }
    // Kinn's sliding panel (one since the bar and App bar became one rectangle), as a list for the dumps below.
    private fun windows() = BarService.live?.let { s -> BarService::class.java.getDeclaredField("panel").apply { isAccessible=true }.get(s) as View? }.let(::listOfNotNull)
    // Kinn's slide, frame by frame: the bar panel's offset on each frame while block runs, written to frames-<name>.txt.
    private fun frames(name:String, block:()->Unit) {
        val rows = ConcurrentLinkedQueue<String>()
        val t0 = SystemClock.uptimeMillis()
        var on = true
        val frame = object: Choreographer.FrameCallback { override fun doFrame(n:Long) {
            rows.add("%5d %s".format(SystemClock.uptimeMillis()-t0,windows().firstOrNull()?.let { "${it.translationX} ${it.translationY}" } ?: "-"))
            if(on) Choreographer.getInstance().postFrameCallback(this)
        } }
        instrumentation.runOnMainSync { Choreographer.getInstance().postFrameCallback(frame) }
        try { block() } finally { on=false }
        File(dir,"frames-$name.txt").writeText(rows.joinToString("\n"))
    }

    private fun screen() = Point().also {
        @Suppress("DEPRECATION") app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(it)
    }
    private fun bounds(w:AccessibilityWindowInfo) = Rect().also(w::getBoundsInScreen)
    // Windows are listed top first.
    private fun top() = ui.windows.firstOrNull { it.type==AccessibilityWindowInfo.TYPE_APPLICATION && !it.isInPictureInPictureMode }?.root?.packageName
    // Android's bar: titled so on AOSP, else a thin system window along the bottom or a side.
    private fun navWindows():List<AccessibilityWindowInfo> {
        val s = screen()
        return ui.windows.filter { w ->
            val b = bounds(w)
            w.title?.contains("NavigationBar",true)==true || w.type==AccessibilityWindowInfo.TYPE_SYSTEM &&
                (b.bottom==s.y && b.width()>s.x/2 && b.height()<s.y/8 || (b.left==0 || b.right==s.x) && b.height()>s.y/2 && b.width()<s.x/8)
        }
    }
    private fun dumpNav() {
        val found = navWindows()
        if(found.isEmpty()) note("no nav bar window")
        found.forEach { w -> note("nav window id=${w.id} title=${w.title} bounds=${bounds(w).toShortString()}"); w.root?.let { dump(it,1) } }
    }
    private fun dump(node:AccessibilityNodeInfo, depth:Int) {
        note("  ".repeat(depth)+"${node.className} id=${node.viewIdResourceName} desc=${node.contentDescription} text=${node.text} " +
            "bounds=${Rect().also(node::getBoundsInScreen).toShortString()} clickable=${node.isClickable} children=${node.childCount}")
        for(i in 0 until node.childCount) node.getChild(i)?.let { dump(it,depth+1) }
    }
}

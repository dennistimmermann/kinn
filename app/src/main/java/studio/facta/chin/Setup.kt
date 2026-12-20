package studio.facta.chin

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager

// What Chin needs and what the user agreed to, without any UI, so the redesign can present it however it likes.
// Required steps come first; optional ones are offered once and stay reachable from settings.
enum class Step(val required:Boolean) { Navigation(true), Bar(true), Smooth(false), Tracking(false) }

object Setup {
    // Bump when a disclosure text changes materially, so users are asked again (Play wants consent to the current text).
    const val disclosure = 1

    fun done(c:Context,s:Step):Boolean = when(s) {
        Step.Navigation -> !c.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets.gestures()
        Step.Bar -> consented(c,s) && enabled(c,BarService::class.java)
        Step.Smooth -> Settings.canDrawOverlays(c)
        Step.Tracking -> consented(c,s) && enabled(c,Tracker::class.java)
    }

    // First required step not done, then optional steps not yet offered.
    fun next(c:Context):Step? = Step.entries.firstOrNull { it.required && !done(c,it) }
        ?: Step.entries.firstOrNull { !it.required && !done(c,it) && !c.prefs.getBoolean("offered_${it.name}",false) }

    // Permission already on but no consent to the current text (e.g. enabled over adb, or the text changed):
    // onboarding asks for consent only ("Agree and continue"), without a trip to Settings.
    fun consentOnly(c:Context,s:Step) = !consented(c,s) && when(s) {
        Step.Bar -> enabled(c,BarService::class.java)
        Step.Tracking -> enabled(c,Tracker::class.java)
        else -> false
    }

    fun offered(c:Context,s:Step) = c.prefs.edit().putBoolean("offered_${s.name}",true).apply()
    fun consented(c:Context,s:Step) = c.prefs.getInt("consent_${s.name}",0)>=disclosure
    fun consent(c:Context,s:Step) = c.prefs.edit().putInt("consent_${s.name}",disclosure).apply()

    // An app can't open its own accessibility-service page (that needs a system permission), so this opens the list
    // with Chin's entry highlighted; the extras are Settings' own deep-link arguments and are ignored elsewhere.
    fun intent(c:Context,s:Step):Intent = when(s) {
        Step.Navigation -> Intent("com.android.settings.NAVIGATION_MODE_SETTINGS").takeIf { it.resolveActivity(c.packageManager)!=null }
            ?: Intent(Settings.ACTION_SETTINGS)
        Step.Bar,Step.Tracking -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            val key=ComponentName(c,if(s==Step.Bar) BarService::class.java else Tracker::class.java).flattenToString()
            putExtra(":settings:fragment_args_key",key)
            putExtra(":settings:show_fragment_args",Bundle().apply { putString(":settings:fragment_args_key",key) })
        }
        Step.Smooth -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:${c.packageName}"))
    }

    private fun enabled(c:Context,service:Class<*>) = c.getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { it.resolveInfo.serviceInfo.let { i -> i.packageName==c.packageName && i.name==service.name } }
}

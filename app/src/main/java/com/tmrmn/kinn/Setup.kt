package com.tmrmn.kinn

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

// What Kinn needs and what the user agreed to, without any UI.
// Navigation only explains the two modes and needs nothing; optional steps are offered once and stay reachable from settings.
enum class Step(val required:Boolean) { Navigation(false), Bar(true), Smooth(false), Usage(false) }

object Setup {
    // Bump when a disclosure text changes materially, so users are asked again (Play wants consent to the current text).
    const val disclosure = 8

    fun done(c:Context,s:Step):Boolean = when(s) {
        Step.Navigation -> true
        Step.Bar -> consented(c,s) && enabled(c)
        Step.Smooth -> Settings.canDrawOverlays(c)
        Step.Usage -> c.getSystemService(AppOpsManager::class.java)
            .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,Process.myUid(),c.packageName)==AppOpsManager.MODE_ALLOWED
    }

    // Onboarding's steps; Usage access is asked for when Recent apps is picked for the Dock (DockPage).
    val steps = Step.entries-Step.Usage

    // First required step not done, then optional steps not yet offered.
    fun next(c:Context):Step? = steps.firstOrNull { it.required && !done(c,it) }
        ?: steps.firstOrNull { !it.required && !done(c,it) && !c.local.getBoolean("offered_${it.name}",false) }

    // Onboarding is over once finished, or with nothing left to do; access lost later never starts it again (Settings, the
    // Dock and its page say what is missing). A newer disclosure opens AgreeBar alone (Main).
    fun onboarded(c:Context) = c.local.getBoolean("onboarded",false) || next(c)==null
    fun finish(c:Context) = c.local.edit().putBoolean("onboarded",true).apply()

    // Permission already on but no consent to the current text (e.g. enabled over adb, or the text changed):
    // onboarding, AgreeBar and the permission page ask for consent only ("Agree and continue"), without a trip to Settings.
    fun consentOnly(c:Context,s:Step) = s==Step.Bar && !consented(c,s) && enabled(c)
    // Agreed to an older text, so the new one says what changed.
    fun outdated(c:Context,s:Step) = c.local.getInt("consent_${s.name}",0) in 1 until disclosure

    fun offered(c:Context,s:Step) = c.local.edit().putBoolean("offered_${s.name}",true).apply()
    fun consented(c:Context,s:Step) = c.local.getInt("consent_${s.name}",0)>=disclosure
    fun consent(c:Context,s:Step) = c.local.edit().putInt("consent_${s.name}",disclosure).apply()

    // An app can't open its own accessibility-service page (that needs a system permission), so this opens the list
    // with Kinn's entry highlighted; the extras are Settings' own deep-link arguments and are ignored elsewhere.
    fun intent(c:Context,s:Step):Intent = when(s) {
        Step.Navigation -> Intent("com.android.settings.NAVIGATION_MODE_SETTINGS").takeIf { it.resolveActivity(c.packageManager)!=null }
            ?: Intent(Settings.ACTION_SETTINGS)
        Step.Bar -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            val key=ComponentName(c,BarService::class.java).flattenToString()
            putExtra(":settings:fragment_args_key",key)
            putExtra(":settings:show_fragment_args",Bundle().apply { putString(":settings:fragment_args_key",key) })
        }
        Step.Smooth -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:${c.packageName}"))
        // Kinn's own entry where Settings has that page, else the list.
        Step.Usage -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,Uri.parse("package:${c.packageName}")).takeIf { it.resolveActivity(c.packageManager)!=null }
            ?: Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
    }
    fun open(c:Context,s:Step) = c.startActivity(intent(c,s))

    private fun enabled(c:Context) = c.getSystemService(AccessibilityManager::class.java)
        .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .any { it.resolveInfo.serviceInfo.let { i -> i.packageName==c.packageName && i.name==BarService::class.java.name } }
}

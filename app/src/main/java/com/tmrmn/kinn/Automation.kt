package com.tmrmn.kinn

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle

// Sets "Use Kinn", as its switch and the Quick Settings tile do; null flips it.
fun Context.turn(on:Boolean?) = prefs.edit().putBoolean("on",on ?: !prefs.getBoolean("on",true)).apply()

// From other apps, so any other action is ignored; extras are never read.
private fun Context.run(action:String?) = when(action) {
    "com.tmrmn.kinn.action.ON" -> turn(true)
    "com.tmrmn.kinn.action.OFF" -> turn(false)
    "com.tmrmn.kinn.action.TOGGLE" -> turn(null)
    else -> Unit
}

// Broadcasts from automation apps (Tasker's Send Intent, adb). Exported without a permission: it reads nothing,
// returns nothing and can only switch Kinn on or off, as anyone can with the Quick Settings tile.
class Automation:BroadcastReceiver() {
    override fun onReceive(context:Context, intent:Intent) = context.run(intent.action)
}

// Launcher shortcuts (res/xml/shortcuts.xml): no UI, applies and finishes.
class Shortcut:Activity() {
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        run(intent.action)
        finish()
    }
}

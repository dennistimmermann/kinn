package com.tmrmn.kinn

import android.content.SharedPreferences
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

// Quick Settings tile for the same on/off switch as the app's "Use Kinn".
class Toggle: TileService() {
    // Kept in a field: SharedPreferences holds listeners weakly. Follows automation and the app's switch while shown.
    private val changed=SharedPreferences.OnSharedPreferenceChangeListener { _,key -> if(key=="on") sync() }
    override fun onStartListening() {
        prefs.registerOnSharedPreferenceChangeListener(changed)
        sync()
    }
    override fun onStopListening() = prefs.unregisterOnSharedPreferenceChangeListener(changed)
    override fun onClick() {
        turn(null)
        sync()
    }
    private fun sync() {
        qsTile?.apply { state=if(prefs.getBoolean("on",true)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() }
    }
}

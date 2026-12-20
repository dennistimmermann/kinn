package studio.facta.chin

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

// Quick Settings tile for the same on/off switch as the app's "Show navigation bar".
class Toggle: TileService() {
    override fun onStartListening() = sync()
    override fun onClick() {
        prefs.edit().putBoolean("on",!prefs.getBoolean("on",true)).apply()
        sync()
    }
    private fun sync() {
        qsTile?.apply { state=if(prefs.getBoolean("on",true)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE; updateTile() }
    }
}

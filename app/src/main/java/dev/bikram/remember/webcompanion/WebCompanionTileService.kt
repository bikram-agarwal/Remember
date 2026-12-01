package dev.bikram.remember.webcompanion

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.EntryPointAccessors
import dev.bikram.remember.BuildConfig
import dev.bikram.remember.R
import dev.bikram.remember.di.WebCompanionEntryPoint

class WebCompanionTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        if (!BuildConfig.WEB_COMPANION_ENABLED) return
        val controller = entryPoint().webCompanionController()
        controller.toggleServer()
        syncTileState()
    }

    private fun syncTileState() {
        val tile = qsTile ?: return
        tile.label = getString(R.string.web_companion_tile_label)
        tile.contentDescription = getString(R.string.web_companion_tile_label)
        if (!BuildConfig.WEB_COMPANION_ENABLED) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.updateTile()
            return
        }
        val state = entryPoint().webCompanionController().state.value
        tile.state = if (state.running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle =
            if (state.running) {
                state.urls.firstOrNull()?.removePrefix("http://") ?: getString(R.string.web_companion_status_running)
            } else {
                getString(R.string.web_companion_status_stopped)
            }
        tile.updateTile()
    }

    private fun entryPoint(): WebCompanionEntryPoint = EntryPointAccessors.fromApplication(applicationContext, WebCompanionEntryPoint::class.java)
}

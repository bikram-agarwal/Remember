package dev.bikram.remember.webcompanion

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dagger.hilt.android.EntryPointAccessors
import dev.bikram.remember.BuildConfig
import dev.bikram.remember.R
import dev.bikram.remember.di.WebCompanionEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WebCompanionTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var following: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        if (!BuildConfig.WEB_COMPANION_ENABLED) {
            syncTileState()
            return
        }
        // Starting or stopping the server takes a moment and happens in the service, so the tile follows the server's
        // state for as long as it is on screen rather than reading it once at the tap (when it is still the old one).
        following =
            scope.launch {
                entryPoint().webCompanionController().state.collect { syncTileState() }
            }
    }

    override fun onStopListening() {
        following?.cancel()
        following = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (!BuildConfig.WEB_COMPANION_ENABLED) return
        entryPoint().webCompanionController().toggleServer()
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
                state.urls.firstOrNull()?.substringAfter("://") ?: getString(R.string.web_companion_status_running)
            } else {
                getString(R.string.web_companion_status_stopped)
            }
        tile.updateTile()
    }

    private fun entryPoint(): WebCompanionEntryPoint = EntryPointAccessors.fromApplication(applicationContext, WebCompanionEntryPoint::class.java)
}

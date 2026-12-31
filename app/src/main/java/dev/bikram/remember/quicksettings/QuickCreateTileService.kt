package dev.bikram.remember.quicksettings

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.bikram.remember.R
import dev.bikram.remember.quickcapture.QuickAddActivity

abstract class QuickCreateTileService : TileService() {
    protected abstract val tileLabelRes: Int
    protected abstract val requestCode: Int

    protected abstract fun createLaunchIntent(): Intent

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.label = getString(tileLabelRes)
            tile.contentDescription = getString(tileLabelRes)
            tile.state = Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun {
                launchQuickAdd()
            }
        } else {
            launchQuickAdd()
        }
    }

    private fun launchQuickAdd() {
        val intent = createLaunchIntent()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    QuickAddActivity.noAnimationActivityOptions(this),
                ),
            )
        } else {
            startActivityAndCollapseCompat(intent)
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startActivityAndCollapseCompat(intent: Intent) {
        startActivityAndCollapse(intent)
    }
}

class NewNoteTileService : QuickCreateTileService() {
    override val tileLabelRes: Int = R.string.shortcut_new_note_long
    override val requestCode: Int = 0x514E4F54

    override fun createLaunchIntent(): Intent = QuickAddActivity.newNoteIntent(this)
}

class NewListTileService : QuickCreateTileService() {
    override val tileLabelRes: Int = R.string.shortcut_new_list_long
    override val requestCode: Int = 0x514C4953

    override fun createLaunchIntent(): Intent = QuickAddActivity.newListIntent(this)
}

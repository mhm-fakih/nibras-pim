package com.knotes.shots

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi

/**
 * A Quick Settings tile: tap it and the shade closes and a screenshot is taken (into the open
 * session, or a note of its own). Needs the screenshot accessibility service switched on.
 */
@RequiresApi(24)
class ShotTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (ShotService.instance == null) {
            // Off: open the page that explains how to switch it on (the tile must collapse the shade itself).
            val i = android.content.Intent(this, com.knotes.MainActivity::class.java)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(com.knotes.MainActivity.EXTRA_DEST, com.knotes.ui.SHOTS_DEST)
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(android.app.PendingIntent.getActivity(this, 0, i, android.app.PendingIntent.FLAG_IMMUTABLE))
            } else @Suppress("DEPRECATION") startActivityAndCollapse(i)
            return
        }
        ShotService.shoot(this, fromShade = true)
    }
}

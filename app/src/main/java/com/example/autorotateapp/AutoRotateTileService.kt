package com.example.autorotateapp

import android.content.Intent
import android.graphics.drawable.Icon
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class AutoRotateTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()

        // WRITE_SETTINGS is required for both auto and lock modes; if missing,
        // open the app so the user can grant it
        if (RotationService.mode == RotationMode.OFF && !Settings.System.canWrite(this)) {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }

        // Two options only: AUTO-ROTATE <-> LOCK
        // From OFF the first click starts AUTO-ROTATE
        val intent = Intent(this, RotationService::class.java)
        val nextMode = when (RotationService.mode) {
            RotationMode.AUTO -> RotationService.MODE_LOCK
            else -> RotationService.MODE_AUTO
        }
        intent.putExtra(RotationService.EXTRA_MODE, nextMode)
        startForegroundService(intent)

        // The service updates its mode asynchronously; refresh the tile
        // immediately and again shortly after to catch the new state
        refreshTile()
        android.os.Handler(mainLooper).postDelayed({ refreshTile() }, 400)
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        tile.label = "Auto-Rotate"
        when (RotationService.mode) {
            RotationMode.AUTO -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = "Auto"
                tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_auto_rotate)
                tile.icon?.setTint(AUTO_TINT)
            }
            RotationMode.LOCK -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = "Locked"
                tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_lock)
                tile.icon?.setTint(LOCK_TINT)
            }
            RotationMode.OFF -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Off"
                tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_auto_rotate)
            }
        }
        tile.updateTile()
    }

    companion object {
        // Tint shown when the tile is NOT highlighted by the system
        private const val AUTO_TINT = 0xFF4CAF50.toInt()  // green
        private const val LOCK_TINT = 0xFFFF9800.toInt()  // orange
    }
}
package com.hachazo.app.service

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.hachazo.app.R
import com.hachazo.app.data.Prefs
import com.hachazo.app.torch.TorchController
import com.hachazo.app.util.HapticHelper

class TorchTileService : TileService() {

    private val torchController: TorchController by lazy { TorchController.getInstance(this) }

    private val torchListener: (Boolean) -> Unit = { updateTile() }

    override fun onStartListening() {
        super.onStartListening()
        torchController.addListener(torchListener)
        updateTile()
    }

    override fun onStopListening() {
        torchController.removeListener(torchListener)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val wasOn = if (torchController.hasSyncedState) {
            torchController.isTorchOn
        } else {
            qsTile?.state == Tile.STATE_ACTIVE
        }
        if (torchController.setTorch(!wasOn)) {
            HapticHelper.vibrateToggle(this, torchController.isTorchOn)
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val effectiveOn = when {
            !torchController.hasTorch() -> {
                tile.state = Tile.STATE_UNAVAILABLE
                false
            }
            torchController.hasSyncedState -> {
                val on = torchController.isTorchOn
                tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                on
            }
            else -> {
                if (tile.state == Tile.STATE_UNAVAILABLE) {
                    tile.state = Tile.STATE_INACTIVE
                }
                tile.state == Tile.STATE_ACTIVE
            }
        }
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (effectiveOn && torchController.supportsBrightness) {
                "${Prefs.getBrightnessPercent(this)}%"
            } else {
                null
            }
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_torch)
        tile.updateTile()
    }
}

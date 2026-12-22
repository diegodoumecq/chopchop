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

    private lateinit var torchController: TorchController

    private val torchListener: (Boolean) -> Unit = { updateTile() }

    override fun onCreate() {
        super.onCreate()
        torchController = TorchController.getInstance(this)
    }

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
        if (!::torchController.isInitialized) {
            torchController = TorchController.getInstance(this)
        }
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
        if (!::torchController.isInitialized || !torchController.hasTorch()) {
            tile.state = Tile.STATE_UNAVAILABLE
        } else {
            tile.state = if (torchController.isTorchOn) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        }
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (::torchController.isInitialized && torchController.isTorchOn && torchController.supportsBrightness) {
                "${Prefs.getBrightnessPercent(this)}%"
            } else {
                null
            }
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_torch)
        tile.updateTile()
    }
}

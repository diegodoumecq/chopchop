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

    private var torchController: TorchController? = null

    override fun onStartListening() {
        super.onStartListening()
        if (torchController == null) {
            torchController = TorchController(this) { updateTile() }
        }
        torchController?.register()
        updateTile()
    }

    override fun onStopListening() {
        torchController?.unregister()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val controller = torchController ?: TorchController(this).also { torchController = it }
        if (controller.toggleTorch()) {
            HapticHelper.vibrateToggle(this, controller.isTorchOn)
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val controller = torchController
        if (controller == null || !controller.hasFlash()) {
            tile.state = Tile.STATE_UNAVAILABLE
        } else {
            tile.state = if (controller.isTorchOn) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        }
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (controller != null && controller.isTorchOn && controller.supportsBrightness) {
                "${Prefs.getBrightnessPercent(this)}%"
            } else {
                null
            }
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_torch)
        tile.updateTile()
    }
}

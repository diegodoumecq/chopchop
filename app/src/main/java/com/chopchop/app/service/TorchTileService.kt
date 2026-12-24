package com.chopchop.app.service

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.chopchop.app.R
import com.chopchop.app.data.Prefs
import com.chopchop.app.torch.TorchController
import com.chopchop.app.util.HapticHelper

class TorchTileService : TileService() {

    companion object {
        internal fun resolveTileState(
            hasTorch: Boolean,
            hasSyncedState: Boolean,
            isTorchOn: Boolean,
            currentState: Int
        ): Int = when {
            !hasTorch -> Tile.STATE_UNAVAILABLE
            hasSyncedState -> if (isTorchOn) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            currentState == Tile.STATE_UNAVAILABLE -> Tile.STATE_INACTIVE
            else -> currentState
        }
    }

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
        } else {
            Toast.makeText(this, R.string.torch_toggle_failed, Toast.LENGTH_SHORT).show()
        }
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        tile.state = resolveTileState(
            hasTorch = torchController.hasTorch(),
            hasSyncedState = torchController.hasSyncedState,
            isTorchOn = torchController.isTorchOn,
            currentState = tile.state
        )
        val effectiveOn = tile.state == Tile.STATE_ACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (effectiveOn && torchController.supportsBrightness) {
                getString(R.string.percent_format, Prefs.getBrightnessPercent(this))
            } else {
                null
            }
        }
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_torch)
        tile.updateTile()
    }
}

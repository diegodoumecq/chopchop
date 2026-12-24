package com.chopchop.app.service

import android.service.quicksettings.Tile
import org.junit.Assert.assertEquals
import org.junit.Test

class TorchTileServiceTest {

    @Test
    fun resolveTileStatePreservesUnsyncedStateAndSyncsAuthoritativeHardwareState() {
        assertEquals(
            Tile.STATE_UNAVAILABLE,
            TorchTileService.resolveTileState(hasTorch = false, hasSyncedState = true, isTorchOn = true, currentState = Tile.STATE_ACTIVE)
        )
        assertEquals(
            Tile.STATE_ACTIVE,
            TorchTileService.resolveTileState(hasTorch = true, hasSyncedState = true, isTorchOn = true, currentState = Tile.STATE_INACTIVE)
        )
        assertEquals(
            Tile.STATE_INACTIVE,
            TorchTileService.resolveTileState(hasTorch = true, hasSyncedState = true, isTorchOn = false, currentState = Tile.STATE_ACTIVE)
        )
        // Before TorchCallback syncs, preserve existing ACTIVE state so onClick fallback stays accurate
        assertEquals(
            Tile.STATE_ACTIVE,
            TorchTileService.resolveTileState(hasTorch = true, hasSyncedState = false, isTorchOn = false, currentState = Tile.STATE_ACTIVE)
        )
        assertEquals(
            Tile.STATE_INACTIVE,
            TorchTileService.resolveTileState(hasTorch = true, hasSyncedState = false, isTorchOn = false, currentState = Tile.STATE_INACTIVE)
        )
        assertEquals(
            Tile.STATE_INACTIVE,
            TorchTileService.resolveTileState(hasTorch = true, hasSyncedState = false, isTorchOn = false, currentState = Tile.STATE_UNAVAILABLE)
        )
    }
}

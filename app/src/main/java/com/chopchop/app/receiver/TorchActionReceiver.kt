package com.chopchop.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.chopchop.app.torch.TorchController
import com.chopchop.app.util.HapticHelper

class TorchActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_AUTO_SHUTOFF = "com.chopchop.app.action.AUTO_SHUTOFF_TORCH"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_AUTO_SHUTOFF) return
        val controller = TorchController.getInstance(context)
        val wasKnownOn = controller.hasSyncedState && controller.isTorchOn
        val shouldAttemptOff = !controller.hasSyncedState || controller.isTorchOn
        if (shouldAttemptOff && controller.setTorch(false) && wasKnownOn) {
            HapticHelper.vibrateToggle(context, false)
        }
    }
}

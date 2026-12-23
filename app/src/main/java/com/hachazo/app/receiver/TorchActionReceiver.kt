package com.hachazo.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hachazo.app.torch.TorchController
import com.hachazo.app.util.HapticHelper
import com.hachazo.app.util.TorchNotification

class TorchActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TURN_OFF = "com.hachazo.app.action.TURN_OFF_TORCH"
        const val ACTION_AUTO_SHUTOFF = "com.hachazo.app.action.AUTO_SHUTOFF_TORCH"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TURN_OFF -> {
                val controller = TorchController.getInstance(context)
                if (controller.setTorch(false)) {
                    HapticHelper.vibrateToggle(context, false)
                    TorchNotification.sync(context, false)
                } else if (controller.hasSyncedState && !controller.isTorchOn) {
                    TorchNotification.sync(context, false)
                }
            }
            ACTION_AUTO_SHUTOFF -> {
                val controller = TorchController.getInstance(context)
                val wasKnownOn = controller.hasSyncedState && controller.isTorchOn
                val shouldAttemptOff = !controller.hasSyncedState || controller.isTorchOn
                if (shouldAttemptOff) {
                    if (controller.setTorch(false)) {
                        if (wasKnownOn) {
                            HapticHelper.vibrateToggle(context, false)
                        }
                        TorchNotification.sync(context, false)
                    }
                } else {
                    TorchNotification.sync(context, false)
                }
            }
        }
    }
}

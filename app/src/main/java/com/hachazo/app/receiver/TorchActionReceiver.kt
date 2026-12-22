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
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TURN_OFF) {
            val controller = TorchController(context)
            if (controller.setTorch(false)) {
                HapticHelper.vibrateToggle(context, false)
            }
            TorchNotification.sync(context, false)
        }
    }
}

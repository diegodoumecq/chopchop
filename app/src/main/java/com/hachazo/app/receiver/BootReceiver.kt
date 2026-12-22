package com.hachazo.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.hachazo.app.data.Prefs
import com.hachazo.app.service.ChopListenerService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (Prefs.isServiceEnabled(context) && Prefs.isStartOnBoot(context)) {
                try {
                    ChopListenerService.start(context)
                } catch (_: Exception) {
                    // Android 15+ may restrict starting specialUse FGS directly from BOOT_COMPLETED.
                }
            }
        }
    }
}

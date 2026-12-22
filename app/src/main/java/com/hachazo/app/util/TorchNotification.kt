package com.hachazo.app.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.hachazo.app.MainActivity
import com.hachazo.app.R
import com.hachazo.app.receiver.TorchActionReceiver

object TorchNotification {

    const val TORCH_CHANNEL_ID = "hachazo_torch_active"
    private const val NOTIFICATION_ID = 1002

    fun sync(context: Context, isTorchOn: Boolean) {
        val appContext = context.applicationContext
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!isTorchOn) {
            nm.cancel(NOTIFICATION_ID)
            return
        }

        ensureChannel(appContext, nm)

        val openIntent = PendingIntent.getActivity(
            appContext,
            10,
            Intent(appContext, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val turnOffIntent = PendingIntent.getBroadcast(
            appContext,
            11,
            Intent(appContext, TorchActionReceiver::class.java)
                .setAction(TorchActionReceiver.ACTION_TURN_OFF),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(appContext, TORCH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_torch)
            .setContentTitle(appContext.getString(R.string.notif_torch_title))
            .setContentText(appContext.getString(R.string.notif_torch_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openIntent)
            .addAction(0, appContext.getString(R.string.notif_torch_action_turn_off), turnOffIntent)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel(context: Context, nm: NotificationManager) {
        val channel = NotificationChannel(
            TORCH_CHANNEL_ID,
            context.getString(R.string.notif_torch_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_torch_channel_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }
}

package io.github.cng605568art.dgrloader

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object Notifications {
    const val CHANNEL_SESSION = "dgr_session"
    const val CHANNEL_INSTALL = "dgr_install"
    const val ID_SESSION = 1001
    const val ID_INSTALL = 1002

    fun createChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SESSION, "Game session", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while the compatibility runtime is running"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_INSTALL, "Runtime download", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress of the Box64 + Wine runtime download"
            },
        )
    }

    fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

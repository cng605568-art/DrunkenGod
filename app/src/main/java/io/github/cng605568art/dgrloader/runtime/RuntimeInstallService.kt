package io.github.cng605568art.dgrloader.runtime

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.cng605568art.dgrloader.Notifications
import io.github.cng605568art.dgrloader.R
import io.github.cng605568art.dgrloader.appContainer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Foreground service so a large runtime download survives the app going to the background. */
class RuntimeInstallService : LifecycleService() {

    private var job: Job? = null
    private var lastNotify = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_CANCEL -> {
                job?.cancel()
                if (job == null) stopSelf()
            }
            ACTION_INSTALL -> startInstall(
                url = intent.getStringExtra(EXTRA_URL).orEmpty(),
                sha256 = intent.getStringExtra(EXTRA_SHA256),
            )
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startInstall(url: String, sha256: String?) {
        if (job?.isActive == true) return
        startForeground(Notifications.ID_INSTALL, buildNotification("Preparing download…", null))
        val bridge = appContainer.runtimeBridge
        job = lifecycleScope.launch {
            val progress = launch {
                bridge.installState.collect { state -> updateNotification(state) }
            }
            try {
                bridge.installRuntime(url, sha256)
            } finally {
                progress.cancel()
                ServiceCompat.stopForeground(this@RuntimeInstallService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                job = null
                stopSelf()
            }
        }
    }

    private fun updateNotification(state: InstallState) {
        val now = SystemClock.uptimeMillis()
        if (now - lastNotify < 500 && state is InstallState.Downloading) return
        lastNotify = now
        val (text, fraction) = when (state) {
            is InstallState.Downloading -> {
                val total = if (state.totalBytes > 0) " / ${formatMb(state.totalBytes)}" else ""
                "Downloading ${formatMb(state.downloadedBytes)}$total" to state.fraction
            }
            InstallState.Verifying -> "Verifying SHA-256…" to null
            is InstallState.Extracting -> "Extracting runtime…" to state.fraction
            is InstallState.Installed -> "Runtime installed" to 1f
            is InstallState.Failed -> "Failed: ${state.message}" to null
            InstallState.NotInstalled -> "Cancelled" to null
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(Notifications.ID_INSTALL, buildNotification(text, fraction))
    }

    private fun buildNotification(text: String, fraction: Float?): Notification {
        val cancel = PendingIntent.getService(
            this,
            1,
            Intent(this, RuntimeInstallService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, Notifications.CHANNEL_INSTALL)
            .setSmallIcon(R.drawable.ic_stat_dgr)
            .setContentTitle("Box64 + Wine runtime")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(Notifications.openAppIntent(this))
            .setProgress(100, ((fraction ?: 0f) * 100).toInt(), fraction == null)
            .addAction(0, "Cancel", cancel)
            .build()
    }

    private fun formatMb(bytes: Long): String = "%.1f MB".format(bytes / 1_048_576.0)

    companion object {
        private const val ACTION_INSTALL = "io.github.cng605568art.dgrloader.action.INSTALL_RUNTIME"
        private const val ACTION_CANCEL = "io.github.cng605568art.dgrloader.action.CANCEL_INSTALL"
        private const val EXTRA_URL = "url"
        private const val EXTRA_SHA256 = "sha256"

        fun start(context: Context, url: String, sha256: String?) {
            val intent = Intent(context, RuntimeInstallService::class.java)
                .setAction(ACTION_INSTALL)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_SHA256, sha256)
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            context.startService(Intent(context, RuntimeInstallService::class.java).setAction(ACTION_CANCEL))
        }
    }
}

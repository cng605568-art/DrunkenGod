package io.github.cng605568art.dgrloader.runtime

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.cng605568art.dgrloader.Notifications
import io.github.cng605568art.dgrloader.R
import io.github.cng605568art.dgrloader.appContainer
import io.github.cng605568art.dgrloader.input.ForwardingInputSink
import io.github.cng605568art.dgrloader.input.NoOpInputSink
import io.github.cng605568art.dgrloader.input.X11InputInjector
import io.github.cng605568art.dgrloader.overlay.HudOverlayController
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

/**
 * Foreground service that owns one embedded game session: the runtime processes, the X11 input
 * connection, the touch HUD overlay and the controller bridge. Stopping the service (or the
 * notification's Stop action) terminates every process the session started.
 */
class GameSessionService : LifecycleService() {

    private val container by lazy { appContainer }
    private var sessionJob: Job? = null
    private var controllerJob: Job? = null
    private var overlay: HudOverlayController? = null
    private var injector: X11InputInjector? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                if (sessionJob?.isActive == true) {
                    lifecycleScope.launch { container.runtimeBridge.stopEmbeddedSession() }
                } else {
                    stopSelf()
                }
            }
            else -> startSession()
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        if (sessionJob?.isActive == true) return
        startForeground(Notifications.ID_SESSION, buildNotification("Preparing runtime…", running = false))
        acquireWakeLock()
        val bridge = container.runtimeBridge
        sessionJob = lifecycleScope.launch {
            val stateWatcher = launch {
                bridge.sessionState.collect { state -> updateNotification(state) }
            }
            try {
                val settings = container.settings.current()
                val report = settings.gameTreeUri?.let { container.validator.validate(it) }
                val gpu = container.gpuProbe.probe()
                bridge.runEmbeddedSession(LaunchRequest(settings, report?.game, gpu), hooks)
            } finally {
                stateWatcher.cancel()
                teardownInput()
                releaseWakeLock()
                ServiceCompat.stopForeground(this@GameSessionService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                sessionJob = null
                stopSelf()
            }
        }
    }

    private val hooks = object : SessionHooks {
        override fun onDisplayReady(displayIntent: Intent) {
            lifecycleScope.launch {
                runCatching { startActivity(displayIntent) }
                container.runtimeBridge.requestDisplay(displayIntent)
            }
        }

        override fun onGameStarted(x11Socket: File?) {
            lifecycleScope.launch { attachInput(x11Socket) }
        }
    }

    private suspend fun attachInput(x11Socket: File?) {
        val bridge = container.runtimeBridge
        if (x11Socket != null) {
            val candidate = X11InputInjector(x11Socket)
            if (candidate.connect(timeoutMs = 20_000)) {
                injector = candidate
                bridge.setInputSink(candidate)
            } else {
                candidate.close()
            }
        }
        val settings = container.settings.current()
        if (!settings.hudEnabled || !Settings.canDrawOverlays(this)) return
        val controller = HudOverlayController(
            context = this,
            scope = lifecycleScope,
            sink = ForwardingInputSink { bridge.inputSink.value ?: NoOpInputSink },
            layoutFlow = container.settings.settings.map { it.hudLayout }.distinctUntilChanged(),
        )
        overlay = controller
        controllerJob = lifecycleScope.launch {
            combine(
                container.controllerMonitor.controllers,
                container.settings.settings.map { it.hudAutoHide }.distinctUntilChanged(),
            ) { controllers, autoHide -> controllers.isNotEmpty() to autoHide }
                .collect { (connected, autoHide) -> controller.applyControllerState(connected, autoHide) }
        }
    }

    private fun teardownInput() {
        controllerJob?.cancel()
        controllerJob = null
        overlay?.dismiss()
        overlay = null
        container.runtimeBridge.setInputSink(null)
        injector?.close()
        injector = null
    }

    private fun updateNotification(state: SessionState) {
        val text = when (state) {
            SessionState.Idle -> "Idle"
            is SessionState.Preparing -> state.step
            is SessionState.Running -> if (state.inputConnected) "Game running · touch controls connected" else "Game running"
            is SessionState.Exited -> "Game exited (code ${state.exitCode})"
            is SessionState.Failed -> "Failed: ${state.message}"
        }
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(Notifications.ID_SESSION, buildNotification(text, running = state is SessionState.Running))
    }

    private fun buildNotification(text: String, running: Boolean): Notification {
        val stop = PendingIntent.getService(
            this,
            2,
            Intent(this, GameSessionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, Notifications.CHANNEL_SESSION)
            .setSmallIcon(R.drawable.ic_stat_dgr)
            .setContentTitle("DGR Mobile Loader")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(Notifications.openAppIntent(this))
            .addAction(0, "Stop", stop)
        if (running && TermuxX11Display.isInstalled(this)) {
            val display = PendingIntent.getActivity(
                this,
                3,
                TermuxX11Display.displayIntent(),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Show game", display)
        }
        return builder.build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dgr:session").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        teardownInput()
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "io.github.cng605568art.dgrloader.action.START_SESSION"
        private const val ACTION_STOP = "io.github.cng605568art.dgrloader.action.STOP_SESSION"

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, GameSessionService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, GameSessionService::class.java).setAction(ACTION_STOP))
        }
    }
}

package com.micbridge.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch

/**
 * Foreground service that owns the microphone while streaming,
 * so it keeps working with the screen off or another app on top.
 */
class StreamService : Service() {
    private var engine: StreamEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val wifiLocks = mutableListOf<WifiManager.WifiLock>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Lang.refresh(this) // the notification speaks the app's language even if the app was never opened
        when (intent?.action) {
            ACTION_STOP -> stopStreaming()
            // A tap on a stale notification after the app was killed: nothing to mute, just go away.
            ACTION_TOGGLE_MUTE -> if (engine != null) AppState.toggleMute() else stopSelf()
            ACTION_CALL_OVER -> if (engine != null) AppState.callOver.value = true else stopSelf()
            else -> startStreaming()
        }
        return START_NOT_STICKY
    }

    private fun startStreaming() {
        if (engine != null) return
        createChannel()
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(AppState.link.value, AppState.muted.value),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } catch (e: Exception) {
            // e.g. microphone permission revoked while starting
            stopSelf()
            return
        }
        acquireLocks()
        engine = StreamEngine(applicationContext).also { it.start() }
        MicTileService.refresh(this)

        val settings = AppSettings(applicationContext)
        var lastStatus = LinkStatus.CONNECTING
        var lostPc = false
        observeJob = scope.launch {
            // the language is read as Compose state: a change rewrites the notification in the new language
            combine(AppState.link, AppState.muted, snapshotFlow { Lang.current }) { link, muted, _ -> Triple(link, muted, Lang.current) }
                .distinctUntilChanged { a, b ->
                    a.third == b.third &&
                        a.first.status == b.first.status &&
                        a.first.pcName == b.first.pcName &&
                        a.first.viaUsb == b.first.viaUsb &&
                        a.first.inCall == b.first.inCall &&
                        a.second == b.second
                }
                .collect { (link, muted, _) ->
                    if (engine == null) return@collect
                    notificationManager().notify(NOTIFICATION_ID, buildNotification(link, muted))
                    // You may be talking with the phone in a pocket: feel it when the PC is gone, and when it is back.
                    if (lastStatus == LinkStatus.CONNECTED && link.status == LinkStatus.CONNECTING) {
                        lostPc = true
                        if (settings.warnWhenPcLost) buzz(longArrayOf(0, 140, 110, 140))
                    } else if (lostPc && link.status == LinkStatus.CONNECTED) {
                        lostPc = false
                        if (settings.warnWhenPcLost) buzz(longArrayOf(0, 60))
                    }
                    lastStatus = link.status
                }
        }
    }

    private fun stopStreaming() {
        observeJob?.cancel()
        observeJob = null
        engine?.stop()
        engine = null
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        MicTileService.refresh(this)
        stopSelf()
    }

    override fun onDestroy() {
        engine?.stop()
        engine = null
        releaseLocks()
        scope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- locks

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MicBridge:stream").apply {
            setReferenceCounted(false)
            acquire()
        }
        // Keeps Wi‑Fi out of power-save mode, which otherwise adds 100+ ms spikes.
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        for (mode in intArrayOf(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, WifiManager.WIFI_MODE_FULL_HIGH_PERF)) {
            try {
                val lock = wm.createWifiLock(mode, "MicBridge:wifi$mode")
                lock.setReferenceCounted(false)
                lock.acquire()
                wifiLocks.add(lock)
            } catch (e: Exception) {
                // not available on this device
            }
        }
    }

    private fun releaseLocks() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (e: Exception) {
            // ignore
        }
        wakeLock = null
        for (lock in wifiLocks) {
            try {
                if (lock.isHeld) lock.release()
            } catch (e: Exception) {
                // ignore
            }
        }
        wifiLocks.clear()
    }

    // ---------------------------------------------------------------- notification

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, tr("Трансляція мікрофона"), NotificationManager.IMPORTANCE_LOW).apply {
            description = tr("Показується, поки телефон працює як мікрофон")
            setShowBadge(false)
        }
        notificationManager().createNotificationChannel(channel)
    }

    private fun notificationManager() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun buzz(pattern: LongArray) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } catch (e: Exception) {
            // no vibration: the notification still tells
        }
    }

    private fun buildNotification(link: LinkState, muted: Boolean): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flags,
        )
        val mute = PendingIntent.getService(
            this, 1, Intent(this, StreamService::class.java).setAction(ACTION_TOGGLE_MUTE), flags,
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, StreamService::class.java).setAction(ACTION_STOP), flags,
        )
        val callOver = PendingIntent.getService(
            this, 3, Intent(this, StreamService::class.java).setAction(ACTION_CALL_OVER), flags,
        )

        val title = when {
            link.inCall -> tr("Дзвінок — мікрофон на паузі")
            muted -> tr("Мікрофон вимкнено")
            link.status == LinkStatus.CONNECTED -> tr("Транслюю на {0}", link.pcName ?: tr("ПК"))
            else -> tr("Підключаюся до ПК…")
        }
        val text = when {
            link.inCall -> if (AppSettings(this).resumeAfterCall) tr("Після дзвінка звук повернеться сам") else tr("Після дзвінка мікрофон чекатиме, доки його увімкнуть")
            link.status == LinkStatus.CONNECTED -> if (link.viaUsb) tr("Через USB") else tr("Через Wi‑Fi")
            else -> link.hint ?: tr("Шукаю MicBridge на комп'ютері")
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                // during a call: one tap if the phone has not noticed that the call is over
                if (link.inCall) addAction(0, tr("Дзвінок закінчився"), callOver)
                else addAction(0, if (muted) tr("Увімкнути звук") else tr("Вимкнути звук"), mute)
            }
            .addAction(0, tr("Зупинити"), stop)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "stream"
        private const val NOTIFICATION_ID = 1
        const val ACTION_START = "com.micbridge.app.START"
        const val ACTION_STOP = "com.micbridge.app.STOP"
        const val ACTION_TOGGLE_MUTE = "com.micbridge.app.TOGGLE_MUTE"
        const val ACTION_CALL_OVER = "com.micbridge.app.CALL_OVER"

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, StreamService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, StreamService::class.java).setAction(ACTION_STOP))
        }
    }
}

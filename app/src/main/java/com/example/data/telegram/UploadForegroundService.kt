package com.example.data.telegram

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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.TeleVaultApplication
import com.example.util.Formatters
import com.example.util.NetworkUtils
import com.example.util.VaultLogger
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Hardened dataSync foreground service that keeps background uploads alive using
 * partial WakeLock + WifiLock, handles Android 15+ onTimeout cleanly, throttles
 * progress updates via NotificationManager.notify() (avoiding repeated
 * startForegroundService() calls that Android 12+ blocks in background), and exposes
 * Pause/Resume + Cancel actions directly in the notification shade.
 */
class UploadForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels(this)
        acquireLocks()
        isServiceRunning.set(true)
        VaultLogger.log(TAG, "Foreground upload service started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? TeleVaultApplication
        when (intent?.action) {
            ACTION_STOP -> {
                VaultLogger.log(TAG, "Stopping foreground upload service")
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                VaultLogger.log(TAG, "Pause requested from notification")
                app?.uploadQueueManager?.pauseAll()
                return START_STICKY
            }
            ACTION_RESUME -> {
                VaultLogger.log(TAG, "Resume requested from notification")
                app?.uploadQueueManager?.resumeAll()
                return START_STICKY
            }
            ACTION_CANCEL_ALL -> {
                VaultLogger.log(TAG, "Cancel all requested from notification")
                app?.uploadQueueManager?.cancelAll()
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            else -> {
                val state = lastState
                val notification = buildUploadNotification(this, state)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(
                            UPLOAD_NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                        )
                    } else {
                        startForeground(UPLOAD_NOTIFICATION_ID, notification)
                    }
                }.onFailure { err ->
                    VaultLogger.log(TAG, "startForeground failed", err)
                }
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        VaultLogger.log(TAG, "Android dataSync timeout reached (fgsType=$fgsType) — releasing gracefully")
        val app = application as? TeleVaultApplication
        app?.uploadQueueManager?.pauseAll()
        showSummaryNotification(
            context = this,
            title = "Uploads paused (Android time limit)",
            text = "Open TeleVault to resume your remaining files.",
            isError = true
        )
        stopSelfCleanly()
    }

    override fun onDestroy() {
        isServiceRunning.set(false)
        releaseLocks()
        VaultLogger.log(TAG, "Foreground upload service destroyed")
        super.onDestroy()
    }

    private fun stopSelfCleanly() {
        isServiceRunning.set(false)
        releaseLocks()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun acquireLocks() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TeleVault:UploadWakeLock").apply {
                    setReferenceCounted(false)
                    acquire(4L * 60L * 60L * 1000L) // 4h max safety cap
                }
            }
        }.onFailure { VaultLogger.log(TAG, "WakeLock acquire failed", it) }

        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null && wifiLock == null) {
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "TeleVault:UploadWifiLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }.onFailure { VaultLogger.log(TAG, "WifiLock acquire failed", it) }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
    }

    data class UploadNotifState(
        val activeCount: Int = 1,
        val fileName: String = "Uploading…",
        val progressPct: Int = 0,
        val bytesUploaded: Long = 0L,
        val totalBytes: Long = 0L,
        val speedBytesPerSec: Long = 0L,
        val etaSeconds: Long = -1L,
        val isPaused: Boolean = false,
        val waitingForWifi: Boolean = false,
        val isStaging: Boolean = false
    )

    companion object {
        private const val TAG = "UploadFGS"
        const val UPLOAD_CHANNEL_ID = "televault_uploads"
        const val SUMMARY_CHANNEL_ID = "televault_upload_summary"
        const val DOWNLOAD_CHANNEL_ID = "televault_downloads"

        private const val UPLOAD_NOTIFICATION_ID = 4102
        private const val SUMMARY_NOTIFICATION_ID = 4103
        private const val DOWNLOAD_NOTIFICATION_ID = 4104

        private const val ACTION_START = "com.example.action.UPLOAD_START"
        private const val ACTION_STOP = "com.example.action.UPLOAD_STOP"
        private const val ACTION_PAUSE = "com.example.action.UPLOAD_PAUSE"
        private const val ACTION_RESUME = "com.example.action.UPLOAD_RESUME"
        private const val ACTION_CANCEL_ALL = "com.example.action.UPLOAD_CANCEL_ALL"

        private val isServiceRunning = AtomicBoolean(false)
        private val lastNotifyMs = AtomicLong(0L)

        @Volatile
        private var lastState: UploadNotifState = UploadNotifState()

        fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java) ?: return
                manager.createNotificationChannel(
                    NotificationChannel(
                        UPLOAD_CHANNEL_ID,
                        "Active Uploads",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Live progress while uploading files to Telegram."
                        setShowBadge(false)
                    }
                )
                manager.createNotificationChannel(
                    NotificationChannel(
                        SUMMARY_CHANNEL_ID,
                        "Upload Status",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Alerts when uploads finish or fail."
                        setShowBadge(true)
                    }
                )
                manager.createNotificationChannel(
                    NotificationChannel(
                        DOWNLOAD_CHANNEL_ID,
                        "Downloads",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Live progress while downloading files from Telegram."
                        setShowBadge(false)
                    }
                )
            }
        }

        private fun buildUploadNotification(context: Context, state: UploadNotifState): Notification {
            createChannels(context)
            val openIntent = PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val toggleIntent = PendingIntent.getService(
                context,
                if (state.isPaused) 11 else 12,
                Intent(context, UploadForegroundService::class.java).apply {
                    action = if (state.isPaused) ACTION_RESUME else ACTION_PAUSE
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cancelIntent = PendingIntent.getService(
                context,
                13,
                Intent(context, UploadForegroundService::class.java).apply {
                    action = ACTION_CANCEL_ALL
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = when {
                state.waitingForWifi -> "Waiting for Wi-Fi (${state.activeCount} queued)"
                state.isPaused -> "Uploads paused (${state.activeCount} queued)"
                state.activeCount <= 1 -> "Uploading to TeleVault • ${state.progressPct}%"
                else -> "Uploading ${state.activeCount} items • ${state.progressPct}%"
            }

            val details = buildList {
                if (state.totalBytes > 0L && !state.isStaging && !state.waitingForWifi) {
                    add("${Formatters.formatBytes(state.bytesUploaded)} / ${Formatters.formatBytes(state.totalBytes)}")
                }
                val speed = NetworkUtils.formatSpeed(state.speedBytesPerSec)
                if (speed.isNotBlank() && !state.isPaused && !state.waitingForWifi) add(speed)
                val eta = NetworkUtils.formatEta(state.etaSeconds)
                if (eta.isNotBlank() && !state.isPaused && !state.waitingForWifi) add(eta)
            }.joinToString(" • ")

            val bodyText = when {
                state.isStaging -> "Preparing ${state.fileName}…"
                details.isNotBlank() -> "${state.fileName}\n$details"
                else -> state.fileName
            }

            val indeterminate = state.isStaging || (state.progressPct == 0 && !state.isPaused && !state.waitingForWifi)

            return NotificationCompat.Builder(context, UPLOAD_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_upload)
                .setContentTitle(title)
                .setContentText(if (details.isNotBlank()) "$details • ${state.fileName}" else bodyText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
                .setProgress(100, state.progressPct.coerceIn(0, 100), indeterminate)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(openIntent)
                .addAction(
                    0,
                    if (state.isPaused) "Resume" else "Pause",
                    toggleIntent
                )
                .addAction(0, "Cancel", cancelIntent)
                .build()
        }

        fun updateProgress(context: Context, state: UploadNotifState, force: Boolean = false) {
            lastState = state
            val now = System.currentTimeMillis()
            if (!isServiceRunning.get()) {
                lastNotifyMs.set(now)
                runCatching {
                    val intent = Intent(context, UploadForegroundService::class.java).apply {
                        action = ACTION_START
                    }
                    ContextCompat.startForegroundService(context, intent)
                }.onFailure { err ->
                    // Fallback: still post/update notification directly so user sees progress
                    VaultLogger.log(TAG, "startForegroundService blocked; posting notification directly", err)
                    postNotificationDirect(context, UPLOAD_NOTIFICATION_ID, buildUploadNotification(context, state))
                }
                return
            }
            if (!force && now - lastNotifyMs.get() < 450L) return
            lastNotifyMs.set(now)
            postNotificationDirect(context, UPLOAD_NOTIFICATION_ID, buildUploadNotification(context, state))
        }

        fun stop(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(UPLOAD_NOTIFICATION_ID)
            if (!isServiceRunning.get()) return
            runCatching {
                val intent = Intent(context, UploadForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }.onFailure { err ->
                VaultLogger.log(TAG, "Failed to deliver stop intent", err)
            }
        }

        fun showSummaryNotification(
            context: Context,
            title: String,
            text: String,
            isError: Boolean = false
        ) {
            createChannels(context)
            val openIntent = PendingIntent.getActivity(
                context,
                20,
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, SUMMARY_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_upload)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setPriority(if (isError) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openIntent)
                .build()
            postNotificationDirect(context, SUMMARY_NOTIFICATION_ID, notification)
        }

        fun updateDownloadNotification(
            context: Context,
            fileName: String,
            bytesDownloaded: Long,
            totalBytes: Long,
            isCompleted: Boolean
        ) {
            createChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val pct = if (totalBytes > 0L) ((bytesDownloaded * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
            val openIntent = PendingIntent.getActivity(
                context,
                30,
                Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = NotificationCompat.Builder(context, if (isCompleted) SUMMARY_CHANNEL_ID else DOWNLOAD_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle(if (isCompleted) "Download complete" else "Downloading • $pct%")
                .setContentText(
                    if (isCompleted) fileName
                    else "$fileName • ${Formatters.formatBytes(bytesDownloaded)} / ${Formatters.formatBytes(totalBytes)}"
                )
                .setOnlyAlertOnce(true)
                .setContentIntent(openIntent)
            if (isCompleted) {
                builder.setAutoCancel(true).setOngoing(false)
            } else {
                builder.setProgress(100, pct, pct == 0).setOngoing(true).setSilent(true)
            }
            runCatching { nm.notify(DOWNLOAD_NOTIFICATION_ID, builder.build()) }
        }

        private fun postNotificationDirect(context: Context, id: Int, notification: Notification) {
            runCatching {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(id, notification)
            }.onFailure { err ->
                VaultLogger.log(TAG, "notify($id) failed", err)
            }
        }
    }
}

package com.example.data.telegram

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Lightweight dataSync foreground service that keeps background uploads alive
 * and displays live upload progress in the Android notification shade.
 */
class UploadForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 1) ?: 1
                val fileName = intent?.getStringExtra(EXTRA_FILE_NAME).orEmpty().ifBlank { "Uploading files…" }
                val progressPct = intent?.getIntExtra(EXTRA_PROGRESS_PCT, 0)?.coerceIn(0, 100) ?: 0
                val notification = buildNotification(activeCount, fileName, progressPct)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(activeCount: Int, fileName: String, progressPct: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (activeCount <= 1) "Uploading to TeleVault" else "Uploading $activeCount items to TeleVault"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText("$fileName • $progressPct%")
            .setProgress(100, progressPct, progressPct == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TeleVault Uploads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress while uploading photos, videos, and files to Telegram."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "televault_uploads"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_UPDATE = "com.example.action.UPLOAD_UPDATE"
        private const val ACTION_STOP = "com.example.action.UPLOAD_STOP"
        private const val EXTRA_ACTIVE_COUNT = "active_count"
        private const val EXTRA_FILE_NAME = "file_name"
        private const val EXTRA_PROGRESS_PCT = "progress_pct"

        fun updateProgress(context: Context, activeCount: Int, fileName: String, progressPct: Int) {
            runCatching {
                val intent = Intent(context, UploadForegroundService::class.java).apply {
                    action = ACTION_UPDATE
                    putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                    putExtra(EXTRA_FILE_NAME, fileName)
                    putExtra(EXTRA_PROGRESS_PCT, progressPct)
                }
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context, UploadForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            }
        }
    }
}

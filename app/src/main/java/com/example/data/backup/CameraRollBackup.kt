package com.example.data.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.example.TeleVaultApplication
import com.example.data.local.TeleVaultDatabase
import com.example.data.model.VaultBackupStats
import com.example.data.telegram.TdLibManager
import com.example.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Scans device MediaStore camera-roll photos & videos, checks which ones are already
 * in TeleVault's Room database, and schedules automatic background backups via JobScheduler.
 */
object CameraRollBackupManager {
    private const val JOB_ID = 4401

    suspend fun scanDeviceMedia(
        context: Context,
        database: TeleVaultDatabase
    ): VaultBackupStats = withContext(Dispatchers.IO) {
        val backedUp = mutableListOf<Uri>()
        val pending = mutableListOf<Uri>()

        scanCollection(
            context = context,
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            database = database,
            backedUp = backedUp,
            pending = pending
        )
        scanCollection(
            context = context,
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            database = database,
            backedUp = backedUp,
            pending = pending
        )

        VaultBackupStats(
            deviceTotalCount = backedUp.size + pending.size,
            alreadyBackedUpCount = backedUp.size,
            pendingCount = pending.size,
            backedUpUris = backedUp,
            pendingUris = pending
        )
    }

    private suspend fun scanCollection(
        context: Context,
        collection: Uri,
        database: TeleVaultDatabase,
        backedUp: MutableList<Uri>,
        pending: MutableList<Uri>
    ) {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE
        )
        val sort = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        runCatching {
            context.contentResolver.query(collection, projection, null, null, sort)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                var checked = 0
                while (cursor.moveToNext() && checked < 500) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: continue
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    val uri = ContentUris.withAppendedId(collection, id)
                    val match = database.mediaItemDao().findAnyBackupMatch(name, size)
                    if (match != null) backedUp += uri else pending += uri
                    checked++
                }
            }
        }
    }

    fun schedulePeriodicBackup(
        context: Context,
        enabled: Boolean,
        wifiOnly: Boolean,
        chargingOnly: Boolean
    ) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (!enabled) {
            scheduler.cancel(JOB_ID)
            return
        }
        val component = ComponentName(context, CameraRollBackupJobService::class.java)
        val builder = JobInfo.Builder(JOB_ID, component)
            .setPeriodic(6L * 60L * 60L * 1000L) // every 6 hours
            .setRequiredNetworkType(if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
            .setRequiresCharging(chargingOnly)
            .setPersisted(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setRequiresBatteryNotLow(true)
        }
        runCatching { scheduler.schedule(builder.build()) }
    }
}

class CameraRollBackupJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? TeleVaultApplication ?: return false
        if (!app.credentialStore.autoBackupEnabled.value) return false
        if (app.credentialStore.autoBackupWifiOnly.value && !NetworkUtils.isOnUnmeteredWifi(this)) {
            return false
        }
        val vaultId = app.tdLibManager.photosVaultChatId.value
        if (vaultId == 0L) return false

        serviceScope.launch {
            runCatching {
                val stats = CameraRollBackupManager.scanDeviceMedia(this@CameraRollBackupJobService, app.database)
                val toUpload = stats.pendingUris.take(25)
                if (toUpload.isNotEmpty()) {
                    app.uploadQueueManager.enqueueUris(
                        uris = toUpload,
                        targetChatId = vaultId,
                        targetFolderName = TdLibManager.PHOTOS_VAULT_TITLE,
                        forceDocument = false
                    )
                }
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true
}

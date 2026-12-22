package com.example

import android.app.Application
import com.example.data.local.SecureCredentialStore
import com.example.data.local.TeleVaultDatabase
import com.example.data.telegram.TdLibManager
import com.example.data.telegram.UploadQueueManager

class TeleVaultApplication : Application() {

    lateinit var credentialStore: SecureCredentialStore
        private set
    lateinit var database: TeleVaultDatabase
        private set
    lateinit var tdLibManager: TdLibManager
        private set
    lateinit var uploadQueueManager: UploadQueueManager
        private set

    override fun onCreate() {
        super.onCreate()
        credentialStore = SecureCredentialStore(this)
        database = TeleVaultDatabase.getInstance(this)
        tdLibManager = TdLibManager(this, credentialStore, database)
        uploadQueueManager = UploadQueueManager(this, tdLibManager, credentialStore, database)
    }
}

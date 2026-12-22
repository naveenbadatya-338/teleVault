package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.DriveFolderEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.SecureCredentialStore
import com.example.data.local.TeleVaultDatabase
import com.example.data.model.DownloadProgressState
import com.example.data.model.TelegramUserProfile
import com.example.data.model.UploadTask
import com.example.data.telegram.TdLibManager
import com.example.data.telegram.UploadQueueManager
import com.example.util.Formatters
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PhotoDateGroup(
    val label: String,
    val items: List<MediaItemEntity>
)

@OptIn(ExperimentalCoroutinesApi::class)
class VaultViewModel(
    private val tdLibManager: TdLibManager,
    private val uploadQueueManager: UploadQueueManager,
    private val database: TeleVaultDatabase,
    private val credentialStore: SecureCredentialStore
) : ViewModel() {

    val currentUser: StateFlow<TelegramUserProfile?> = tdLibManager.currentUser
    val isSyncing: StateFlow<Boolean> = tdLibManager.isSyncing
    val uploadTasks: StateFlow<List<UploadTask>> = uploadQueueManager.tasks
    val downloadStates: StateFlow<Map<Int, DownloadProgressState>> = tdLibManager.downloadStates
    val uploadAsOriginalDocument: StateFlow<Boolean> = credentialStore.uploadAsOriginalDocument
    val photosVaultChatId: StateFlow<Long> = tdLibManager.photosVaultChatId

    private val _selectedFolder = MutableStateFlow<DriveFolderEntity?>(null)
    val selectedFolder: StateFlow<DriveFolderEntity?> = _selectedFolder.asStateFlow()

    private val _photoSearchQuery = MutableStateFlow("")
    val photoSearchQuery: StateFlow<String> = _photoSearchQuery.asStateFlow()

    private val _driveSearchQuery = MutableStateFlow("")
    val driveSearchQuery: StateFlow<String> = _driveSearchQuery.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val totalPhotoCount: StateFlow<Int> = database.mediaItemDao().observeTotalMediaCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalFolderCount: StateFlow<Int> = database.driveFolderDao().observeFolderCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val allPhotoItems: StateFlow<List<MediaItemEntity>> = tdLibManager.photosVaultChatId
        .flatMapLatest { chatId ->
            if (chatId == 0L) flowOf(emptyList())
            else database.mediaItemDao().observeGalleryItems(chatId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredPhotoGroups: StateFlow<List<PhotoDateGroup>> = combine(
        allPhotoItems,
        _photoSearchQuery
    ) { items, query ->
        val filtered = if (query.isBlank()) items else {
            items.filter { it.displayName.contains(query, ignoreCase = true) }
        }
        val grouped = LinkedHashMap<String, MutableList<MediaItemEntity>>()
        for (item in filtered) {
            val header = Formatters.formatDateHeader(item.dateAddedEpochSec)
            grouped.getOrPut(header) { mutableListOf() }.add(item)
        }
        grouped.map { (label, list) -> PhotoDateGroup(label = label, items = list) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val driveFolders: StateFlow<List<DriveFolderEntity>> = combine(
        database.driveFolderDao().observeDriveFolders(),
        _driveSearchQuery
    ) { folders, query ->
        if (query.isBlank()) folders else {
            folders.filter { it.title.contains(query, ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allDriveFoldersRaw: StateFlow<List<DriveFolderEntity>> =
        database.driveFolderDao().observeDriveFolders()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val selectedFolderItems: StateFlow<List<MediaItemEntity>> = combine(
        _selectedFolder.flatMapLatest { folder ->
            if (folder == null) flowOf(emptyList())
            else database.mediaItemDao().observeItemsByChat(folder.chatId)
        },
        _driveSearchQuery
    ) { items, query ->
        if (query.isBlank()) items else {
            items.filter { it.displayName.contains(query, ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val maskedApiId: String
        get() = Formatters.maskApiId(credentialStore.getApiCredentials()?.apiId)

    init {
        refreshCacheSize()
    }

    fun refreshAll() {
        viewModelScope.launch {
            tdLibManager.syncVaultAndFolders()
            refreshCacheSize()
        }
    }

    fun refreshFolder(chatId: Long) {
        viewModelScope.launch {
            tdLibManager.syncChatHistory(chatId)
            refreshCacheSize()
        }
    }

    fun updatePhotoSearch(query: String) {
        _photoSearchQuery.value = query
    }

    fun updateDriveSearch(query: String) {
        _driveSearchQuery.value = query
    }

    fun openFolder(folder: DriveFolderEntity) {
        _selectedFolder.value = folder
        _driveSearchQuery.value = ""
        refreshFolder(folder.chatId)
    }

    fun closeFolder() {
        _selectedFolder.value = null
        _driveSearchQuery.value = ""
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            val result = tdLibManager.createDriveFolder(name)
            result.onSuccess { folder ->
                _messages.tryEmit("Created folder \"${folder.title}\"")
            }.onFailure { err ->
                _messages.tryEmit(err.message ?: "Could not create folder.")
            }
        }
    }

    fun enqueuePhotosToVault(uris: List<Uri>) {
        val vaultId = tdLibManager.photosVaultChatId.value
        if (vaultId == 0L) {
            _messages.tryEmit("Setting up your Photos Vault… please try again in a moment.")
            refreshAll()
            return
        }
        uploadQueueManager.enqueueUris(
            uris = uris,
            targetChatId = vaultId,
            targetFolderName = TdLibManager.PHOTOS_VAULT_TITLE,
            forceDocument = false
        )
        _messages.tryEmit("Added ${uris.size} item(s) to upload queue")
    }

    fun enqueueFilesToFolder(
        uris: List<Uri>,
        folder: DriveFolderEntity,
        forceDocument: Boolean = true
    ) {
        uploadQueueManager.enqueueUris(
            uris = uris,
            targetChatId = folder.chatId,
            targetFolderName = folder.title,
            forceDocument = forceDocument
        )
        _messages.tryEmit("Uploading ${uris.size} item(s) to \"${folder.title}\"")
    }

    fun retryUpload(taskId: String) = uploadQueueManager.retryTask(taskId)
    fun dismissUpload(taskId: String) = uploadQueueManager.dismissTask(taskId)
    fun clearCompletedUploads() = uploadQueueManager.clearCompleted()

    fun renameItem(item: MediaItemEntity, newName: String) {
        viewModelScope.launch {
            tdLibManager.renameMediaItem(item, newName)
                .onSuccess { _messages.tryEmit("Renamed to \"$newName\"") }
                .onFailure { _messages.tryEmit(it.message ?: "Rename failed.") }
        }
    }

    fun deleteItem(item: MediaItemEntity) {
        viewModelScope.launch {
            tdLibManager.deleteMediaItem(item)
                .onSuccess { _messages.tryEmit("Deleted \"${item.displayName}\"") }
                .onFailure { _messages.tryEmit(it.message ?: "Delete failed.") }
        }
    }

    fun requestDownload(fileId: Int) {
        tdLibManager.requestFileDownload(fileId, priority = 32)
    }

    fun requestThumbnail(fileId: Int) {
        tdLibManager.requestThumbnailDownload(fileId)
    }

    suspend fun ensureLocalFile(fileId: Int): String? {
        return tdLibManager.ensureLocalFile(fileId)
    }

    fun toggleUploadAsOriginal(enabled: Boolean) {
        credentialStore.setUploadAsOriginalDocument(enabled)
    }

    fun refreshCacheSize() {
        _cacheSizeBytes.value = tdLibManager.getLocalCacheSizeBytes()
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            val freed = tdLibManager.clearThumbnailCache()
            _cacheSizeBytes.value = tdLibManager.getLocalCacheSizeBytes()
            _messages.tryEmit("Cleared ${Formatters.formatBytes(freed)} of local cache")
        }
    }

    fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    class Factory(
        private val tdLibManager: TdLibManager,
        private val uploadQueueManager: UploadQueueManager,
        private val database: TeleVaultDatabase,
        private val credentialStore: SecureCredentialStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VaultViewModel(tdLibManager, uploadQueueManager, database, credentialStore) as T
        }
    }
}
